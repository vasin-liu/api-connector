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
class TimetableTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private record Call(String method, URI uri, String token, String directoryToken, String bearer, String cookie, String body) {}
    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private HttpServer server, weekly;
    private ServletWebServerApplicationContext context;
    private String base;

    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        com.sun.net.httpserver.HttpHandler handler = exchange -> {
            try (exchange) {
                var headers = exchange.getRequestHeaders();
                var call = new Call(exchange.getRequestMethod(),exchange.getRequestURI(),headers.getFirst("token"),headers.getFirst("x_auth_token"),
                        headers.getFirst("Authorization"),headers.getFirst("Cookie"),
                        new String(exchange.getRequestBody().readAllBytes(),UTF_8));
                if (exchange.getLocalAddress().getPort()==server.getAddress().getPort() && call.uri().getPath().startsWith("/v1/")) {
                    exchange.sendResponseHeaders(404,-1);
                    return;
                }
                calls.add(call);
                byte[] bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        };
        server.createContext("/",handler);
        weekly = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        weekly.createContext("/",exchange -> {
            if (!exchange.getRequestURI().getPath().equals("/v1/agent/interface/getTimetable")) {
                exchange.sendResponseHeaders(404,-1);
                exchange.close();
            } else handler.handle(exchange);
        });
        weekly.start();
        server.start();
        String origin = "http://127.0.0.1:" + server.getAddress().getPort();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--timetable.enabled=true","--timetable.token=reader",
                        "--timetable.base="+origin,"--timetable.weekly-base=http://127.0.0.1:"+weekly.getAddress().getPort());
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/schedulePlan/";
    }

    @AfterAll
    void stop() {
        if (context != null) context.close();
        if (weekly != null) weekly.stop(0);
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

    @Test void dispatch() throws Exception {
        String path = "getScheduleData";
        String daily = "{\"code3rd\":\"xinKong\",\"crossId\":\"S\",\"dayTime\":\"2025-01-01\"}";
        String weeklyBody = daily.replace("xinKong","yunChuang");
        assertEquals(401,post(path,"wrong",daily).statusCode());
        assertEquals(400,post(path,"reader",daily.replace("xinKong","other")).statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"code\":200,\"obj\":[{\"scheduleWeeks\":\"1\",\"scheduleDays\":\"2\",\"dayPlanList\":[{\"dayPlanTime\":\"08:00~12:00\",\"planCode\":\"P\"}]}]}";
        var day = json.readTree(post(path,"reader",daily).body()).at("/data/0");
        assertEquals("WEEK",day.at("/signalPlanSchedule/scheduleType").asText());
        assertEquals("08:00",day.at("/details/0/startTime").asText());
        assertEquals("12:00",day.at("/details/0/endTime").asText());
        assertEquals(URI.create("/utcs/basscheduleinfo/getschedulelist"),calls.getFirst().uri());
        assertEquals(json.readTree("{\"siteCode\":\"S\",\"timeInterval\":\"00:00~23:59\",\"dayTime\":\"2025-01-01\"}"),json.readTree(calls.getFirst().body()));
        reply = "{\"code\":\"1000\",\"data\":{\"timetables\":[{\"param\":\"B\",\"timePoint\":\"12:00\",\"week\":\"周一,星期日\"},{\"param\":\"A\",\"timePoint\":\"08:00\",\"week\":\"周一\"}]}}";
        var days = json.readTree(post(path,"reader",weeklyBody).body()).path("data");
        assertEquals(2,days.size());
        for (var row : days) {
            if (row.at("/signalPlanSchedule/scheduleWeeks").asText().equals("1")) {
                assertEquals("A",row.at("/details/0/planCode").asText());
                assertEquals("08:00",row.at("/details/1/endTime").asText());
            } else {
                assertEquals("7",row.at("/signalPlanSchedule/scheduleWeeks").asText());
                assertEquals("23:59:59",row.at("/details/0/endTime").asText());
            }
        }
        assertEquals(json.readTree("{\"crossId\":\"S\"}"),json.readTree(calls.getLast().body()));
        reply = "{\"code\":500}";
        assertEquals(502,post(path,"reader",weeklyBody).statusCode());
        assertEquals(502,post(path,"reader",daily).statusCode());
        assertEquals(4,calls.size());
        for (var call : calls) {
            assertEquals("POST",call.method());
            assertNull(call.bearer());
            assertNull(call.cookie());
        }
    }
}
