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
class NavinfoBatchTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    private volatile String captured;
    private volatile String method;

    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestURI());
                captured = exchange.getRequestHeaders().getFirst("Authorization");
                method = exchange.getRequestMethod();
                byte[] bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--navinfo.enabled=true","--navinfo.token=reader",
                        "--navinfo.base=http://127.0.0.1:" + server.getAddress().getPort());
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/navinfo/gzjj-qyh/dashboard/";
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

    @TestFactory
    List<DynamicTest> queries() {
        record Case(String path, String input, String query, String result, String pointer) {}
        return List.of(
            new Case("aoti/getAreaIndexList","subjectId=","subjectId=qyh-zhongdianquyu&areaId=",
                "{\"defineArea\":{\"time\":[{\"areaID\":\"v\"}]}}","/defineArea/time/0/areaID"),
            new Case("aoti/getAreaSomeTimeIndexByID","areaID=a&startTime=1&endTime=2","areaID=a&startTime=1&endTime=2",
                "[{\"areaID\":\"v\"}]","/0/areaID"),
            new Case("aoti/getAreaSomeTimeFlowByID","areaID=a&startTime=1&endTime=2","areaID=a&startTime=1&endTime=2",
                "[{\"areaName\":\"v\"}]","/0/areaName"),
            new Case("area/aroundJam","areaID=a","areaId=a&pageNum=1&pageSize=1000",
                "{\"list\":[{\"roadName\":\"v\"}]}","/0/roadName"),
            new Case("aoti/getReal","mainroadId=a%2Bb","mainroadId=a%2Bb","[{\"kkbh\":\"v\"}]","/0/kkbh")
        ).stream().map(c -> DynamicTest.dynamicTest(c.path(), () -> {
            calls.clear();
            String path = c.path()+"?"+c.input()+"&unknown=ignore";
            assertEquals(401,get(path,"other").statusCode());
            if (!c.path().endsWith("IndexList")) assertEquals(400,get(c.path(),"reader").statusCode());
            assertTrue(calls.isEmpty());
            reply = "{\"success\":true,\"message\":\"ok\",\"result\":"+c.result()+"}";
            var response = get(path,"reader");
            assertEquals(200,response.statusCode());
            var envelope = json.readTree(response.body());
            assertEquals("200",envelope.path("code").asText());
            assertEquals("v",envelope.path("data").at(c.pointer()).asText());
            assertEquals(1,calls.size());
            assertEquals("GET",method);
            assertNull(captured);
            assertEquals("/gzjj-qyh/dashboard/"+c.path(),calls.get(0).getPath());
            assertEquals(Set.of(c.query().split("&")),Set.of(calls.get(0).getRawQuery().split("&")));
            reply = "{\"success\":false,\"message\":\"denied\"}";
            var error = json.readTree(get(path,"reader").body());
            assertEquals("400",error.path("code").asText());
            assertEquals("denied",error.path("message").asText());
            assertEquals(2,calls.size());
        })).toList();
    }
}
