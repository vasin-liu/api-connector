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
class PublicLogTest {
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
                .run("--server.port=0","--pilot.enabled=false","--publiclog.enabled=true","--publiclog.token=reader",
                        "--publiclog.base="+origin);
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/publicService/";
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


    @Test void acceptedOnce() throws Exception {
        String path = "newUserOplog";
        String body = "{\"data\":{\"userCode\":\"demo\",\"reqDesc\":\"view\",\"reqModule\":\"map\","
                +"\"resultCode\":\"200\",\"models\":2,\"respResult\":\"test\"}}";
        assertEquals(401,post(path,"wrong",body).statusCode());
        assertEquals("false",json.readTree(post(path,"reader","{\"data\":{}}").body()).required("data").toString());
        assertTrue(calls.isEmpty());
        reply = "{\"StatusCode\":\"200\",\"OpCode\":1}";
        assertTrue(json.readTree(post(path,"reader",body).body()).required("data").booleanValue());
        context.close();
        assertEquals(1,calls.size());
        var call = calls.getFirst();
        assertEquals("POST",call.method());
        assertEquals("/psc-logstore/pcilogger/v1/useroplog/new",call.uri().toString());
        assertNull(call.bearer());
        assertNull(call.cookie());
        assertEquals(json.readTree("{\"UserCode\":\"demo\",\"FuncDesc\":\"view\",\"FuncId\":\"map\","
                +"\"OpType\":\"view\",\"OpCode\":0,\"Models\":2,\"ExtraDetail\":\"test\"}"),json.readTree(call.body()));
    }
}
