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
class NonVehicleTest {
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
                .run("--server.port=0","--pilot.enabled=false","--nvlookup.enabled=true","--nvlookup.token=nvlookup-reader","--nvlookup.base="+origin,
                "--nvlearning.enabled=true","--nvlearning.token=nvlearning-reader","--nvlearning.base="+origin,
                "--nvsync.enabled=true","--nvsync.token=nvsync-reader","--nvsync.base="+origin);
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/idpsnv/";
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

    private HttpResponse<String> lookup(String token,String suffix) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base+"personIllegalCollision/findByIdNumber"+suffix))
                .header("Authorization","Bearer "+token).timeout(Duration.ofSeconds(15)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test void lookup() throws Exception {
        calls.clear();
        assertEquals(401,lookup("wrong","?idNumber=demo").statusCode());
        assertEquals(400,lookup("nvlookup-reader","").statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"code\":\"200\",\"message\":\"ok\",\"data\":{\"illegalCount\":3,\"unknown\":\"hidden\"}}";
        var response = lookup("nvlookup-reader","?idNumber=demo%2B1");
        assertEquals(200,response.statusCode(),response.body());
        assertEquals(3,json.readTree(response.body()).at("/data/illegalCount").asInt());
        assertFalse(response.body().contains("hidden"));
        var call = calls.getFirst();
        assertEquals("GET",call.method);
        assertNull(call.bearer);
        assertEquals("/personIllegalCollision/findIllegalCollisionByIdNumber?idNumber=demo%2B1",call.uri.toString());
        reply = "{\"code\":\"409\",\"message\":\"denied\"}";
        assertEquals("409",json.readTree(lookup("nvlookup-reader","?idNumber=demo").body()).path("code").asText());
        assertEquals(2,calls.size());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "learningClearing/handleLearningClearing,nvlearning,learningStartTime,20260102",
        "nonVehicleIllegalMi/handleNonVehicleIllegalMi,nvsync,illegalTime,2026-01-02 14:30:00"
    })
    void write(String path,String scope,String field,String expected) throws Exception {
        calls.clear();
        String body = "{\"transno\":\"demo\",\"source\":\"fixture\",\"data\":[{\"id\":7,\""+field
                +"\":\"2026-01-02 14:30:00\",\"extra\":\"drop\"}]}";
        String token = scope+"-reader";
        assertEquals(401,post(path,"nvlookup-reader",body).statusCode());
        assertEquals(400,post(path,token,body.replace("01-02","02-31")).statusCode());
        assertEquals(400,post(path,token,"{\"data\":[]}").statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"code\":\"200\",\"message\":\"ok\",\"data\":{\"7\":false}}";
        var response = post(path,token,body);
        assertEquals(200,response.statusCode(),response.body());
        assertTrue(json.readTree(response.body()).at("/data/7").isBoolean());
        assertFalse(json.readTree(response.body()).at("/data/7").booleanValue());
        assertEquals(1,calls.size());
        var call = calls.getFirst();
        assertEquals("POST",call.method);
        assertNull(call.bearer);
        assertEquals("/"+path,call.uri.toString());
        assertEquals(expected,json.readTree(call.body).at("/data/0/"+field).asText());
        assertFalse(call.body.contains("drop"));
        reply = "{\"code\":\"200\",\"message\":\"ok\",\"data\":{\"7\":\"false\"}}";
        assertEquals(502,post(path,token,body).statusCode());
        reply = "{\"code\":\"409\",\"message\":\"denied\"}";
        assertEquals("409",json.readTree(post(path,token,body).body()).path("code").asText());
        assertEquals(3,calls.size());
    }
}
