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
class CetcEventTest {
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
                if (reply==null) return;
                byte[] bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        String origin = "http://127.0.0.1:" + server.getAddress().getPort();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--cetc.enabled=true","--cetc.token=reader",
                        "--cetc.app-secret=test-cetc-secret","--cetc.base="+origin);
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/cetc/";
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

    @Test void collect() throws Exception {
        String path = "detect/third/traffic/event/collect";
        String event = """
                {"alarmNo":"test","alarmTime":"2025-01-01 01:00:00","deviceCode":"demo",
                "type":"98","factory":"local","picPath":"p","videoPath":"v","direction":"北","ignored":"hidden"}
                """;
        assertEquals(401,post(path,"wrong",event).statusCode());
        assertEquals(400,post(path,"reader","{}").statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"code\":200,\"msg\":\"ok\",\"data\":\"ignored\"}";
        var response = post(path,"reader",event);
        assertEquals(200,response.statusCode());
        assertFalse(json.readTree(response.body()).has("data"));
        var call = calls.getFirst();
        assertEquals("POST",call.method());
        assertEquals(URI.create("/detect/third/traffic/event/collect"),call.uri());
        assertNull(call.bearer());
        assertNull(call.cookie());
        var wire = json.readTree(call.body());
        assertEquals(1,wire.size());
        var cipher = javax.crypto.Cipher.getInstance("SM4/ECB/PKCS5Padding",
                new org.bouncycastle.jce.provider.BouncyCastleProvider());
        cipher.init(javax.crypto.Cipher.DECRYPT_MODE,new javax.crypto.spec.SecretKeySpec("test-cetc-secret".getBytes(UTF_8),"SM4"));
        var expected = (com.fasterxml.jackson.databind.node.ObjectNode)json.readTree(event);
        expected.remove("ignored");
        assertEquals(expected,json.readTree(cipher.doFinal(Base64.getDecoder().decode(wire.path("data").textValue()))));
        reply = "{\"code\":409,\"msg\":\"failed\"}";
        assertEquals("400",json.readTree(post(path,"reader",event).body()).path("code").asText());
        reply = "{\"code\":200,\"msg\":\""+wire.path("data").textValue()+"\"}";
        assertEquals(502,post(path,"reader",event).statusCode());
        reply = null;
        assertEquals(502,post(path,"reader",event).statusCode());
        assertEquals(4,calls.size());
    }
}
