package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.net.*;
import java.net.http.*;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.*;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class PilotTest {
    static class FixedClock {
        @Bean @Primary
        Clock testClock() {
            return Clock.fixed(Instant.ofEpochMilli(1700000000000L), ZoneOffset.UTC);
        }
    }

    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private String origin;

    private HttpResponse<String> get(String query, String token) throws Exception {
        return getPath("/map/suggestion?" + query, token);
    }

    private HttpResponse<String> getPath(String path, String token) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(origin + path))
                .timeout(Duration.ofSeconds(8)).header("Authorization", "Bearer " + token).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void pilot() throws Exception {
        var calls = new AtomicInteger();
        var received = new AtomicReference<URI>();
        var reply = new AtomicReference<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.incrementAndGet();
                received.set(exchange.getRequestURI());
                if ("slow".equals(reply.get())) {
                    try { Thread.sleep(3000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                }
                byte[] bytes = reply.get().getBytes(UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        try (var context = new SpringApplicationBuilder(WebApplication.class, FixedClock.class)
                .run("--server.port=0", "--pilot.base=http://127.0.0.1:" + server.getAddress().getPort(),
                        "--pilot.ak=fixture-key", "--pilot.token=test", "--pilot.timeout-ms=1500")) {
            origin = "http://127.0.0.1:" + ((ServletWebServerApplicationContext) context).getWebServer().getPort();
            assertEquals(404, HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                    URI.create(origin + "/gaode/traffic/listInter")).POST(HttpRequest.BodyPublishers.noBody()).build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode());
            assertEquals(404, getPath("/baiduJiaotong/event/alarmlist", "test").statusCode());
            assertEquals(401, get("query=x&region=y", "wrong").statusCode());
            assertEquals(400, get("query=x", "test").statusCode());
            assertEquals(0, calls.get());
            var cases = json.readTree(Path.of("../docs/migration/cases.json").toFile());
            int count = 0;
            for (var sample : cases) {
                if (!"GET /map/suggestion".equals(sample.path("id").asText())) continue;
                count++;
                var params = sample.at("/request/query");
                String query = params.get("query").asText();
                String region = params.get("region").asText();
                var expected = sample.at("/expected/body");
                reply.set(switch (sample.get("scenario").asText()) {
                    case "success" -> """
                            {"status":0,"message":"ok","result":[
                              {"name":"示例甲","uid":"mock-1","unknown":1},
                              {"name":"示例乙","uid":"mock-2"}]}
                            """;
                    case "empty" -> """
                            {"status":0,"message":"ok","result":[]}
                            """;
                    case "vendor-error" -> """
                            {"status":1,"message":"模拟上游拒绝","result":null}
                            """;
                    default -> "no upstream expected";
                });
                int before = calls.get();
                var response = get("query=" + URLEncoder.encode(query, UTF_8) + "&region="
                        + URLEncoder.encode(region, UTF_8) + "&ak=override", "test");
                assertEquals(200, response.statusCode(), sample.path("scenario").asText());
                assertEquals(expected, json.readTree(response.body()));
                assertEquals(before + (query.isEmpty() ? 0 : 1), calls.get());
                if (!query.isEmpty()) {
                    assertEquals("/place/v2/suggestion", received.get().getPath());
                    Map<String,String> actual = new HashMap<>();
                    for (String field : received.get().getRawQuery().split("&")) {
                        String[] pair = field.split("=", 2);
                        assertNull(actual.put(pair[0], URLDecoder.decode(pair[1], UTF_8)));
                    }
                    assertEquals(Map.of("query",query,"region",region,"city_limit","true",
                            "output","json","ak","fixture-key"), actual);
                }
            }
            assertEquals(4, count);
            int previous = calls.get();
            String driving = "/map/driving?origin=23%2C113&destination=24%2C114&ak=bad&baseUrl=bad";
            assertEquals(401, getPath(driving, "invalid").statusCode());
            assertEquals(400, getPath("/map/driving?origin=a", "test").statusCode());
            assertTrue(getPath("/map/driving?origin=&destination=x", "test").body().contains("起始坐标不能为空"));
            assertTrue(getPath("/map/driving?origin=x&destination=", "test").body().contains("目的坐标不能为空"));
            assertEquals(previous, calls.get());
            reply.set("""
                    {"status":0,"message":"ok","result":{"origin":{"lat":23,"lng":113,"extra":1},
                    "destination":{"lat":24,"lng":114},"routes":[{"route_md5":"a","steps":[{"x":1}],
                    "distance":10,"traffic_condition":2,"extra":123}],"internal":true}}
                    """);
            var route = getPath(driving, "test");
            assertEquals(200, route.statusCode());
            assertEquals(json.readTree("""
                    {"code":"200","message":"ok","timestamp":1700000000000,"data":{
                    "origin":{"lat":23,"lng":113},"destination":{"lat":24,"lng":114},
                    "routes":[{"route_md5":"a","steps":[{"x":1}],"distance":10,"traffic_condition":2}]}}
                    """), json.readTree(route.body()));
            assertEquals("/directionlite/v1/driving", received.get().getPath());
            assertEquals(Set.of("origin=23,113","destination=24,114","ak=fixture-key"),
                    Set.of(URLDecoder.decode(received.get().getRawQuery(), UTF_8).split("&")));
            reply.set("""
                    {"status":0,"message":"ok","result":[]}
                    """);
            assertEquals(502, getPath(driving, "test").statusCode());
            assertEquals(200, get("query=x&region=y", "test").statusCode());
            reply.set("""
                    {"status":1,"message":"rejected fixture-key"}
                    """);
            var leaked = get("query=x&region=y", "test");
            assertEquals(502, leaked.statusCode());
            assertFalse(leaked.body().contains("fixture-key"));
            reply.set("bad json");
            assertEquals(502, get("query=x&region=y", "test").statusCode());
            reply.set("slow");
            assertEquals(504, get("query=x&region=y", "test").statusCode());
        } finally {
            server.stop(0);
            client.close();
        }
    }
}
