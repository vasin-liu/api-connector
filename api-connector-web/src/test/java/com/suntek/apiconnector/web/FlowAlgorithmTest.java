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
class FlowAlgorithmTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private record Call(String method, URI uri, String token, String directoryToken, String bearer, String cookie, String body) {}
    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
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
                byte[] bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        String origin = "http://127.0.0.1:" + server.getAddress().getPort();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--pcitime.enabled=true","--pcitime.token=pcitime-reader","--pcitime.base="+origin,
                "--pcishort.enabled=true","--pcishort.token=pcishort-reader","--pcishort.base="+origin,
                "--pcipeak.enabled=true","--pcipeak.token=pcipeak-reader","--pcipeak.base="+origin,"--pcipeak.vendor-token=fixture-vendor");
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/pciAlgorithm/";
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

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "getTrafficSignalTimingDivision,pcitime,traffic_signal_timing_division",
        "flow/indicatorPrediction,pcishort,short_term_prediction",
        "flow/peakPrediction,pcipeak,peak_traffic_flow"
    })
    void read(String path,String scope,String target) throws Exception {
        calls.clear();
        String token = scope+"-reader";
        String body = switch(scope) {
            case "pcitime" -> "{\"crossId\":\"x\",\"startDate\":\"2026-01-01\",\"endDate\":\"2026-01-03\"}";
            case "pcishort" -> "{\"crossId\":\"x\",\"quotaCode\":\"FLOW\",\"statBeginTime\":\"2026-01-03 10:00:00\"}";
            default -> "{\"crossId\":\"x\",\"quotaCode\":\"FLOW\",\"statBeginTime\":\"2026-01-03 10:00:00\",\"statEndTime\":\"2026-01-03 12:00:00\"}";
        };
        assertEquals(401,post(path,"wrong",body).statusCode());
        assertEquals(400,post(path,token,body.replace("2026-01","2026-15")).statusCode());
        if (scope.equals("pcipeak")) assertEquals(400,post(path,token,body.replace("03 12","04 12")).statusCode());
        assertTrue(calls.isEmpty());
        String data = switch(scope) {
            case "pcitime" -> "{\"time_division_result_data\":[{\"split_time\":\"08:00:00\",\"split_index\":1}],\"flow_time_class_data\":[{\"class\":3}]}";
            case "pcishort" -> "{\"level1_lane\":1,\"level2_N_3\":2,\"level3\":3}";
            default -> "[1,2]";
        };
        reply = "{\"code\":\"200\",\"data\":"+data+"}";
        var response = post(path,token,body);
        assertEquals(200,response.statusCode(),response.body());
        var result = json.readTree(response.body()).path("data");
        assertEquals(1,calls.size());
        var call = calls.getFirst();
        assertEquals("POST",call.method);
        assertEquals("/opt/svr/"+target,call.uri.toString());
        assertEquals(scope.equals("pcipeak")?"Bearer fixture-vendor":null,call.bearer);
        var payload = json.readTree(call.body);
        if (scope.equals("pcitime")) {
            assertEquals(3,payload.at("/data/num_of_days").asInt());
            assertEquals(5,payload.at("/data/time_step").asInt());
            assertEquals(60,payload.at("/data/split_time_threshold").asInt());
            assertEquals("08:00:00",result.at("/timeDivisionResultRangeData/0/endTime").asText());
            assertEquals("00:00:00",result.at("/timeDivisionResultRangeData/1/endTime").asText());
            assertEquals(3,result.at("/flowTimeClassData/0/zlass").asInt());
        } else {
            assertEquals("flow",payload.path("predictor").asText());
            assertEquals("x",payload.path("cross_id").asText());
            if (scope.equals("pcishort")) {
                assertEquals("lane",result.at("/1/0/laneId").asText());
                assertEquals("N3",result.at("/2/0/trafficFlow").asText());
                assertEquals(3,result.at("/2/0/tuenType").asInt());
                assertEquals(3,result.at("/3/0/value").asInt());
            } else {
                assertEquals(0,payload.path("is_workday").intValue());
                assertEquals(1,payload.path("is_commercial").asInt());
                assertEquals(json.readTree(data),result);
            }
        }
        reply = "{\"code\":\"503\",\"data\":\"hidden\"}";
        response = post(path,token,body);
        assertEquals(scope.equals("pcitime")?"400":"503",json.readTree(response.body()).path("code").asText());
        assertFalse(response.body().contains("hidden"));
        assertEquals(2,calls.size());
    }
}
