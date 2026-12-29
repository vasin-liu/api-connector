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
class RoadNetTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private record Call(String method, URI uri, String stamp, String requestId, String bearer, String cookie, String body) {}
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
                var call = new Call(exchange.getRequestMethod(),exchange.getRequestURI(),headers.getFirst("X-Ait-Date"),headers.getFirst("X-Ait-Request-Id"),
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
                .run("--server.port=0","--pilot.enabled=false","--changchun.enabled=true","--changchun.token=reader",
                        "--changchun.base="+origin);
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/changchun/roadnet/";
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

    @Test void query() throws Exception {
        String path = "crossInfo/query";
        assertEquals(401,post(path,"bad","{}").statusCode());
        assertEquals(400,post(path,"reader","{\"crossIds\":[]}").statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"code\":\"503\",\"data\":[{\"crossName\":\"demo\",\"extra\":\"hidden\"}]}";
        var response = post(path,"reader","{\"crossIds\":\"A,B\",\"crossNames\":\"discard\"}");
        assertEquals(200,response.statusCode());
        assertEquals("demo",json.readTree(response.body()).at("/data/0/crossName").asText());
        assertFalse(response.body().contains("hidden"));
        var call = calls.getFirst();
        assertEquals("POST",call.method);
        assertEquals("/api/v1/traffic/congestion/crossInfo",call.uri.toString());
        assertEquals(json.readTree("{\"crossIds\":\"A,B\"}"),json.readTree(call.body));
        assertNull(call.bearer);
        assertTrue(call.stamp.matches("[0-9]{13}"));
        assertTrue(call.requestId.matches("[0-9a-f]{32}"));
        reply = "{\"code\":\"200\",\"message\":\"empty\",\"data\":[]}";
        var error = json.readTree(post(path,"reader","{}").body());
        assertEquals("500",error.path("code").asText());
        assertTrue(error.toString().contains("empty"));
        assertNotEquals(call.requestId,calls.getLast().requestId);
        assertEquals(json.readTree("{\"crossIds\":\"\"}"),json.readTree(calls.getLast().body));
        assertEquals(2,calls.size());
    }
}
