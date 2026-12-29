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
class UccReadsTest {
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
                .run("--server.port=0","--pilot.enabled=false","--uccreads.enabled=true","--uccreads.token=reader",
                        "--uccreads.base="+origin);
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/gz/ucc/";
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
                .method(method.startsWith("validate") ? "GET" : "POST",HttpRequest.BodyPublishers.ofString(body)).timeout(Duration.ofSeconds(15)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "validateUserToken?userToken=demo%2B1,/token-server/sapi/validateusertoken,userToken",
        "validateAppToken?appToken=demo%2B1,/token-server/sapi/validateapptoken,appToken",
        "queryPersonV2,/uac/openAPI/queryPerson/v2?size=1&ids=A%26B,person",
        "queryOrgV2,/uac/openAPI/queryorg/v2,org"
    })
    void read(String path,String target,String kind) throws Exception {
        calls.clear();
        boolean validation = kind.endsWith("Token");
        String body = validation ? "" : "{\"data\":{\"ids\":\"A&B\",\"orgCode\":\"D\",\"token\":\"ignored\"}}";
        assertEquals(401,post(path,"wrong",body).statusCode());
        assertEquals(400,post(path.split("[?]")[0],"reader","{}").statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"status\":\"0000\",\"result\":{\"start\":0,\"size\":1,\"total\":3,\"rows\":[{\"id\":\"demo\",\"secret\":\"hidden\"}]}}";
        var response = post(path,"reader",body);
        assertEquals(200,response.statusCode());
        assertFalse(response.body().contains("hidden"));
        var data = json.readTree(response.body()).path("data");
        if (validation) assertTrue(data.asBoolean());
        else {
            assertEquals(0,data.path("current").asInt(-1));
            assertEquals(3,data.path("total").asInt());
            assertEquals("demo",data.at("/records/0/id").asText());
        }
        var call = calls.getFirst();
        assertEquals("POST",call.method());
        assertEquals(URI.create(target),call.uri());
        assertNull(call.bearer());
        assertNull(call.cookie());
        if (validation) assertEquals(kind+"=demo%2B1",call.body());
        else if (kind.equals("person")) assertEquals("",call.body());
        else assertEquals(json.readTree("{\"orgCode\":\"D\",\"start\":0,\"size\":1000}"),json.readTree(call.body()));
        reply = "{\"status\":\"9999\",\"message\":\"hidden\"}";
        var rejected = post(path,"reader",body);
        assertEquals("500",json.readTree(rejected.body()).path("code").asText());
        assertFalse(rejected.body().contains("hidden"));
        reply = "{}";
        assertEquals(502,post(path,"reader",body).statusCode());
        assertEquals(3,calls.size());
    }
}
