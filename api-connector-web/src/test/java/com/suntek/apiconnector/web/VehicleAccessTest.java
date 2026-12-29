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
class VehicleAccessTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    private volatile com.sun.net.httpserver.Headers captured;
    private volatile String method;
    private volatile int expire = 3600;
    private volatile String payload;
    private final List<com.sun.net.httpserver.Headers> history = new CopyOnWriteArrayList<>();

    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestURI());
                captured = exchange.getRequestHeaders();
                method = exchange.getRequestMethod();
                history.add(captured);
                payload = new String(exchange.getRequestBody().readAllBytes(),UTF_8);
                byte[] bytes = (exchange.getRequestURI().getPath().equals("/openapi-platform/api/getAccessToken") ?
                        "{\"code\":200,\"data\":{\"expiresIn\":"+expire+",\"accessToken\":\"session+demo\"}}" : reply).getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--xinshiqi.enabled=true","--xinshiqi.token=reader","--xinshiqi.client-id=app-demo","--xinshiqi.client-secret=secret-demo","--xinshiqi.x-from=fixture",
                        "--xinshiqi.base=http://127.0.0.1:" + server.getAddress().getPort());
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/xinshiqi/";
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

    private HttpResponse<String> track(String token,String body) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base+"getTrackList?signature=spoof"))
                .header("Authorization","Bearer "+token).header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).timeout(Duration.ofSeconds(15)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans={false,true})
    void query(boolean batch) throws Exception {
        int before = calls.size();
        String input = "{\"vin\":[\"demo\"],\"beginTime\":\"ignored\",\"access_token\":\"spoof\"}";
        assertEquals(401,(batch ? track("bad",input):get("getVehicleList","bad")).statusCode());
        if (batch) assertEquals(400,track("reader","{}").statusCode());
        assertEquals(before,calls.size());
        reply = "{\"code\":10000,\"message\":\"ok\",\"data\":[{\"vin\":\"demo\",\"extra\":\"hidden\"}]}";
        var response = batch ? track("reader",input):get("getVehicleList?access_token=spoof","reader");
        assertEquals(200,response.statusCode(),response.body());
        assertEquals("demo",json.readTree(response.body()).at("/data/0/vin").asText(),response.body());
        assertFalse(response.body().contains("hidden"));
        assertEquals("/openapi-platform/api/getAccessToken",calls.getFirst().getPath());
        assertEquals(Set.of("client_id=app-demo","client_secret=secret-demo","grant_type=client_credentials"),
                Set.of(calls.getFirst().getRawQuery().split("&")));
        assertEquals(batch?"POST":"GET",method);
        assertEquals("/openapi-server/slvapi/"+(batch?"batchGetVehicleList":"getVehicleList"),calls.getLast().getPath());
        if (batch) assertEquals(json.readTree("[\"demo\"]"),json.readTree(payload));
        assertEquals("fixture",captured.getFirst("X-from"));
        assertNull(captured.getFirst("Authorization"));
        assertNull(captured.getFirst("X-Vehicle-Session"));
        var args = new HashMap<String,String>();
        for (String pair : calls.getLast().getRawQuery().split("&")) {
            var fields = pair.split("=",2);
            assertNull(args.put(fields[0],URLDecoder.decode(fields[1],UTF_8)));
        }
        assertEquals("session+demo",args.remove("access_token"));
        String stamp = args.remove("timeStamp"), nonce = args.remove("nonce");
        assertTrue(stamp.matches("[0-9]{10}"));
        assertTrue(nonce.matches("[1-9]{2}"));
        String canonical = java.util.stream.Stream.of("secret-demo",stamp,nonce).sorted()
                .collect(java.util.stream.Collectors.joining());
        assertEquals(HexFormat.of().withUpperCase().formatHex(java.security.MessageDigest.getInstance("SHA-1")
                .digest(canonical.getBytes(UTF_8))),args.remove("signature"));
        assertTrue(args.isEmpty());
        before = calls.size();
        reply = "{\"code\":400,\"message\":\"denied\",\"data\":[]}";
        response = batch ? track("reader",input):get("getVehicleList","reader");
        assertEquals("400",json.readTree(response.body()).path("code").asText());
        reply = "{\"code\":400,\"message\":\"session+demo\"}";
        assertEquals(502,(batch ? track("reader",input):get("getVehicleList","reader")).statusCode());
        assertEquals(before+2,calls.size());
    }
}
