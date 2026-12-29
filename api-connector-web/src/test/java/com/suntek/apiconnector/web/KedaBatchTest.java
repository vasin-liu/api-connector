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
class KedaBatchTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private volatile int status = 200;
    private volatile com.sun.net.httpserver.Headers captured;
    private volatile String method, payload;
    private HttpServer stub;
    private ServletWebServerApplicationContext app;
    private String url;

    private volatile String loginBody,loginToken;
    @BeforeAll void start() throws Exception {
        stub = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        stub.createContext("/", exchange -> {
            try (exchange) {
                if (exchange.getRequestURI().getPath().equals("/kstp/oauth2/password")) {
                    loginBody = new String(exchange.getRequestBody().readAllBytes(),UTF_8);
                    loginToken = exchange.getRequestHeaders().getFirst("jwt-token");
                    byte[] bytes = ("{\"code\":\"0\",\"result\":{\"jwt_token\":\"local-session\"}}").getBytes(UTF_8);
                    exchange.sendResponseHeaders(200,bytes.length);
                    exchange.getResponseBody().write(bytes);
                    return;
                }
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
        app = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
            .run("--server.port=0","--pilot.enabled=false","--kedaadd.enabled=true","--kedaadd.token=reader","--kedaadd.username=test-user","--kedaadd.password=test-pass","--kedaadd.base=http://127.0.0.1:"+stub.getAddress().getPort(),
                 "--kedadelete.enabled=true","--kedadelete.token=reader","--kedadelete.username=test-user","--kedadelete.password=test-pass","--kedadelete.base=http://127.0.0.1:"+stub.getAddress().getPort(),
                 "--kedaedit.enabled=true","--kedaedit.token=reader","--kedaedit.username=test-user","--kedaedit.password=test-pass","--kedaedit.base=http://127.0.0.1:"+stub.getAddress().getPort(),
                 "--kedaquery.enabled=true","--kedaquery.token=reader","--kedaquery.username=test-user","--kedaquery.password=test-pass","--kedaquery.base=http://127.0.0.1:"+stub.getAddress().getPort());
        url = "http://127.0.0.1:"+app.getWebServer().getPort()+"/keda/privilegevehicles/";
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

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "queryFromOut,POST", "addFromOut,POST", "editFromOut,PUT", "deleteFromOut,DELETE"
    })
    void contract(String route,String verb) throws Exception {
        calls.clear();
        String device = "\"deviceIdList\":[\"sample\"],\"beginTime\":\"a\",\"endTime\":\"b\"";
        String body = switch (route) {
            case "queryFromOut" -> "{\"pageNo\":1,\"pageSize\":20}";
            case "addFromOut" -> "{\"plateNo\":\"sample\",\"plateColor\":\"blue\","+device+"}";
            case "editFromOut" -> "{\"id\":\"sample\","+device+"}";
            default -> "{\"id\":\"sample\"}";
        };
        assertEquals(401,post(route,"wrong",body).statusCode());
        assertEquals(400,post(route,"reader","{}").statusCode());
        if (route.startsWith("query"))
            assertEquals(400,post(route,"reader","{\"pageNo\":1,\"pageSize\":1001}").statusCode());
        assertTrue(calls.isEmpty());
        reply = route.startsWith("query") ? "{\"code\":200,\"data\":{\"total\":0,\"content\":[]}}" : "{\"code\":\"0\",\"result\":\"ok\"}";
        var response = post(route,"reader",body.replace("}",",\"jwt-token\":\"spoof\"}"));
        assertEquals(200,response.statusCode(),response.body());
        assertEquals("200",json.readTree(response.body()).path("code").asText(),response.body());
        assertEquals(List.of(URI.create("/jt-illegal/illegal/privilegevehicles/"+route)),calls);
        assertEquals(verb,method);
        assertEquals(json.readTree(body),json.readTree(payload));
        assertEquals("local-session",captured.getFirst("jwt-token"));
        assertNull(loginToken);
        assertEquals(json.readTree("{\"username\":\"test-user\",\"password\":\"test-pass\"}"),json.readTree(loginBody));
        reply = "{\"code\":403,\"message\":\"rejected\"}";
        assertEquals("060010",json.readTree(post(route,"reader",body).body()).path("code").asText());
        assertEquals(2,calls.size());
        reply = "{\"code\":403,\"message\":\"local-session\"}";
        assertFalse(post(route,"reader",body).body().contains("local-session"));
        assertEquals(3,calls.size());
        status = 401;
        try {
            reply = "{}";
            assertEquals(502,post(route,"reader",body).statusCode());
            assertEquals(4,calls.size());
        } finally {
            status = 200;
        }
    }
}
