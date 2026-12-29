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
class JsonWriteTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private volatile int status;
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
                exchange.sendResponseHeaders(status,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        stub.start();
        String origin = "http://127.0.0.1:"+stub.getAddress().getPort();
        app = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
            .run("--server.port=0","--pilot.enabled=false",
                 "--areacreate.enabled=true","--areacreate.token=area","--areacreate.base="+origin,
                 "--signalcontrol.enabled=true","--signalcontrol.token=control","--signalcontrol.base="+origin);
        url = "http://127.0.0.1:"+app.getWebServer().getPort();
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

    @TestFactory List<DynamicTest> writes() {
        return List.of("area","control").stream().map(token -> DynamicTest.dynamicTest(token,() -> {
            boolean area = token.equals("area");
            String path = area ? "/navinfo/gzjj-qyh/dashboard/aoti/addDefineArea" : "/unify/signal/changeStatusControl";
            String body = area ? "{\"areaName\":\"demo\",\"geoJson\":{\"type\":\"Polygon\"},\"extra\":1}"
                    : "{\"siteCode\":\"demo\",\"controlType\":2,\"value\":3,\"extra\":1}";
            calls.clear();
            assertEquals(401,post(path,area?"control":"area",body).statusCode());
            assertTrue(calls.isEmpty());
            status = 200;
            reply = area ? "{\"success\":true,\"result\":{\"areaId\":\"a\"}}"
                    : "{\"code\":200,\"obj\":{\"flag\":false,\"flagView\":\"wrong\"}}";
            var result = post(path,token,body);
            assertEquals(200,result.statusCode(),result.body());
            assertEquals(1,calls.size());
            assertEquals(area?"/gzjj-qyh/dashboard/aoti/addDefineArea":"/utcs/thirdapi/changeStatusControl",calls.getFirst().toString());
            assertNull(captured.getFirst("Authorization"));
            assertEquals("POST",method);
            assertFalse(payload.contains("extra"));
            var data = json.readTree(result.body()).path("data");
            if (area) {
                assertEquals("qyh-zhongdianquyu",json.readTree(payload).path("subjectId").asText());
                assertEquals("a",data.path("areaId").asText());
            } else {
                assertEquals(3,json.readTree(payload).path("value").intValue());
                assertEquals("成功",data.path("flagView").asText());
            }
            reply = area ? "{\"success\":false,\"message\":\"bad\"}" :
                    "{\"code\":400,\"msg\":\"bad\",\"data\":{\"flag\":true}}";
            var error = json.readTree(post(path,token,body).body());
            assertEquals("400",error.path("code").asText());
            if (!area) assertEquals("失败",error.at("/data/flagView").asText());
            status = 503;
            assertEquals(502,post(path,token,body).statusCode());
            assertEquals(3,calls.size());
        })).toList();
    }
}
