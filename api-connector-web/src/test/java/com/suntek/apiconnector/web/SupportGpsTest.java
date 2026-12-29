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
class SupportGpsTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private record Call(String method, URI uri, String token, String directoryToken, String bearer, String cookie, String body) {}
    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private final List<com.sun.net.httpserver.Headers> received = new CopyOnWriteArrayList<>();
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
                received.add(headers);
                String grant = "{\"success\":true,\"result\":{\"token\":\"test-token\",\"str\":\"8cd2182b020f1d459a719234394e2f06\",\"timeOut\":3600}}";
                byte[] bytes = (exchange.getRequestURI().getPath().endsWith("/getToken") ? grant : reply).getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        String origin = "http://127.0.0.1:" + server.getAddress().getPort();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--qyhgps.enabled=true","--qyhgps.token=reader",
                        "--qyhgps.username=test-user","--qyhgps.agreed-key=0123456789abcdeffedcba9876543210",
                        "--qyhgps.sys-id=test-sys","--qyhgps.token-app-id=tapp","--qyhgps.token-api-key=tk+1",
                        "--qyhgps.gps-app-id=gapp","--qyhgps.gps-api-key=gk&2","--qyhgps.base="+origin);
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/qyh/supportVehicle/";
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

    private String hash(String text) {
        return com.suntek.apiconnector.runtime.pipeline.Sm3Hasher.hex(text.getBytes(UTF_8));
    }

    @Test void signedRead() throws Exception {
        String path = "getGps?plateNo=A12345";
        reply = "{\"success\":true,\"result\":[{\"PlateNo\":\"A12345\",\"Speed\":12,\"extra\":\"hidden\"}]}";
        assertEquals(401,post(path,"wrong","").statusCode());
        assertEquals(400,post("getGps","reader","").statusCode());
        assertTrue(calls.isEmpty());
        var response = post(path,"reader","");
        assertEquals(200,response.statusCode(),()->"calls="+calls.size());
        assertEquals(json.readTree("[{\"plateNo\":\"A12345\",\"speed\":12}]"),json.readTree(response.body()).path("data"));
        assertEquals(2,calls.size());
        String root = "/zhjt/sportservice/basic-api/gzqyh/open/api/";
        assertEquals(URI.create(root+"getToken?app_id=tapp&api_key=tk%2B1"),calls.getFirst().uri());
        var login = json.readTree(calls.getFirst().body());
        assertEquals("test-sys",login.path("sysId").asText());
        assertEquals(hash("test-user"+login.path("t").asText()+"0123456789abcdeffedcba9876543210"),login.path("sign").asText());
        assertEquals(URI.create(root+"queryGps?app_id=gapp&api_key=gk%262"),calls.getLast().uri());
        var headers = received.getLast();
        assertEquals("test-token",headers.getFirst("X-Access-Token"));
        assertEquals("test-user",headers.getFirst("X-Username"));
        assertEquals("test-sys",headers.getFirst("X-System"));
        assertEquals("{\"plateNo\":\"A12345\"}",calls.getLast().body());
        String material = calls.getLast().body()+"&_t="+headers.getFirst("X-Time")+"&symKey=symkey-fixture";
        assertEquals(hash(org.springframework.web.util.UriUtils.encode(material,UTF_8)),headers.getFirst("X-Sign"));
        for (var call : calls) {
            assertEquals("POST",call.method());
            assertNull(call.bearer());
            assertNull(call.cookie());
        }
        reply = "{\"success\":false,\"msg\":\"hidden\"}";
        assertEquals("500",json.readTree(post(path,"reader","").body()).path("code").asText());
        reply = "{\"success\":true}";
        assertEquals(502,post(path,"reader","").statusCode());
        reply = "{\"success\":true,\"result\":[{\"PlateNo\":\"test-token\"}]}";
        assertEquals(502,post(path,"reader","").statusCode());
        assertEquals(5,calls.size());
    }
}
