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
class NavProcessTest {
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
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        stub.start();
        app = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
            .run("--server.port=0","--pilot.enabled=false","--navprocess.enabled=true","--navprocess.token=reader",
                 "--navprocess.base=http://127.0.0.1:"+stub.getAddress().getPort());
        url = "http://127.0.0.1:"+app.getWebServer().getPort()+"/navinfo/service/general/trafficjam/process/";
    }

    @AfterAll void stop() {
        if (app != null) app.close();
        if (stub != null) stub.stop(0);
        client.close();
    }

    private HttpResponse<String> post(String name, String token, String body) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(url+name))
            .timeout(Duration.ofSeconds(15)).header("Content-Type","application/json")
            .header("Authorization","Bearer "+token).POST(HttpRequest.BodyPublishers.ofString(body)).build(),
            HttpResponse.BodyHandlers.ofString());
    }

    @Test void processList() throws Exception {
        String name = "listProcess";
        assertEquals(401,post(name,"bad","{}").statusCode());
        assertEquals(400,post(name,"reader","{\"startTime\":\"20250229\"}").statusCode());
        assertTrue(calls.isEmpty());
        reply = """
            {"errcode":"0","errmsg":"ok","data":{"total":1,"datas":[{"id":"a","roadCenter":{"x":1},"extra":2}]}}
            """;
        var result = post(name,"reader","{\"startTime\":\"20240229\",\"areaID\":\"x+y\",\"unknown\":1}");
        assertEquals(200,result.statusCode());
        assertEquals("GET",method);
        assertNull(captured.getFirst("Authorization"));
        assertEquals("/service/general/trafficjam/process/listProcess",calls.getFirst().getPath());
        assertEquals(Set.of("areaID=x%2By","startTime=20240229"),Set.of(calls.getFirst().getRawQuery().split("&")));
        var data = json.readTree(result.body()).path("data");
        assertEquals(1,data.path("total").intValue());
        assertEquals(1,data.at("/datas/0/roadCenter/x").intValue());
        assertFalse(data.at("/datas/0").has("extra"));
        reply = "{\"errcode\":\"3\",\"errmsg\":\"denied\"}";
        assertEquals("400",json.readTree(post(name,"reader","{}").body()).path("code").asText());
        assertEquals(2,calls.size());
    }
}
