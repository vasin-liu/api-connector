package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;

import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class NetVideoTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private record Call(String method, URI uri, String token, String directoryToken, String bearer, String cookie, String body) {}
    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                var headers = exchange.getRequestHeaders();
                var call = new Call(exchange.getRequestMethod(),exchange.getRequestURI(),headers.getFirst("token"),headers.getFirst("x_auth_token"),
                        headers.getFirst("Authorization"),headers.getFirst("Cookie"),
                        new String(exchange.getRequestBody().readAllBytes(),UTF_8));
                calls.add(call);
                byte[] bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        String origin = "http://127.0.0.1:" + server.getAddress().getPort();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--netvideo.enabled=true","--netvideo.token=reader",
                        "--netvideo.base="+origin);
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/netPlatform/";
    }

    @AfterAll
    void stop() {
        if (context != null) context.close();
        if (server != null) server.stop(0);
        client.close();
    }

    private HttpResponse<String> post(String method, String reader, String body) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base+method))
                .header("Authorization","Bearer "+reader).header("Content-Type","application/json")
                .header("Cookie","ignored=1").header("token","ignored").header("x_auth_token","ignored")
                .POST(HttpRequest.BodyPublishers.ofString(body)).timeout(Duration.ofSeconds(15)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "realTimeVideoUrl,/play_real/D/0",
        "historyVideoUrl,/play_back/00000000000000000000/D/2025-01-01%2008%3A00%3A00/2025-01-01%2009%3A00%3A00"
    })
    void lookup(String path,String target) throws Exception {
        calls.clear();
        String body = """
                {"deviceId":"D","streamId":"0","startTime":"2025-01-01 08:00:00","endTime":"2025-01-01 09:00:00"}
                """;
        assertEquals(401,post(path,"wrong",body).statusCode());
        assertEquals(400,post(path,"reader",body.replace("D","../other")).statusCode());
        assertEquals(400,post(path,"reader","{}").statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"OpCode\":\"0\",\"Data\":{\"StreamUrl\":\"rtsp://media.example/demo\",\"extra\":\"hidden\"}}";
        var response = post(path,"reader",body);
        assertEquals(200,response.statusCode());
        assertEquals(json.readTree("{\"streamUrl\":\"rtsp://media.example/demo\"}"),json.readTree(response.body()).path("data"));
        var call = calls.getFirst();
        assertEquals("GET",call.method());
        assertEquals(URI.create(target),call.uri());
        assertNull(call.bearer());
        assertNull(call.cookie());
        reply = reply.replace("media.example","user@media.example");
        assertEquals(502,post(path,"reader",body).statusCode());
        reply = "{\"OpCode\":1}";
        assertEquals(502,post(path,"reader",body).statusCode());
        assertEquals(3,calls.size());
    }
}
