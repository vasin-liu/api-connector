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
class MapReadBatchTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    private volatile String captured;
    private volatile String method;
    private volatile String authorization;

    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                authorization = exchange.getRequestHeaders().getFirst("Authorization");
                calls.add(exchange.getRequestURI());
                captured = new String(exchange.getRequestBody().readAllBytes(), UTF_8);
                method = exchange.getRequestMethod();
                byte[] bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--crossing.enabled=true","--crossing.token=reader",
                        "--crossing.base=http://127.0.0.1:" + server.getAddress().getPort());
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/traffic/crossing/query";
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

    @Test
    void emptyEventPageUsesLegacyDefaults() throws Exception {
        calls.clear();
        reply = "{\"StatusCode\":200,\"Data\":[]}";
        var response = get("LatestCrossingEvent?pageNo=4&pageSize=30&crossingCode=%20","reader");
        assertEquals(200,response.statusCode());
        assertEquals(1,calls.size());
        assertEquals(Set.of("pageNo=4","pageSize=30"),Set.of(calls.getFirst().getQuery().split("&")));
        var page = json.readTree(response.body()).path("data");
        assertEquals(1,page.path("current").intValue());
        assertEquals(10,page.path("size").intValue());
        assertTrue(page.path("records").isArray() && page.path("records").isEmpty());
    }

    @TestFactory
    List<DynamicTest> routes() {
        return List.of("CrossingEventStat", "CrossingEventTop", "LatestCrossingEvent").stream()
                .map(name -> DynamicTest.dynamicTest(name, () -> {
                    calls.clear();
                    boolean top = name.endsWith("Top");
                    boolean page = name.startsWith("Latest");
                    String path = name + (top ? "?topN=4" : "?crossingCode=a") + "&crossingId=ignored&secret=fake";
                    assertEquals(401,get(path,"wrong").statusCode());
                    assertTrue(calls.isEmpty());
                    String data = top ? "[{\"Count\":\"4\",\"CrossingId\":\"x\"}]" :
                            page ? "[{\"Id\":123,\"Address\":\"a\"}]" :
                            "{\"Total\":9,\"CrossingEventVoList\":[{\"Count\":2,\"Rate\":0.1,\"unknown\":1}]}";
                    reply = "{\"StatusCode\":\"200\",\"OpDesc\":\"ok\",\"PageNum\":2,\"PageSize\":7,\"Total\":80,\"Data\":"+data+"}";
                    var result = get(path,"reader");
                    assertEquals(200,result.statusCode());
                    assertEquals(1,calls.size());
                    assertEquals("GET",method);
                    assertEquals("",captured);
                    assertNull(authorization);
                    assertEquals("/traffic-data-serv/crossing/query"+name,calls.getFirst().getPath());
                    assertEquals(top ? Set.of("topN=4") : page ? Set.of("pageNo=1","pageSize=10","crossingId=a") :
                            Set.of("crossingId=a"),Set.of(calls.getFirst().getQuery().split("&")));
                    var body = json.readTree(result.body());
                    assertEquals(page ? "处理成功" : "ok",body.path("message").asText());
                    var value = body.path("data");
                    if (top) {
                        assertEquals("x",value.at("/0/crossingCode").asText());
                        assertEquals(4,value.at("/0/count").intValue());
                    } else if (page) {
                        assertEquals("123",value.at("/records/0/id").asText());
                        assertEquals(80,value.path("total").intValue());
                        assertEquals(7,value.path("size").intValue());
                        assertEquals(2,value.path("current").intValue());
                        assertEquals(0,value.path("pages").intValue());
                    } else {
                        assertEquals(9,value.path("total").intValue());
                        assertEquals(0.1,value.at("/crossingEventVoList/0/rate").doubleValue());
                        assertFalse(value.at("/crossingEventVoList/0").has("unknown"));
                    }
                    reply = "{\"StatusCode\":410,\"OpDesc\":\"denied\"}";
                    var failure = json.readTree(get(name,"reader").body());
                    assertEquals("410",failure.path("code").asText());
                    assertFalse(failure.has("data"));
                    assertEquals(2,calls.size());
                    if (!page) assertNull(calls.getLast().getQuery());
                    reply = "{\"StatusCode\":200}";
                    assertEquals(502,get(path,"reader").statusCode());
                    assertEquals(3,calls.size());
                })).toList();
    }
}
