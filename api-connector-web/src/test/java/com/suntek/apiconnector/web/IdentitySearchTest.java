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
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class IdentitySearchTest {
    private volatile boolean reject;
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    private volatile String captured;
    private HttpServer login;
    private volatile com.sun.net.httpserver.Headers headers;
    private volatile String loginBody;
    private volatile int sessions;

    @BeforeAll
    void start() throws Exception {
        login = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        login.createContext("/xsp-auth/oauth2/token",exchange -> {
            try (exchange) {
                loginBody = new String(exchange.getRequestBody().readAllBytes(),UTF_8);
                if (exchange.getRequestHeaders().containsKey("Authorization")) {
                    exchange.sendResponseHeaders(400,-1);
                    return;
                }
                sessions++;
                if (reject) {
                    exchange.sendResponseHeaders(401,-1);
                    return;
                }
                byte[] bytes = "{\"access_token\":\"sample-token\",\"token_type\":\"Bearer\",\"expires_in\":7200}".getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        login.start();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestURI());
                captured = new String(exchange.getRequestBody().readAllBytes(),UTF_8);
                headers = exchange.getRequestHeaders();
                byte[] bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--identitysearch.enabled=true",
                        "--identitysearch.image-origin=https://fixture.invalid","--identitysearch.user-name=operator",
                        "--identitysearch.client-ip=127.0.0.1","--identitysearch.user-id-number=fixture-operator","--identitysearch.token=reader",
                     "--identitysearch.client-id=test-client","--identitysearch.client-secret=example-secret","--identitysearch.task-id=test-task",
                     "--identitysearch.token-base=http://127.0.0.1:"+login.getAddress().getPort(),
                     "--identitysearch.base=http://127.0.0.1:"+server.getAddress().getPort());
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "";
    }

    @AfterAll
    void stop() {
        if (context != null) context.close();
        if (server != null) server.stop(0);
        if (login != null) login.stop(0);
        client.close();
    }


    private HttpResponse<String> post(String path,String reader,String body) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base+path)).header("Authorization","Bearer "+reader)
                .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test void wrappers() throws Exception {
        String search = "/meiYa/identity/face/search?imgUrl=https://fixture.invalid/a";
        String single = "/personIdentify/getPersonInfo";
        String batch = "/third/faceService/identityVerification";
        for (var path : List.of(search,single,batch)) assertEquals(401,post(path,"wrong","{}").statusCode());
        assertEquals(1,json.readTree(post(single,"reader","{}").body()).path("OpCode").asInt());
        assertTrue(calls.isEmpty());
        reply = "{\"code\":1,\"msg\":\"ok\",\"states\":{\"total\":1},\"data\":{\"recommendResultList\":["
                +"{\"name\":\"fixture\",\"personId\":\"demo\",\"extra\":\"hidden\",\"gender\":\"2\"}]}}";
        var result = post(search,"reader","");
        assertEquals(200,result.statusCode());
        assertFalse(result.body().contains("hidden"));
        assertEquals("fixture",json.readTree(result.body()).at("/data/data/recommendResultList/0/name").asText());
        assertEquals("/search/viia/web/identity/faceSearch",calls.getFirst().toString());
        assertEquals("Bearer sample-token",headers.getFirst("Authorization"));
        assertEquals("fixture-operator",json.readTree(captured).at("/params/idCard").asText());
        String one = "{\"faceImageList\":[{\"faceImageUrl\":\"https://fixture.invalid/a\",\"personId\":\"a\"},{}]}";
        var row = json.readTree(post(single,"reader",one).body());
        assertEquals("999",row.at("/Data/0/idType").asText());
        assertEquals(2,calls.size());
        String many = "{\"condition\":{\"topN\":3,\"threshold\":0.75},\"faceImageList\":["
                +"{\"retrievalId\":\"a\",\"imageUrl\":\"https://fixture.invalid/b\"},"
                +"{\"retrievalId\":\"b\",\"imageUrl\":\"https://bad.invalid/b\"}]}";
        var rows = json.readTree(post(batch,"reader",many).body()).required("results");
        assertEquals("0",rows.at("/0/similarFaces/0/identificationIdType").asText());
        assertEquals("400",rows.at("/1/code").asText());
        assertEquals("75",json.readTree(captured).at("/params/threshold").asText());
        assertEquals("3",json.readTree(captured).at("/params/topNumber").asText());
        assertEquals(3,calls.size());
        reply = "{\"code\":1,\"msg\":\"sample-token\"}";
        assertEquals(502,post(search,"reader","").statusCode());
        assertEquals(4,json.readTree(post(single,"reader",one).body()).path("OpCode").asInt());
        assertEquals("400",json.readTree(post(batch,"reader",many).body()).at("/results/0/code").asText());
        assertEquals(6,calls.size());
    }
}
