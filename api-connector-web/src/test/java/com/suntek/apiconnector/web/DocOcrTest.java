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
class DocOcrTest {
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
                .run("--server.port=0","--pilot.enabled=false","--ocrurl.enabled=true","--ocrurl.token=reader",
                        "--ocrurl.base="+origin,"--ocrurl.file-origin=https://files.example",
                        "--ocrbase64.enabled=true","--ocrbase64.token=reader","--ocrbase64.base="+origin);
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/dococr/";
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
    @org.junit.jupiter.params.provider.ValueSource(booleans={false,true})
    void convert(boolean binary) throws Exception {
        calls.clear();
        String path = binary ? "from/base64" : "from";
        String body = binary ? "{\"data\":{\"fileName\":\"demo.txt\",\"fileBase64\":\"SGk=\"}}"
                : "{\"data\":\"https://files.example/demo.txt\"}";
        assertEquals(401,post(path,"wrong",body).statusCode());
        assertEquals(400,post(path,"reader",binary ? body.replace("demo","../demo")
                : body.replace("files.example","files.example@other.example")).statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"mdContent\":\"# Demo\",\"extra\":\"hidden\"}";
        var response = post(path,"reader",body);
        assertEquals(200,response.statusCode());
        assertEquals("# Demo",json.readTree(response.body()).path("data").asText());
        assertFalse(response.body().contains("hidden"));
        var call = calls.getFirst();
        assertEquals("POST",call.method());
        assertEquals(URI.create(binary ? "/api/convert_md_base64" : "/api/convert_md"),call.uri());
        assertEquals(json.readTree(binary ? "{\"file_name\":\"demo.txt\",\"file_base64\":\"SGk=\"}"
                : "{\"attachments\":\"https://files.example/demo.txt\"}"),json.readTree(call.body()));
        assertNull(call.bearer());
        assertNull(call.cookie());
        reply = "{}";
        assertEquals("400",json.readTree(post(path,"reader",body).body()).path("code").asText());
        reply = "{\"mdContent\":false}";
        assertEquals(502,post(path,"reader",body).statusCode());
        assertEquals(3,calls.size());
    }
}
