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
class UavPageTest {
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
                .run("--server.port=0","--pilot.enabled=false","--qyhuav.enabled=true","--qyhuav.token=reader",
                        "--qyhuav.base="+origin);
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/qyh/";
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

    @Test void page() throws Exception {
        reply = "{\"success\":true,\"data\":{\"total\":51,\"current\":55,\"records\":[{\"deviceId\":\"demo\",\"updateTime\":0,\"extra\":\"hidden\"}]}}";
        assertEquals(401,post("uavInfo","wrong","{}").statusCode());
        assertEquals(400,post("uavInfo","reader","{\"size\":\"two\"}").statusCode());
        assertTrue(calls.isEmpty());
        var result = post("uavInfo","reader","{\"current\":2,\"size\":0,\"token\":\"test\"}");
        assertEquals(200,result.statusCode(),result.body());
        assertFalse(result.body().contains("hidden"));
        var page = json.readTree(result.body()).path("data");
        assertEquals(2,page.path("current").asInt());
        assertEquals(10,page.path("size").asInt());
        assertEquals(51,page.path("total").asInt());
        assertEquals("1970-01-01 08:00:00",page.at("/records/0/updateTime").asText());
        var call = calls.getFirst();
        assertEquals("POST",call.method());
        assertEquals(URI.create("/api/v2/pol/extdata/deviceList"),call.uri());
        assertEquals(json.readTree("{\"current\":2,\"size\":10}"),json.readTree(call.body()));
        assertNull(call.bearer());
        assertNull(call.token());
        assertNull(call.directoryToken());
        assertNull(call.cookie());
        reply = "{\"success\":false,\"message\":\"failed\"}";
        assertNotEquals("200",json.readTree(post("uavInfo","reader","{}").body()).path("code").asText());
        reply = "{\"success\":true}";
        assertEquals(502,post("uavInfo","reader","{}").statusCode());
        assertEquals(3,calls.size());
    }
}
