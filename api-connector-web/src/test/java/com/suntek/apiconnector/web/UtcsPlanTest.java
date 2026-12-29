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
class UtcsPlanTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private record Call(String method, URI uri, String token, String directoryToken, String bearer, String cookie, String body) {}
    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private volatile String reply, stages;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                var headers = exchange.getRequestHeaders();
                var call = new Call(exchange.getRequestMethod(),exchange.getRequestURI(),headers.getFirst("token"),headers.getFirst("x_auth_token"),
                        headers.getFirst("Authorization"),headers.getFirst("Cookie"),
                        new String(exchange.getRequestBody().readAllBytes(),UTF_8));
                calls.add(call);
                byte[] bytes = (call.uri().getPath().endsWith("/getplaninfo") ? reply : stages).getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        String origin = "http://127.0.0.1:" + server.getAddress().getPort();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--utcsplan.enabled=true","--utcsplan.token=reader",
                        "--utcsplan.base="+origin);
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/schedulePlan/";
    }

    @AfterAll
    void stop() {
        if (context != null) context.close();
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

    @Test void combine() throws Exception {
        String path = "getPlanData";
        String body = "{\"code3rd\":\"xinKong\",\"crossId\":\"S\"}";
        assertEquals(401,post(path,"wrong",body).statusCode());
        assertEquals(400,post(path,"reader","{}").statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"code\":200,\"obj\":[{\"planCode\":\"P\",\"stageList\":[{\"seqNo\":1,\"stageNo\":3,\"redTime\":2,\"extra\":\"hidden\"}]}]}";
        stages = "{\"code\":200,\"obj\":[{\"siteCode\":\"S\",\"phaseNo\":\"A\",\"laneInfoList\":[{\"laneNum\":2},{\"laneNum\":3}]}]}";
        var response = post(path,"reader",body);
        assertEquals(200,response.statusCode());
        var data = json.readTree(response.body()).path("data");
        assertEquals(json.readTree("{\"stageCode\":\"3\",\"seqIndex\":1,\"redFullTime\":2}"),data.at("/signalPlanDTOS/0/stageList/0"));
        assertEquals(2,data.path("signalPhaseDTOS").size());
        assertEquals("3",data.at("/signalPhaseDTOS/1/laneIdList").textValue());
        assertEquals("A",data.at("/signalPhaseDTOS/0/phaseCode").textValue());
        assertEquals(List.of("/utcs/basplan/getplaninfo","/utcs/unifysignal/getplanstagelist"),
                calls.stream().map(c -> c.uri().toString()).toList());
        for (var call : calls) {
            assertEquals("POST",call.method());
            assertEquals(json.readTree("{\"siteCode\":\"S\"}"),json.readTree(call.body()));
            assertNull(call.bearer());
            assertNull(call.cookie());
        }
        stages = "{\"code\":200,\"obj\":[{}]}";
        assertEquals(502,post(path,"reader",body).statusCode());
        reply = "{\"code\":500,\"obj\":[]}";
        assertEquals(502,post(path,"reader",body).statusCode());
        assertEquals(5,calls.size());
    }
}
