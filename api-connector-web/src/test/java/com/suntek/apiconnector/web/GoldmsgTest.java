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
class GoldmsgTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private record Call(String method, URI uri, String token, String directoryToken, String bearer, String cookie, String body) {}
    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private volatile boolean expired = true;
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
                String grant = "{\"code\":0,\"data\":{\"token\":\"file+token&1\",\"expiryTime\":"
                        +(expired ? 1 : System.currentTimeMillis()+3600000)+"}}";
                if (headers.containsKey("X-File-Session")) {
                    exchange.sendResponseHeaders(400,-1);
                    return;
                }
                byte[] bytes = (call.uri().getPath().endsWith("/getToken") ? grant : reply).getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        String origin = "http://127.0.0.1:" + server.getAddress().getPort();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--goldmsg.enabled=true","--goldmsg.token=reader",
                        "--goldmsg.ticket=local-ticket","--goldmsg.base="+origin);
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/goldmsg/";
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

    @Test void filePage() throws Exception {
        String path = "fileListPage";
        String body = "{\"page\":0,\"pageSize\":10,\"beginTime\":1000,\"endTime\":2000,\"ticket\":\"ignored\"}";
        assertEquals(401,post(path,"wrong",body).statusCode());
        assertEquals(400,post(path,"reader","{}").statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"code\":0,\"data\":{\"totalElements\":1,\"currentElements\":[{\"rid\":\"demo\",\"extra\":\"hidden\"}]}}";
        assertEquals(502,post(path,"reader",body).statusCode());
        assertEquals(1,calls.size());
        expired = false;
        Thread.sleep(5100);
        var response = post(path,"reader",body);
        assertEquals(200,response.statusCode(),()->"calls="+calls.size());
        assertEquals("demo",json.readTree(response.body()).at("/data/currentElements/0/rid").asText());
        assertFalse(response.body().contains("hidden"));
        assertEquals(3,calls.size());
        assertEquals(URI.create("/api/auth/getToken"),calls.getFirst().uri());
        assertEquals(json.readTree("{\"ticket\":\"local-ticket\"}"),json.readTree(calls.getFirst().body()));
        assertEquals(URI.create("/api/file/list?_token=file%2Btoken%261"),calls.getLast().uri());
        assertEquals(json.readTree("{\"page\":0,\"pageSize\":10,\"beginTime\":1000,\"endTime\":2000}"),json.readTree(calls.getLast().body()));
        reply = "{\"code\":1,\"msg\":\"failed\"}";
        assertNotEquals("200",json.readTree(post(path,"reader",body).body()).path("code").asText());
        reply = "{\"code\":0,\"data\":{\"currentElements\":[{\"fileName\":\"file+token&1\"}]}}";
        assertEquals(502,post(path,"reader",body).statusCode());
        assertEquals(5,calls.size());
        for (var call : calls) {
            assertEquals("POST",call.method());
            assertNull(call.bearer());
            assertNull(call.cookie());
        }
    }
}
