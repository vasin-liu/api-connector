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
class MonitorBatchTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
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
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        stub.start();
        app = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
            .run("--server.port=0","--pilot.enabled=false","--monitor.enabled=true","--monitor.token=reader",
                 "--monitor.cat-id=default","--monitor.base=http://127.0.0.1:"+stub.getAddress().getPort());
        url = "http://127.0.0.1:"+app.getWebServer().getPort()+"/bigData/";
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

    @TestFactory List<DynamicTest> statistics() {
        return List.of("totalStatV2","queryApiTopV2","queryApiTrendV2").stream().map(name ->
            DynamicTest.dynamicTest(name, () -> {
                calls.clear();
                boolean get = name.equals("queryApiTopV2");
                boolean total = name.equals("totalStatV2");
                String data = total ? "{\"ApiTotal\":7,\"extra\":1}" : "[{\"Count\":7,\"extra\":1}]";
                reply = "{\"StatusCode\":\"200\",\"OpDesc\":\"ok\",\"Data\":"+data+"}";
                assertEquals(401,post(name,"bad","{}").statusCode());
                assertEquals(400,post(name,"reader",get ? "{\"num\":\"x\"}" : "{\"createMode\":{}}").statusCode());
                assertTrue(calls.isEmpty());
                var response = post(name,"reader","{\"provider\":\"中 +&\",\"ignored\":\"secret\"}");
                assertEquals(200,response.statusCode(),response.body());
                assertEquals(1,calls.size());
                assertEquals("/data-market/serverMonit/"+name,calls.getFirst().getPath());
                assertEquals(get ? "GET":"POST",method);
                assertNull(captured.getFirst("Authorization"));
                if (!get) assertEquals("application/x-www-form-urlencoded",captured.getFirst("Content-Type"));
                String values = get ? calls.getFirst().getRawQuery() : payload;
                assertEquals(Set.of("catId=default","provider=中 +&"),Arrays.stream(values.split("&"))
                    .map(v -> URLDecoder.decode(v,UTF_8)).collect(java.util.stream.Collectors.toSet()));
                assertEquals(7,json.readTree(response.body()).at(total ? "/data/ApiTotal":"/data/0/Count").intValue());
                assertFalse(response.body().contains("extra"));
                reply = "{\"StatusCode\":\"403\",\"OpCode\":\"0\",\"OpDesc\":\"denied\"}";
                assertEquals("403",json.readTree(post(name,"reader","{\"catId\":\"custom\"}").body()).path("code").asText());
                assertEquals(2,calls.size());
                assertEquals("catId=custom",get ? calls.getLast().getRawQuery() : payload);
            })).toList();
    }
}
