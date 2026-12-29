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
class TrackBodyTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private record Call(String method, URI uri, String token, String directoryToken, String bearer, String cookie, String body) {}
    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private volatile com.sun.net.httpserver.Headers received;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                var headers = exchange.getRequestHeaders();
                received=headers;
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
                .run("--server.port=0","--pilot.enabled=false","--xinyue.enabled=true","--xinyue.token=reader",
                        "--xinyue.app-key=sample-app","--xinyue.app-secret=sample-secret","--xinyue.base="+origin);
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/xinyuezhilian/";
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

    @Test void read() throws Exception {
        String path = "getTrackList";
        String body = "{\"imei\":\"demo\",\"locationTypes\":[1,3],\"signature\":\"spoof\"}";
        assertEquals(401,post(path,"wrong",body).statusCode());
        assertEquals(400,post(path,"reader","{}").statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"code\":200,\"data\":[{\"CSQ\":3,\"unknown\":\"hidden\"}]}";
        var response = post(path,"reader",body);
        assertEquals(200,response.statusCode(),response.body());
        assertEquals(3,json.readTree(response.body()).at("/data/0/csq").asInt(),response.body());
        assertFalse(response.body().contains("hidden"));
        var call = calls.getFirst();
        assertEquals("POST",call.method);
        assertEquals("/open-api/device/gpsTrackList",call.uri.toString());
        assertNull(call.bearer);
        assertEquals(json.readTree("{\"imei\":\"demo\",\"startTime\":null,\"endTime\":null,\"locationTypes\":[1,3]}"),json.readTree(call.body));
        var stamp = received.getFirst("X-Api-Timestamp");
        var nonce = received.getFirst("X-Api-Nonce");
        assertTrue(stamp.matches("[0-9]{13}"));
        assertTrue(nonce.matches("[0-9a-f]{32}"));
        assertEquals("sample-app",received.getFirst("X-Api-AppKey"));
        var mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec("sample-secret".getBytes(UTF_8),"HmacSHA256"));
        String canonical = "X-Api-AppKey=sample-app&X-Api-Body="+call.body+"&X-Api-Nonce="+nonce+"&X-Api-Timestamp="+stamp;
        assertEquals(Base64.getEncoder().encodeToString(mac.doFinal(canonical.getBytes(UTF_8))),received.getFirst("X-Api-Signature"));
        reply = "{\"code\":403,\"message\":\"denied\"}";
        assertEquals("400",json.readTree(post(path,"reader",body).body()).path("code").asText());
        assertNotEquals(nonce,received.getFirst("X-Api-Nonce"));
        reply = "{\"code\":403,\"message\":\"sample-secret\"}";
        assertEquals(502,post(path,"reader",body).statusCode());
        assertEquals(3,calls.size());
    }
}
