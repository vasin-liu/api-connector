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
class TrafficMeiyaTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private record Call(String method, URI uri, String token, String directoryToken, String bearer, String cookie, String body) {}
    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private volatile String grant = "{\"code\":\"200\",\"data\":\"grant-demo\"}";
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                var headers = exchange.getRequestHeaders();
                var call = new Call(exchange.getRequestMethod(),exchange.getRequestURI(),headers.getFirst("KEY-USERTOKEN"),headers.getFirst("x_auth_token"),
                        headers.getFirst("Authorization"),headers.getFirst("Cookie"),
                        new String(exchange.getRequestBody().readAllBytes(),UTF_8));
                calls.add(call);
                byte[] bytes = (call.uri().getPath().contains("keyCheck") ? grant : reply).getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        String origin = "http://127.0.0.1:" + server.getAddress().getPort();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--trafficmeiya.enabled=true","--trafficmeiya.token=reader",
                        "--trafficmeiya.app-id=app+demo","--trafficmeiya.base="+origin);
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/traffic/meiya/";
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

    @Test void contract() throws Exception {
        String list = "kakouList";
        String flow = "kakouFlow?timeMillis=1700000000000&queryKey=a%2Bb";
        assertEquals(401,post(list,"wrong","").statusCode());
        assertEquals(400,post("kakouFlow?timeMillis=bad","reader","").statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"code\":\"200\",\"msg\":\"ok\",\"data\":[{\"id\":\"sample\",\"secret\":\"hidden\"}]}";
        var response = post(list,"reader","");
        assertEquals(200,response.statusCode(),response.body());
        assertEquals("sample",json.readTree(response.body()).at("/data/0/id").asText());
        assertFalse(response.body().contains("hidden"));
        var login = calls.getFirst();
        assertEquals("GET",login.method());
        assertEquals("/trafficSystem/checkKey/keyCheck?keyWords=app%2Bdemo",login.uri().toString());
        assertNull(login.bearer());
        assertNull(login.token());
        assertEquals(2,calls.size());
        assertEquals("/trafficBusinessApi/buizzq/getResources?zylx=bayonet",calls.getLast().uri().toString());
        assertEquals("grant-demo",calls.getLast().token());
        assertEquals("GET",calls.getLast().method());
        reply = "{\"code\":\"200\",\"msg\":\"ok\",\"data\":[{\"todayFlow\":5}]}";
        response = post(flow,"reader","");
        assertEquals(200,response.statusCode(),response.body());
        assertEquals(5,json.readTree(response.body()).at("/data/0/todayFlow").asInt());
        var call = calls.getLast();
        assertEquals("POST",call.method());
        assertEquals("/trafficBusinessApi/buizzq/getKklls",call.uri().toString());
        assertEquals("grant-demo",call.token());
        assertEquals(json.readTree("{\"queryKey\":\"a+b\",\"timeMillis\":1700000000000}"),json.readTree(call.body()));
        for (String route : List.of(list,flow)) {
            int before = calls.size();
            reply = "{\"code\":\"407\",\"msg\":\"fail\",\"data\":[]}";
            assertEquals("407",json.readTree(post(route,"reader","").body()).path("code").asText());
            reply = "{\"code\":\"200\",\"msg\":\"grant-demo\",\"data\":[]}";
            assertEquals(502,post(route,"reader","").statusCode());
            assertEquals(before+2,calls.size());
        }
        context.close();
        server.stop(0);
        calls.clear();
        grant = "{\"code\":\"401\",\"data\":\"ignored\"}";
        start();
        assertEquals(502,post(list,"reader","").statusCode());
        assertEquals(1,calls.size());
        assertEquals("/trafficSystem/checkKey/keyCheck",calls.getFirst().uri().getPath());
    }
}
