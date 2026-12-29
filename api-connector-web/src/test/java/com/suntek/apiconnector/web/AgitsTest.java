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
class AgitsTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private record Call(String method, URI uri, String token, String directoryToken, String bearer, String cookie, String body) {}
    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private volatile int ttl = 3600;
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
                String grant = "{\"access_token\":\"local-access\",\"expires_in\":"+ttl+"}";
                byte[] bytes = (call.uri().getPath().equals("/oauth/token") ? grant : reply).getBytes(UTF_8);
                exchange.sendResponseHeaders(call.uri().getPath().startsWith("/saas") && ttl==60 ? 401 : 200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        String origin = "http://127.0.0.1:" + server.getAddress().getPort();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--agits.enabled=true","--agits.token=reader",
                        "--agits.client-id=demo","--agits.client-secret=local-secret","--agits.base="+origin);
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/baiduAgits/";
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

    @Test void grant() throws Exception {
        String path = "predictRoadSegmentForecast";
        String body = "{\"ids\":\"A,B\",\"page\":0,\"start_time\":\"2025-01-01 08:00:00\",\"token\":\"ignored\"}";
        assertEquals(401,post(path,"wrong",body).statusCode());
        assertEquals(400,post(path,"reader",body.replace("01-01","02-30")).statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"code\":200,\"msg\":\"ok\",\"data\":{\"content\":[{\"road_segment_id\":\"A\",\"speed\":50}],\"totalElements\":1}}";
        var response = post(path,"reader",body);
        assertEquals(200,response.statusCode(),()->"calls="+calls.size());
        assertEquals("A",json.readTree(response.body()).at("/data/content/0/road_segment_id").asText());
        assertEquals(2,calls.size());
        var login = calls.getFirst();
        assertEquals("POST",login.method());
        assertEquals(URI.create("/oauth/token"),login.uri());
        assertEquals("Basic "+Base64.getEncoder().encodeToString("demo:local-secret".getBytes(UTF_8)),login.bearer());
        assertEquals("grant_type=client_credentials",login.body());
        var call = calls.getLast();
        assertEquals("GET",call.method());
        assertEquals("/saas-signal/predict/road/segment/forecast",call.uri().getPath());
        assertEquals(Set.of("ids=A%2CB","page=0","start_time=2025-01-01%2008%3A00%3A00"),Set.of(call.uri().getRawQuery().split("&")));
        assertEquals("Bearer local-access",call.bearer());
        assertNull(call.cookie());
        reply = "{\"code\":400,\"msg\":\"failed\"}";
        assertEquals("400",json.readTree(post(path,"reader",body).body()).path("code").asText());
        assertEquals(3,calls.size());
        reply = "{\"code\":200,\"msg\":\"local-access\"}";
        assertEquals(502,post(path,"reader",body).statusCode());
        reply = "{}";
        ttl = 60;
        assertEquals(502,post(path,"reader",body).statusCode());
        assertEquals(6,calls.size());
        assertEquals("/oauth/token",calls.getLast().uri().getPath());
    }
}
