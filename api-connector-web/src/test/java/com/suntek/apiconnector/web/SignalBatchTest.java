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
class SignalBatchTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    private volatile String captured;
    private volatile String method;

    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestURI());
                captured = new String(exchange.getRequestBody().readAllBytes(), UTF_8);
                method = exchange.getRequestMethod();
                byte[] bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        var args = new ArrayList<>(List.of("--server.port=0","--pilot.enabled=false"));
        for (String scope : List.of("optimize","siteapply","sitestatus")) {
            args.add("--"+scope+".enabled=true");
            args.add("--"+scope+".token=reader-"+scope);
            args.add("--"+scope+".base=http://127.0.0.1:" + server.getAddress().getPort());
        }
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run(args.toArray(String[]::new));
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/pciAlgorithm/signal/";
    }

    @AfterAll
    void stop() {
        if (context != null) context.close();
        if (server != null) server.stop(0);
        client.close();
    }

    private HttpResponse<String> send(String path, String token) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(base+path))
                .header("Authorization","Bearer "+token).timeout(Duration.ofSeconds(10));
        if (!path.startsWith("site/status")) request.header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"siteCodes\":\"a\",\"siteCode\":\"b\",\"bad\":\"x\"}"));
        return client.send(request.build(),HttpResponse.BodyHandlers.ofString());
    }

    @TestFactory
    List<DynamicTest> operations() {
        return List.of("optimize","optimizeV2","optimizeV3","optimizeV4","generatestrategy","site/status","site/apply")
                .stream().map(path -> DynamicTest.dynamicTest(path, () -> {
                    calls.clear();
                    boolean get = path.equals("site/status");
                    boolean write = path.equals("site/apply");
                    String scope = write ? "siteapply" : get ? "sitestatus" : "optimize";
                    String target = path + (get ? "?siteCodes=a%2Bb" : "");
                    assertEquals(401,send(target,write ? "reader-optimize" : "wrong").statusCode());
                    assertTrue(calls.isEmpty());
                    reply = "{\"code\":200,\"msg\":\"ok\",\""+(get?"data":"obj")+"\":"
                            +(write ? "true" : "[{\"siteCode\":\"b\",\"unknown\":1}]")+"}";
                    var response = send(target,"reader-"+scope);
                    assertEquals(200,response.statusCode());
                    var result = json.readTree(response.body());
                    assertEquals("200",result.path("code").asText());
                    assertEquals(1,calls.size());
                    assertEquals(get ? "GET" : "POST",method);
                    assertEquals("/optimize/"+path.replace("optimize","infer"),calls.get(0).getPath());
                    if (get) assertEquals("siteCodes=a%2Bb",calls.get(0).getRawQuery());
                    else {
                        var body = json.readTree(captured);
                        assertFalse(body.has("bad"));
                        if (write) assertEquals(json.createObjectNode().put("siteCodes","a"),body);
                        else assertEquals("b",body.path("siteCode").asText());
                    }
                    if (write) assertTrue(result.path("data").asBoolean());
                    else {
                        assertEquals("b",result.at("/data/0/siteCode").asText());
                        assertFalse(result.at("/data/0").has("unknown"));
                        if (path.startsWith("optimize")) assertTrue(result.at("/data/0/seq").asText().matches("[0-9]{20}"));
                    }
                    reply = "{\"code\":409,\"msg\":\"rejected\"}";
                    assertEquals("409",json.readTree(send(target,"reader-"+scope).body()).path("code").asText());
                    assertEquals(2,calls.size());
                })).toList();
    }
}
