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
class TrafficGeoTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    private volatile com.sun.net.httpserver.Headers captured;
    private volatile String method;
    private final List<String> signatures = new CopyOnWriteArrayList<>();

    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestURI());
                captured = exchange.getRequestHeaders();
                method = exchange.getRequestMethod();
                signatures.add(captured.getFirst("X-Auth-Signature"));
                byte[] bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--trafficgeo.enabled=true","--trafficgeo.token=reader","--trafficgeo.access-key=access-a","--trafficgeo.secret-key=secret-b",
                        "--trafficgeo.base=http://127.0.0.1:" + server.getAddress().getPort());
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/traffic/api/v2/";
    }

    @AfterAll
    void stop() {
        if (context != null) context.close();
        if (server != null) server.stop(0);
        client.close();
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base + path))
                .header("Authorization","Bearer "+token).timeout(Duration.ofSeconds(10)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test void geocode() throws Exception {
        String path = "traffic-aware/road-aware/geo-to-road";
        assertEquals(400,get(path,"reader").statusCode());
        path += "?dzzb=a%2Cb";
        assertEquals(401,get(path,"wrong").statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"success\":true,\"obj\":{\"big_road_name\":\"demo\",\"extra\":\"hidden\"}}";
        var response = get(path,"reader");
        assertEquals(200,response.statusCode(),response.body());
        assertEquals("demo",json.readTree(response.body()).at("/data/bigRoadName").asText());
        assertFalse(response.body().contains("hidden"));
        assertEquals(List.of(URI.create("/api/v2/"+path)),calls);
        assertEquals("GET",method);
        assertNull(captured.getFirst("Authorization"));
        assertEquals("access-a",captured.getFirst("X-Auth-Key"));
        String canonical = String.join("\n","aksk_hmac_sha256","access-a",captured.getFirst("X-Auth-Timestamp"),
                "GET","/api/v2/traffic-aware/road-aware/geo-to-road","dzzb=a%2Cb",captured.getFirst("X-Auth-SnowflakeID"));
        var mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec("secret-b".getBytes(UTF_8),"HmacSHA256"));
        assertEquals(HexFormat.of().formatHex(mac.doFinal(canonical.getBytes(UTF_8))),signatures.getFirst());
        reply = "{\"success\":false,\"code\":403,\"msg\":\"denied\",\"obj\":{\"roadclid\":\"hidden\"}}";
        response = get(path,"reader");
        assertEquals("403",json.readTree(response.body()).path("code").asText());
        assertFalse(response.body().contains("hidden"));
        assertEquals(2,calls.size());
    }
}
