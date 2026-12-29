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
class PciStreamTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private record Call(String method, URI uri, String token, String directoryToken, String bearer, String cookie, String body) {}
    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    private final java.util.concurrent.CountDownLatch finish = new java.util.concurrent.CountDownLatch(1);
    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                var headers = exchange.getRequestHeaders();
                calls.add(new Call(exchange.getRequestMethod(),exchange.getRequestURI(),headers.getFirst("Accept"),null,
                        headers.getFirst("Authorization"),headers.getFirst("Cookie"),new String(exchange.getRequestBody().readAllBytes(),UTF_8)));
                if (calls.size()>1) {
                    exchange.sendResponseHeaders(503,-1);
                    return;
                }
                exchange.getResponseHeaders().set("Content-Type","text/event-stream;charset=UTF-8");
                exchange.sendResponseHeaders(200,0);
                var out = exchange.getResponseBody();
                out.write(": test\r\n\r\ndata: {\"choices\":[{\"message\":{\"content\":\"首条\"}}]}\r\n\r\n".getBytes(UTF_8));
                out.flush();
                try {
                    if (!finish.await(8,java.util.concurrent.TimeUnit.SECONDS)) return;
                } catch (InterruptedException stopped) { Thread.currentThread().interrupt(); return; }
                out.write("data: {\"reference_context\":[\"demo\"]}\n\ndata: [DONE]\n\n".getBytes(UTF_8));
            }
        });
        server.start();
        String origin = "http://127.0.0.1:" + server.getAddress().getPort();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--pcistream.enabled=true","--pcistream.token=reader","--pcistream.authorization=Bearer upstream-only",
                        "--pcistream.base="+origin);
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/pcitrans/";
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


    @Test void streamsImmediately() throws Exception {
        assertEquals(401,post("retrieveStream","wrong","{}").statusCode());
        assertTrue(calls.isEmpty());
        var request = HttpRequest.newBuilder(URI.create(base+"retrieveStream")).header("Authorization","Bearer reader")
                .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString("{\"majorName\":\"demo\"}")).build();
        var response = client.send(request,HttpResponse.BodyHandlers.ofInputStream());
        assertEquals(200,response.statusCode());
        try (var lines = new java.io.BufferedReader(new java.io.InputStreamReader(response.body(),UTF_8))) {
            assertEquals("data:{\"content\":\"首条\"}",lines.readLine());
            finish.countDown();
            assertEquals("",lines.readLine());
            assertEquals("data:{\"referenceContent\":[\"demo\"]}",lines.readLine());
            assertEquals("",lines.readLine());
            assertNull(lines.readLine());
        } finally { finish.countDown(); }
        var call = calls.getFirst();
        assertEquals("POST",call.method());
        assertEquals("/api/gpt/retrieve/stream",call.uri().toString());
        assertEquals("Bearer upstream-only",call.bearer());
        assertEquals("text/event-stream",call.token());
        assertEquals("demo",json.readTree(call.body()).path("major_name").asText());
        assertEquals(2048,json.readTree(call.body()).path("max_tokens").asInt());
        assertEquals(502,post("retrieveStream","reader","{}").statusCode());
        assertEquals(2,calls.size());
    }
}
