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
class ResourceShareTest {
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
                .run("--server.port=0","--pilot.enabled=false","--resshare.enabled=true","--resshare.token=reader",
                        "--resshare.base="+origin);
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/resourcePlatform/";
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

    @Test void oneWrite() throws Exception {
        String path = "updateSysPlatformShare";
        String body = "{\"id\":2,\"isSignal\":1,\"token\":\"ignored\"}";
        assertEquals(401,post(path,"wrong",body).statusCode());
        assertEquals(400,post(path,"reader","{}").statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"statusCode\":\"200\"}";
        assertEquals(json.readTree("true"),json.readTree(post(path,"reader",body).body()).path("data"));
        var call = calls.getFirst();
        assertEquals("POST",call.method());
        assertEquals(URI.create("/traffic-data-serv/sysPlatformShare/updateSysPlatformShare"),call.uri());
        assertEquals(json.readTree("{\"id\":2,\"isSignal\":1}"),json.readTree(call.body()));
        assertNull(call.bearer());
        assertNull(call.cookie());
        reply = "{\"statusCode\":400}";
        assertEquals(json.readTree("false"),json.readTree(post(path,"reader",body).body()).path("data"));
        reply = "{}";
        assertEquals(502,post(path,"reader",body).statusCode());
        reply = null;
        assertEquals(502,post(path,"reader",body).statusCode());
        assertEquals(4,calls.size());
    }
}
