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
class UnifyBatchTest {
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
                .run("--server.port=0","--pilot.enabled=false","--unify.enabled=true","--unify.token=reader",
                        "--unify.base=http://127.0.0.1:" + server.getAddress().getPort());
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/unify/signal/";
    }

    @AfterAll
    void stop() {
        if (context != null) context.close();
        if (server != null) server.stop(0);
        client.close();
    }

    private HttpResponse<String> send(String path,String token,String input) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(base+path))
                .header("Authorization","Bearer "+token).timeout(Duration.ofSeconds(10));
        if (input != null) {
            if (input.isEmpty()) request.POST(HttpRequest.BodyPublishers.noBody());
            else request.header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(input));
        }
        return client.send(request.build(),HttpResponse.BodyHandlers.ofString());
    }

    @TestFactory
    List<DynamicTest> queries() {
        var route = json.createObjectNode();
        route.put("geomJson","{\"type\":\"Feature\",\"geometry\":{\"type\":\"LineString\",\"coordinates\":[[12,3],[4,5]]}}");
        route.putArray("crossList").add("X");
        record Case(String path,String uri,String input,String expected,String output) {}
        return List.of(
            new Case("siteList","bassiteinfoview/getsiteinfo","","{}","[{\"name\":\"x\"}]"),
            new Case("planInfoList","basplan/getplaninfo","{\"siteCode\":\"x\",\"ignore\":1}","{\"siteCode\":\"x\"}","[{\"planNo\":\"1\"}]"),
            new Case("baseSiteInfo","bassiteinfoview/list","{\"pageNo\":\"2\"}","{\"pageNo\":\"2\"}","{\"list\":[{\"code\":\"x\"}]}"),
            new Case("getSitePhaseLampDetail","siterunstatus/getTrafficLightRealTimeStatus","{\"crossId\":\"a\"}","{\"crossId\":\"a\"}","{\"phaseNo\":\"x\"}"),
            new Case("getPhaseBySiteCode/X","basphase/queryPhaseListAndLane",null,"{\"siteCode\":\"X\"}","[{\"phaseDescriptionAllList\":[\"x\"]}]"),
            new Case("getSitePhaseListByGeomJson","siterunstatus/getCrossRouteDirectionAndPhaseByPath",route.toString(),
                    "{\"coordList\":[{\"longitude\":12.0,\"latitude\":3.0},{\"longitude\":4.0,\"latitude\":5.0}],\"cross_list\":[\"X\"]}","[{\"crossId\":\"X\"}]")
        ).stream().map(c -> DynamicTest.dynamicTest(c.path(), () -> {
            calls.clear();
            assertEquals(401,send(c.path(),"wrong",c.input()).statusCode());
            assertTrue(calls.isEmpty());
            reply = "{\"code\":\"200\",\"msg\":\"ok\",\"data\":"+c.output()+"}";
            var result = send(c.path(),"reader",c.input());
            assertEquals(200,result.statusCode());
            assertEquals(json.readTree(c.output()),json.readTree(result.body()).path("data"));
            assertEquals(1,calls.size());
            assertEquals("/utcs/"+c.uri(),calls.get(0).getPath());
            assertEquals("POST",method);
            assertEquals(json.readTree(c.expected()),json.readTree(captured));
            reply = "{\"code\":500,\"msg\":\"bad\"}";
            assertEquals("400",json.readTree(send(c.path(),"reader",c.input()).body()).path("code").asText());
            assertEquals(2,calls.size());
        })).toList();
    }

    @Test
    void emptyRoute() throws Exception {
        calls.clear();
        var response = send("getSitePhaseListByGeomJson","reader","{}");
        assertEquals("200",json.readTree(response.body()).path("code").asText());
        assertTrue(calls.isEmpty());
    }
}
