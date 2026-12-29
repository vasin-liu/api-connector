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
class PublicMoreBatchTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    private volatile String captured;
    private volatile String method;
    private volatile String cookie;
    private volatile String contentType;
    private volatile String body;

    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestURI());
                captured = exchange.getRequestHeaders().getFirst("Authorization");
                method = exchange.getRequestMethod();
                contentType = exchange.getRequestHeaders().getFirst("Content-Type");
                body = new String(exchange.getRequestBody().readAllBytes(), UTF_8);
                cookie = exchange.getRequestHeaders().getFirst("Cookie");
                byte[] bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--publicmore.enabled=true","--publicmore.token=reader",
                        "--publicmore.base=http://127.0.0.1:" + server.getAddress().getPort());
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/publicService/";
    }

    @AfterAll
    void stop() {
        if (context != null) context.close();
        if (server != null) server.stop(0);
        client.close();
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base + path))
                .header("Cookie","ignored=1").header("Authorization","Bearer "+token).timeout(Duration.ofSeconds(10)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @BeforeEach
    void clearCalls() {
        calls.clear();
    }

    @Test
    void hashReturnsText() throws Exception {
        verifyPost("hash", "origin=a%26b%3Dc", "\"example\"", "false");
    }

    @Test
    void negativeCheckIsSuccessfulBoolean() throws Exception {
        verifyPost("checkSign", "origin=a%26b%3Dc&sign=a%2Bb%2F%3D", "false", "\"false\"");
    }

    private void verifyPost(String path, String query, String valid, String invalid) throws Exception {
        String uri = path+"?"+query+"&ignored=1";
        reply = "{\"OpCode\":0,\"OpDesc\":\"ok\",\"Data\":"+valid+"}";
        assertEquals(401,get(uri,"wrong").statusCode());
        assertEquals(400,get(path,"reader").statusCode());
        if (path.equals("checkSign")) assertEquals(400,get(path+"?origin=a","reader").statusCode());
        assertTrue(calls.isEmpty());

        var response = get(uri,"reader");
        assertEquals(200,response.statusCode());
        assertEquals(1,calls.size());
        assertEquals("/sso-encrypt/encrypt/"+path,calls.getFirst().getPath());
        assertEquals(Set.of(query.split("&")),Set.of(calls.getFirst().getRawQuery().split("&")));
        assertEquals("POST",method);
        assertEquals("application/json",contentType);
        assertEquals("null",body);
        assertNull(captured);
        assertNull(cookie);
        var result = json.readTree(response.body());
        assertEquals("200",result.path("code").asText());
        assertEquals("ok",result.path("message").asText());
        assertEquals(json.readTree(valid),result.path("data"));

        reply = "{\"OpCode\":7,\"OpDesc\":\"denied\",\"Data\":\"hidden\"}";
        var error = json.readTree(get(uri,"reader").body());
        assertEquals("400",error.path("code").asText());
        assertEquals("denied",error.path("message").asText());
        assertFalse(error.has("data"));
        assertEquals(2,calls.size());
        reply = "{\"OpCode\":0,\"OpDesc\":\"ok\",\"Data\":"+invalid+"}";
        assertEquals(502,get(uri,"reader").statusCode());
        assertEquals(3,calls.size());
    }

    @Test
    void rejectsChangedLiteral() throws Exception {
        var catalog = new WebApplication().catalog(json);
        var op = catalog.operations().stream().filter(o -> o.id().equals("publicmore.hash")).findFirst().orElseThrow();
        var instance = catalog.instances().get(op.instance());
        try (var stream = getClass().getResourceAsStream(op.protocol())) {
            Object yaml = new org.yaml.snakeyaml.Yaml().load(stream);
            com.fasterxml.jackson.databind.JsonNode root = json.valueToTree(yaml);
            ProtocolCheck.check(op, instance, root);
            ((com.fasterxml.jackson.databind.node.ObjectNode) root.at("/variables/nullBody")).put("value","{}");
            assertThrows(IllegalArgumentException.class, () -> ProtocolCheck.check(op, instance, root));
        }
    }
}
