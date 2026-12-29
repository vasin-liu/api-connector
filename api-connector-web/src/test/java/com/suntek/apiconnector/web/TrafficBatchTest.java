package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class TrafficBatchTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestURI());
                if (!exchange.getRequestMethod().equals("GET") || exchange.getRequestHeaders().containsKey("Authorization")) {
                    exchange.sendResponseHeaders(400,-1);
                    return;
                }
                byte[] bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--traffic.enabled=true",
                     "--traffic.base=http://127.0.0.1:" + server.getAddress().getPort(),
                     "--traffic.token=reader","--traffic.ak=server+key","--traffic.timeout-ms=10000");
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/baiduJiaotong";
    }

    @AfterAll
    void stop() {
        if (context != null) context.close();
        if (server != null) server.stop(0);
        client.close();
    }

    private HttpResponse<String> get(String path, Map<String,String> args, String token) throws Exception {
        String query = args.entrySet().stream().map(e -> e.getKey()+"="+URLEncoder.encode(e.getValue(),UTF_8))
                .collect(Collectors.joining("&"));
        return client.send(HttpRequest.newBuilder(URI.create(base+path+"?ak=spoof&unknown=bad&"+query))
                .timeout(Duration.ofSeconds(15)).header("Authorization","Bearer "+token).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private void verifyWire(String path, Map<String,String> expected) {
        URI uri = calls.getLast();
        assertEquals(path, uri.getPath());
        Map<String,String> actual = new HashMap<>();
        for (String pair : uri.getRawQuery().split("&")) {
            String[] parts = pair.split("=",2);
            assertNull(actual.put(parts[0], URLDecoder.decode(parts[1],UTF_8)));
        }
        assertEquals("server+key",actual.remove("ak"));
        assertEquals(expected,actual);
    }

    @TestFactory
    List<DynamicTest> contracts() throws Exception {
        try (var reader = new BufferedReader(new InputStreamReader(
                getClass().getResourceAsStream("/traffic-contracts.txt"),UTF_8))) {
            var rows = reader.lines().filter(line -> !line.startsWith("#")).map(line -> line.split("\\|")).toList();
            var paths = rows.stream().map(row -> "/baiduJiaotong"+row[0]).collect(Collectors.toSet());
            assertEquals(22, paths.size());
            assertEquals(paths, context.getBean(OperationRegistry.Catalog.class).operations().stream()
                    .filter(op -> op.instance().equals("BAIDU_TRAFFIC")).map(OperationRegistry.Operation::path)
                    .collect(Collectors.toSet()));
            return rows.stream().map(row -> DynamicTest.dynamicTest(row[0], () -> verify(row))).toList();
        }
    }

    private void verify(String[] row) throws Exception {
        String path = row[0];
        int before = calls.size();
        Map<String,String> args = new LinkedHashMap<>();
        for (String field : row[2].split(" ")) {
            String name = field.replace("!","").replace("#","");
            args.put(name, field.contains("#") ? "2" : "中 +&" + name);
        }
        assertEquals(401,get(path,args,"wrong").statusCode());
        if (row[2].startsWith("!")) assertEquals(400,get(path,Map.of(),"reader").statusCode());
        assertEquals(before,calls.size());
        var expected = json.readTree(row[3]);
        var vendor = expected.deepCopy();
        if (vendor instanceof ObjectNode obj && obj.has("list") && !path.endsWith("detail"))
            obj.set("dataList",obj.remove("list"));
        ((ObjectNode)(vendor.isArray() ? vendor.get(0) : vendor)).put("unmapped","drop");
        reply = json.createObjectNode().put("status",0).put("message","ok").set("result",vendor).toString();
        var success = get(path,args,"reader");
        assertEquals(200,success.statusCode());
        var result = json.readTree(success.body());
        assertEquals("200",result.path("code").asText());
        assertEquals(expected,result.get("data"));
        verifyWire(row[1],args);
        reply = "{\"status\":1,\"message\":\"拒绝\"}";
        if (!row[2].startsWith("!")) args.clear();
        var failure = json.readTree(get(path,args,"reader").body());
        assertEquals("400",failure.path("code").asText());
        assertEquals("拒绝",failure.path("message").asText());
        assertFalse(failure.has("data"));
        verifyWire(row[1],path.equals("/keyroad/roadrank") ? Map.of("pageindex","1","pagecount","10") : args);
        assertEquals(before+2,calls.size());
    }

    @Test
    void explicitEmptyAndInvalidNumber() throws Exception {
        reply = "{\"status\":0,\"message\":\"ok\",\"result\":[]}";
        assertEquals(200,get("/event/alarmlist",Map.of("nodeId",""),"reader").statusCode());
        verifyWire("/openapi/v2/event/alarmlist",Map.of("nodeId",""));
        int before = calls.size();
        assertEquals(400,get("/keyroad/roadrank",Map.of("pagecount","bad"),"reader").statusCode());
        assertEquals(before,calls.size());
    }
}
