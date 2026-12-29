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
class CrossingBatchTest {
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
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--crossing.enabled=true","--crossing.token=reader",
                        "--crossing.base=http://127.0.0.1:" + server.getAddress().getPort());
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/holoCrossing-service/overview/query";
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

    @TestFactory
    List<DynamicTest> routes() {
        String cases = """
            CongestionAndSpeed POST realTimeAvgSpeed
            CrossingAvgSpeedStat POST avgSpeed
            CrossingRealTimeFlow POST longitude
            CrossingRealTimeSpace POST rate
            CrossingRealTimeWaitingLine POST length
            TimeTrendData POST todayList
            CrossingNum GET scalar
            CrossingEventTop GET crossingName
            CrossingEventStat GET eventType
            CrossingCongestionTop GET congestion
            LatestCrossingEvent GET eventId
            """;
        return cases.lines().map(line -> DynamicTest.dynamicTest(line, () -> {
            calls.clear();
            String[] c = line.split(" ");
            String path = c[0] + "?startTime=x&crossId=old&topN=3&pageSize=15&pageNo=2&bad=evil";
            var root = json.createObjectNode();
            var item = json.createObjectNode().put(c[2],"v").put("extra","x");
            switch (c[0]) {
                case "CrossingNum" -> root.put("Data",12);
                case "TimeTrendData" -> root.putObject("Data").putArray("TodayList").add(1);
                case "CrossingEventStat" -> root.putObject("Data").putArray("CrossingEventVoList").add(item);
                case "LatestCrossingEvent" -> root.put("Pages",7).put("PageNum",2).put("Total",99).putArray("Data").add(item);
                default -> {
                    if (c[1].equals("POST")) root.set("Data",item);
                    else root.putArray("Data").add(item);
                }
            }
            reply = root.toString();
            assertEquals(401,get(path,"wrong").statusCode());
            assertTrue(calls.isEmpty());
            var response = get(path,"reader");
            assertEquals(200,response.statusCode());
            var data = json.readTree(response.body()).path("data");
            assertEquals(1,calls.size());
            assertEquals(c[1],method);
            assertEquals("/traffic-data-serv/crossing/query"+c[0],calls.get(0).getPath());
            if (method.equals("POST")) {
                String key = c[0].equals("CrossingAvgSpeedStat") ? "beginTime" : "startTime";
                assertEquals(json.createObjectNode().put(key,"x"),json.readTree(captured));
                assertNull(calls.get(0).getQuery());
                assertEquals(c[0].equals("TimeTrendData") ? "[1]" : "v",data.path(c[2]).asText());
            } else if (c[0].equals("CrossingNum")) assertEquals("12",data.textValue());
            else {
                if (c[0].equals("CrossingEventStat")) assertEquals("crossingId=old",calls.get(0).getQuery());
                if (c[0].equals("CrossingEventTop")) assertEquals("topN=3",calls.get(0).getQuery());
                if (c[0].equals("LatestCrossingEvent")) {
                    assertEquals(7,data.path("current").intValue());
                    assertEquals(2,data.path("pages").intValue());
                    assertEquals(15,data.path("size").intValue());
                    data = data.path("records");
                }
                assertEquals("v",data.get(0).path(c[2]).asText());
            }
            reply = "{}";
            assertEquals(502,get(path,"reader").statusCode());
            assertEquals(2,calls.size());
        })).toList();
    }

    @Test
    void missingPage() throws Exception {
        calls.clear();
        assertEquals(400,get("LatestCrossingEvent","reader").statusCode());
        assertTrue(calls.isEmpty());
    }
}
