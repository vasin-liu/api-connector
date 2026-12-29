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
class FusionPageTest {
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
                .run("--server.port=0","--pilot.enabled=false","--fusionpage.enabled=true","--fusionpage.token=reader",
                        "--fusionpage.timeout-ms=5000","--fusionpage.base="+origin);
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/mapService/";
    }

    @AfterAll
    void stop() {
        if (context != null) context.close();
        if (server != null) server.stop(0);
        client.close();
    }

    private HttpResponse<String> get(String method, String reader) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base+method))
                .header("Authorization","Bearer "+reader).header("Content-Type","application/json")
                .header("Cookie","ignored=1").header("token","ignored").header("x_auth_token","ignored")
                .GET().timeout(Duration.ofSeconds(15)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test void page() throws Exception {
        String path = "videoFusedInfoPage";
        assertEquals(401,get(path,"wrong").statusCode());
        assertEquals(400,get(path+"?id=invalid","reader").statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"status\":\"200\",\"message\":\"ok\",\"data\":{\"total\":1,\"records\":[{\"deviceId\":\"D\",\"fusedParam\":{\"zoom\":3},\"extra\":\"hidden\"}]}}";
        var response = get(path+"?id=5000000000&name=A%26B&pageNum=2&orderBy=&token=ignored","reader");
        assertEquals(200,response.statusCode());
        assertEquals(3,json.readTree(response.body()).at("/data/records/0/fusedParam/zoom").asInt());
        assertFalse(response.body().contains("hidden"));
        var call = calls.getFirst();
        assertEquals("GET",call.method());
        assertEquals("/mapserver-service/videoFusedInfo/v2/page",call.uri().getPath());
        assertEquals(Set.of("id=5000000000","name=A%26B","pageNum=2"),Set.of(call.uri().getRawQuery().split("&")));
        assertNull(call.bearer());
        assertNull(call.cookie());
        reply = "{\"status\":409,\"message\":\"failed\"}";
        assertEquals("409",json.readTree(get(path,"reader").body()).path("code").asText());
        reply = "{\"status\":200,\"data\":{}}";
        assertEquals(502,get(path,"reader").statusCode());
        assertEquals(3,calls.size());
    }
}
