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
class EventBatchTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private volatile com.sun.net.httpserver.Headers captured;
    private volatile String method, payload;
    private HttpServer stub;
    private ServletWebServerApplicationContext app;
    private String url;

    @BeforeAll void start() throws Exception {
        stub = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        stub.createContext("/", exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestURI());
                captured = exchange.getRequestHeaders();
                method = exchange.getRequestMethod();
                payload = new String(exchange.getRequestBody().readAllBytes(),UTF_8);
                byte[] bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(reply.equals("down") ? 503 : 200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        stub.start();
        String origin = "http://127.0.0.1:"+stub.getAddress().getPort();
        app = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
            .run("--server.port=0","--pilot.enabled=false","--shuyun.enabled=true","--shuyun.token=reader",
                "--shuyun.app-id=events","--shuyun.app-secret=demo-secret","--shuyun.base="+origin,
                "--shuyunwrite.enabled=true","--shuyunwrite.token=writer","--shuyunwrite.app-id=events",
                "--shuyunwrite.app-secret=demo-secret","--shuyunwrite.base="+origin);
        url = "http://127.0.0.1:"+app.getWebServer().getPort()+"/shuyun/event/";
    }

    @AfterAll void stop() {
        if (app != null) app.close();
        if (stub != null) stub.stop(0);
        client.close();
    }

    private HttpResponse<String> post(String path,String token,String body) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(url+path)).timeout(Duration.ofSeconds(15))
                .header("Authorization","Bearer "+token).header("Content-Type",path.startsWith("listEvent")
                        ? "application/x-www-form-urlencoded" : "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(),HttpResponse.BodyHandlers.ofString());
    }

    @TestFactory List<DynamicTest> events() {
        return List.of("listEvent","page","complete").stream().map(path -> DynamicTest.dynamicTest(path,() -> {
            calls.clear();
            boolean write = path.equals("complete"), page = path.equals("page");
            String token = write ? "writer":"reader";
            String body = path.equals("listEvent") ? "name=a%2Bb&state=2&signature=bad"
                    : write ? "{\"id\":\"a\",\"fileIds\":[\"x\"],\"signature\":\"bad\"}" : "{\"name\":\"a+b\",\"signature\":\"bad\"}";
            assertEquals(401,post(path,write ? "reader":"writer",body).statusCode());
            assertTrue(calls.isEmpty());
            String rows = "[{\"name\":\"ok\",\"ignored\":1}]";
            reply = "{\"code\":\"200\",\"message\":\"ok\",\"data\":"+
                    (page ? "{\"total\":6,\"data\":"+rows+"}" : write ? "true":rows)+"}";
            var response = post(path,token,body);
            assertEquals(200,response.statusCode(),response.body());
            assertEquals(1,calls.size());
            assertEquals("/sznszhddpt/rest/event/"+(page?"pageList":write?"complete":"list"),calls.getFirst().getPath());
            assertEquals("POST",method);
            assertNull(captured.getFirst("Authorization"));
            assertEquals("events",captured.getFirst("x-app-id"));
            assertEquals("jtdn",captured.getFirst("operationAppCode"));
            String nonce = captured.getFirst("nonce");
            byte[] material = ("eventsdemo-secret"+captured.getFirst("timestamp")+nonce).getBytes(UTF_8);
            var digest = new org.bouncycastle.crypto.digests.SM3Digest();
            digest.update(material,0,material.length);
            byte[] bytes = new byte[32];
            digest.doFinal(bytes,0);
            assertEquals(HexFormat.of().formatHex(bytes),captured.getFirst("signature"));
            assertFalse(payload.contains("signature") || payload.contains("demo-secret"));
            var sent = json.readTree(payload);
            var data = json.readTree(response.body()).path("data");
            assertFalse(response.body().contains("ignored"));
            if (page) {
                assertEquals(1,sent.path("pageNum").intValue());
                assertEquals(10,sent.path("pageSize").intValue());
                assertEquals("a+b",sent.at("/condition/name").asText());
                assertEquals(6,data.path("total").intValue());
                assertEquals("ok",data.at("/records/0/name").asText());
            } else if (write) {
                assertEquals("x",sent.at("/fileIds/0").asText());
                assertTrue(data.asBoolean());
            } else {
                assertEquals("a+b",sent.path("name").asText());
                assertEquals(2,sent.path("state").intValue());
                assertEquals("ok",data.at("/0/name").asText());
            }
            reply = "down";
            assertEquals(502,post(path,token,body).statusCode());
            assertNotEquals(nonce,captured.getFirst("nonce"));
            assertEquals(2,calls.size());
            if (page) {
                reply = "{\"code\":\"200\",\"data\":{\"code\":\"403\",\"message\":\"denied\"}}";
                var error = json.readTree(post(path,token,body).body());
                assertEquals("400",error.path("code").asText());
                assertFalse(error.has("data"));
                assertEquals(3,calls.size());
            }
        })).toList();
    }
}
