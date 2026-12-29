package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;

import java.net.*;
import java.net.http.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class HikPmsBatchTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private record Call(String method, URI uri, com.sun.net.httpserver.Headers headers, byte[] body) {}
    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private String base;
    private volatile String reply;
    private HttpServer server;
    private ServletWebServerApplicationContext context;

    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.add(new Call(exchange.getRequestMethod(),exchange.getRequestURI(),exchange.getRequestHeaders(),
                        exchange.getRequestBody().readAllBytes()));
                byte[] response = reply.replace("ECHO_TOKEN",exchange.getRequestURI().getRawQuery().substring(6)).getBytes(UTF_8);
                exchange.sendResponseHeaders(200,response.length);
                exchange.getResponseBody().write(response);
            }
        });
        server.start();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--hikpms.enabled=true","--hikpms.token=reader",
                     "--hikpms.app-key=local-key","--hikpms.app-secret=local-secret",
                     "--hikpms.base=http://127.0.0.1:"+server.getAddress().getPort());
        base = "http://127.0.0.1:"+context.getWebServer().getPort()+"/hikvision/pms/";
    }

    @AfterAll
    void stop() {
        if (context != null) context.close();
        if (server != null) server.stop(0);
        client.close();
    }

    private HttpResponse<String> post(String path,String token,String body) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create(base+path))
                .timeout(java.time.Duration.ofSeconds(15)).header("Authorization","Bearer "+token)
                .header("X-Ca-Key","caller").header("X-Ca-Signature","caller");
        if (body.isEmpty()) builder.POST(HttpRequest.BodyPublishers.noBody());
        else builder.header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(body));
        return client.send(builder.build(),HttpResponse.BodyHandlers.ofString());
    }

    private record Scenario(String path, String input, String expected, String field, String key) {}

    @TestFactory
    List<DynamicTest> queries() {
        return List.of(
                new Scenario("getParkingInfo", "", "{\"appkey\":\"local-key\"}", "regionInfos","regionName"),
                new Scenario("getVehicleInOutRecordPage",
                        "{\"specialPass\":1,\"pageSize\":50,\"direction\":2,\"plateNo\":\"示例+\\\"\",\"pageNo\":3,\"token\":\"override\",\"appkey\":\"wrong\",\"cardNo\":null}",
                        "{\"appkey\":\"local-key\",\"pageNo\":3,\"pageSize\":50,\"plateNo\":\"示例+\\\"\",\"direction\":2,\"specialPass\":1}",
                        "VehicleInOutRecords","uniqueNo"),
                new Scenario("getPassVehicle",
                        "{\"direction\":1,\"syncTime\":\"2026-01-01 00:00:00\",\"secretKey\":\"wrong\"}",
                        "{\"appkey\":\"local-key\",\"syncTime\":\"2026-01-01 00:00:00\",\"direction\":1}",
                        "passVehicles","uniqueNo")
        ).stream().map(c -> DynamicTest.dynamicTest(c.path,() -> {
            calls.clear();
            reply = "{\"code\":0,\""+c.field+"\":[{\""+c.key+"\":\"test\",\"unknown\":1}],\"unknown\":2}";
            assertEquals(401,post(c.path,"wrong",c.input).statusCode());
            if (!c.input.isEmpty()) assertEquals(400,post(c.path,"reader","{}").statusCode());
            assertTrue(calls.isEmpty());
            var result = post(c.path,"reader",c.input);
            assertEquals(200,result.statusCode(),result.body());
            assertEquals(1,calls.size());
            var request = calls.getFirst();
            assertEquals("POST",request.method);
            assertEquals("/"+c.path,request.uri.getRawPath());
            assertNull(request.headers.getFirst("Authorization"));
            assertNull(request.headers.getFirst("X-Internal-Call"));
            assertEquals("application/json;charset=UTF-8",request.headers.getFirst("Content-Type"));
            assertEquals(c.expected,new String(request.body,UTF_8));
            var digest = java.security.MessageDigest.getInstance("MD5");
            String token = HexFormat.of().withUpperCase().formatHex(
                    digest.digest(("/"+c.path+c.expected+"local-secret").getBytes(UTF_8)));
            assertEquals("token="+token,request.uri.getRawQuery());
            var data = json.readTree(result.body()).path("data");
            assertEquals(0,data.path("code").asInt(-1));
            assertEquals("test",data.path(c.field).path(0).path(c.key).asText());
            assertFalse(result.body().contains("unknown"));
            reply = "{\"code\":35,\"errDesc\":\"denied\"}";
            result = post(c.path,"reader",c.input);
            assertEquals(200,result.statusCode());
            assertEquals(35,json.readTree(result.body()).at("/data/code").intValue());
            assertEquals("denied",json.readTree(result.body()).at("/data/errDesc").asText());
            assertEquals(2,calls.size());
            for (String leak : List.of("local-key","local-secret","ECHO_TOKEN")) {
                reply = "{\"code\":0,\"errDesc\":\""+leak+"\"}";
                result = post(c.path,"reader",c.input);
                assertEquals(502,result.statusCode());
                assertFalse(result.body().contains(token) || result.body().contains(leak));
            }
            reply = "{}";
            assertEquals(502,post(c.path,"reader",c.input).statusCode());
            assertEquals(6,calls.size());
        })).toList();
    }
}
