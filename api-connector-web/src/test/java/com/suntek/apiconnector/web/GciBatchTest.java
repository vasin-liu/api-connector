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
class GciBatchTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    private volatile String captured;
    private List<String> cases;

    @BeforeAll
    void start() throws Exception {
        try (var input = getClass().getResourceAsStream("/gci-contracts.txt")) {
            cases = new String(input.readAllBytes(), UTF_8).lines().toList();
        }
        assertEquals(33,cases.size());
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
        cases.stream().map(x -> x.split("[|]")[1]).distinct().forEach(scope -> {
            String prefix = "--"+scope+".";
            args.add(prefix+"enabled=true");
            args.add(prefix+"base=http://127.0.0.1:" + server.getAddress().getPort());
            args.add(prefix+"token=reader-"+scope);
            args.add(prefix+"app-id=app+"+scope);
            args.add(prefix+"api-key=secret&"+scope);
        });
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run(args.toArray(String[]::new));
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/gci/";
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

    @TestFactory
    List<DynamicTest> pages() {
        return cases.stream().map(line -> DynamicTest.dynamicTest(line.split("[|]")[0], () -> {
            calls.clear();
            String[] c = line.split("[|]");
            String input = "{\"businessID\":\"fake\",\"appName\":\"fake\",\"app_id\":\"fake\",\"data\":{\"unknown\":1}}";
            assertEquals(401,post(c[0],"wrong",input).statusCode());
            assertTrue(calls.isEmpty());
            var result = json.createObjectNode().put("retCode","0").put("countTotal","123");
            boolean parking = c[0].equals("parkingLotPage");
            result.putArray("retData").addObject().put(parking ? "DAY_TIME_CHARGE_STANDARD" : c[4],"v").put("unknown",1);
            reply = result.toString();
            var response = post(c[0],c[1],input);
            assertEquals(200,response.statusCode());
            assertEquals(1,calls.size());
            assertEquals("/dcp/api/v1/getData",calls.get(0).getPath());
            assertEquals(Set.of("app_id=app%2B"+c[1],"api_key=secret%26"+c[1]),
                    Set.of(calls.get(0).getRawQuery().split("&")));
            var body = json.readTree(captured);
            assertEquals(c[2],body.path("appName").asText());
            assertEquals(c[3],body.path("businessID").asText());
            assertFalse(captured.contains("fake") || captured.contains("unknown"));
            assertEquals(parking,body.path("page").isTextual());
            assertEquals(1,body.path("page").asInt());
            assertEquals(parking ? 10 : 1000,body.path("pageSize").asInt());
            var out = json.readTree(response.body());
            assertEquals("200",out.path("code").asText());
            assertEquals("处理成功",out.path("message").asText());
            assertEquals(123,out.at("/data/total").asInt());
            assertEquals(1,out.at("/data/records/0").size());
            assertEquals("v",out.at("/data/records/0").path(c[4]).asText());
            reply = "{\"retCode\":\"9001\",\"retMsg\":\"vendor\"}";
            var error = json.readTree(post(c[0],c[1],input).body());
            assertEquals("400",error.path("code").asText());
            assertEquals("9001",error.path("message").asText());
            assertFalse(error.has("data"));
            assertEquals(2,calls.size());
        })).toList();
    }

    @Test
    void incrementalWindow() throws Exception {
        calls.clear();
        String path = "busCompanyDistrictPage";
        assertEquals(400,post(path,"gci","{\"data\":{\"begin_date\":\"bad\"}}").statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"retCode\":\"0\",\"retData\":[],\"countTotal\":0}";
        var response = post(path,"gci","{\"page\":2,\"pageSize\":15,\"data\":{\"begin_date\":\"2026-01-01\",\"end_date\":\"2026-01-02\"}}");
        assertEquals("2026-01-01",json.readTree(captured).at("/data/begin_date").asText());
        assertEquals("2026-01-02",json.readTree(captured).at("/data/end_date").asText());
        var page = json.readTree(response.body()).path("data");
        assertEquals(2,page.path("current").intValue());
        assertEquals(15,page.path("size").intValue());
        assertTrue(page.path("records").isArray());
    }
}
