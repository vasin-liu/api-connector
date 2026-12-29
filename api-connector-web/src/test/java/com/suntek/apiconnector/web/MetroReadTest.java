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
class MetroReadTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private volatile com.sun.net.httpserver.Headers captured;
    private volatile String method, payload;
    private HttpServer stub;
    private ServletWebServerApplicationContext app;
    private String url;

    @BeforeAll void start() throws Exception {
        stub = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        stub.createContext("/", exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestURI());
                captured = exchange.getRequestHeaders();
                method = exchange.getRequestMethod();
                payload = new String(exchange.getRequestBody().readAllBytes(),UTF_8);
                byte[] bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        stub.start();
        app = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
            .run("--server.port=0","--pilot.enabled=false","--metro.enabled=true","--metro.token=reader",
                 "--metro.query-path=/records","--metro.pass-id=local-pass","--metro.vendor-token=sample-secret","--metro.base=http://127.0.0.1:"+stub.getAddress().getPort());
        url = "http://127.0.0.1:"+app.getWebServer().getPort()+"/qyh/metro/inOutRecord";
    }

    @AfterAll void stop() {
        if (app != null) app.close();
        if (stub != null) stub.stop(0);
        client.close();
    }

    private HttpResponse<String> get(String query,String token) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(url+query)).timeout(Duration.ofSeconds(15))
                .header("Authorization","Bearer "+token).GET().build(),HttpResponse.BodyHandlers.ofString());
    }

    @Test void records() throws Exception {
        assertEquals(401,get("","bad").statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"success\":true,\"data\":{\"data\":[{\"xlm\":\"A\",\"num\":7,\"ignored\":1}]}}";
        var response = get("?startTime=a%20b&endTime=c%2Bd&nonce=fake","reader");
        assertEquals(200,response.statusCode(),response.body());
        assertEquals(7,json.readTree(response.body()).at("/data/0/num").intValue());
        assertFalse(response.body().contains("ignored"));
        assertEquals(1,calls.size());
        assertEquals("GET",method);
        assertEquals("/records",calls.getFirst().getPath());
        assertEquals(Set.of("start_time=a%20b","end_time=c%2Bd"),Set.of(calls.getFirst().getRawQuery().split("&")));
        assertNull(captured.getFirst("Authorization"));
        assertEquals("local-pass",captured.getFirst("x-tif-paasid"));
        String stamp = captured.getFirst("timestamp"), nonce = captured.getFirst("nonce");
        assertTrue(stamp.matches("[0-9]{10}"));
        assertTrue(nonce.matches("[0-9]{16}"));
        String material = stamp+"sample-secret"+nonce+stamp;
        assertEquals(HexFormat.of().withUpperCase().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(material.getBytes(UTF_8))),captured.getFirst("signature"));
        reply = "{\"success\":true,\"msg\":\"none\",\"data\":{\"data\":[]}}";
        assertEquals("400",json.readTree(get("","reader").body()).path("code").asText());
        assertEquals(2,calls.size());
        assertNotEquals(nonce,captured.getFirst("nonce"));
        reply = "{\"success\":false,\"msg\":\"sample-secret\"}";
        assertEquals(502,get("","reader").statusCode());
        assertEquals(3,calls.size());
    }

    @Test void defaultWindowCrossesMidnight() {
        var inputs = new RequestInputs(new HashMap<>(),new HashSet<>(),new HashMap<>());
        var clock = java.time.Clock.fixed(java.time.Instant.parse("2026-01-01T16:35:00Z"),java.time.ZoneOffset.UTC);
        new MetroRequest("test","/records").bind(inputs,clock);
        assertEquals("2026-01-01 23:55:00",inputs.values().get("startTime"));
        assertEquals("2026-01-02 00:05:00",inputs.values().get("endTime"));
    }
}
