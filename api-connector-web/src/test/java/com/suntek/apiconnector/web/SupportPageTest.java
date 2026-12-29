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
class SupportPageTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    private volatile String captured;


    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestURI());
                captured = new String(exchange.getRequestBody().readAllBytes(), UTF_8);
                if (!exchange.getRequestMethod().equals("POST") || exchange.getRequestHeaders().containsKey("Authorization")) {
                    exchange.sendResponseHeaders(400,-1);
                    return;
                }
                byte[] bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        var args = new ArrayList<>(List.of("--server.port=0","--pilot.enabled=false"));
        List.of("qyhvehicle","qyhtask").forEach(scope -> {
            String prefix = "--"+scope+".";
            args.add(prefix+"enabled=true");
            args.add(prefix+"base=http://127.0.0.1:" + server.getAddress().getPort());
            args.add(prefix+"token=reader-"+scope);
            args.add(prefix+"app-id=app+"+scope);
            args.add(prefix+"api-key=secret&"+scope);
        });
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run(args.toArray(String[]::new));
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/qyh/";
    }

    @AfterAll
    void stop() {
        if (context != null) context.close();
        if (server != null) server.stop(0);
        client.close();
    }

    private HttpResponse<String> post(String path, String scope, String body) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base + path))
                .header("Authorization","Bearer reader-"+scope).header("Content-Type","application/json")
                .timeout(Duration.ofSeconds(15)).POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "supportVehicle,qyhvehicle,zhjt_base_taxi_info,全运会保障车辆信息,src_platform",
        "supportTask,qyhtask,zhjt_task_manage_1,全运会调度任务信息（给交警）,driver_id"
    })
    void read(String action,String scope,String business,String title,String key) throws Exception {
        calls.clear();
        String route = action+"/query";
        String body = "{\"current\":2,\"size\":3,\"plan_date\":\"2025-01-02\",\"businessID\":\"bad\"}";
        assertEquals(401,post(route,"wrong",body).statusCode());
        assertEquals(400,post(route,scope,"{\"startTime\":{}}").statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"retCode\":\"0\",\"retMsg\":\"ok\",\"countTotal\":8,\"retData\":[{\""+key+"\":\"demo\",\"extra\":\"hidden\"}]}";
        var result = post(route,scope,body);
        assertEquals(200,result.statusCode(),result.body());
        var page = json.readTree(result.body()).path("data");
        assertEquals("demo",page.at("/records/0/"+key).asText(),result.body());
        assertFalse(result.body().contains("hidden"));
        assertEquals(8,page.path("total").asInt());
        assertEquals(2,page.path("current").asInt());
        assertEquals(3,page.path("size").asInt());
        assertEquals(1,calls.size());
        assertEquals("/dcp/api/v1/getData",calls.getFirst().getPath());
        assertEquals(Set.of("app_id=app%2B"+scope,"api_key=secret%26"+scope),Set.of(calls.getFirst().getRawQuery().split("&")));
        var wire = json.readTree(captured);
        assertEquals(business,wire.path("businessID").asText());
        assertEquals(title,wire.path("appName").asText());
        assertTrue(wire.path("page").isTextual());
        assertEquals("2",wire.path("page").asText());
        assertEquals("3",wire.path("pageSize").asText());
        assertEquals(json.readTree("{\"current\":2,\"size\":3,\"plan_date\":\"2025-01-02\"}"),wire.path("data"));
        reply = "{\"retCode\":\"5\",\"retMsg\":\"denied\",\"retData\":[{\""+key+"\":\"hidden\"}]}";
        result = post(route,scope,"{}");
        assertEquals("400",json.readTree(result.body()).path("code").asText());
        assertFalse(result.body().contains("hidden"));
        assertEquals(2,calls.size());
    }
}
