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
class FleetReadTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private volatile com.sun.net.httpserver.Headers captured;
    private volatile String method, payload;
    private HttpServer stub;
    private ServletWebServerApplicationContext app;
    private String url;

    private volatile int grants;
    private volatile String loginBody,loginToken;
    private volatile boolean reject;
    @BeforeAll void start() throws Exception {
        stub = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        stub.createContext("/", exchange -> {
            try (exchange) {
                if (exchange.getRequestURI().getPath().equals("/lsm/tokens/")) {
                    grants++;
                    loginBody = new String(exchange.getRequestBody().readAllBytes(),UTF_8);
                    loginToken = exchange.getRequestHeaders().getFirst("token");
                    byte[] bytes = (reject ? "{}" : "{\"token\":\"fleet-session\"}").getBytes(UTF_8);
                    exchange.sendResponseHeaders(200,bytes.length);
                    exchange.getResponseBody().write(bytes);
                    return;
                }
                calls.add(exchange.getRequestURI());
                captured = exchange.getRequestHeaders();
                method = exchange.getRequestMethod();
                payload = new String(exchange.getRequestBody().readAllBytes(),UTF_8);
                byte[] bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        stub.start();
        app = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
            .run("--server.port=0","--pilot.enabled=false","--pony.enabled=true","--pony.token=reader",
                 "--pony.username=test-user","--pony.password=test-pass","--pony.base=http://127.0.0.1:"+stub.getAddress().getPort());
        url = "http://127.0.0.1:"+app.getWebServer().getPort()+"/pony/";
    }

    @AfterAll void stop() {
        if (app != null) app.close();
        if (stub != null) stub.stop(0);
        client.close();
    }

    private HttpResponse<String> post(String name, String token, String body) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(url+name))
            .timeout(Duration.ofSeconds(15)).header("Content-Type","application/json")
            .header("Authorization","Bearer "+token).POST(HttpRequest.BodyPublishers.ofString(body)).build(),
            HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> call(String route,String token) throws Exception {
        if (route.equals("construction") || route.equals("trafficLight"))
            return post(route,token,"{\"ignored\":1,\"token\":\"fake\"}");
        if (route.equals("violationParkingEventInfoList")) route += "?startTime=a%20b&endTime=c%2Bd";
        return client.send(HttpRequest.newBuilder(URI.create(url+route)).header("Authorization","Bearer "+token)
                .timeout(Duration.ofSeconds(15)).GET().build(),HttpResponse.BodyHandlers.ofString());
    }

    @TestFactory List<DynamicTest> reads() {
        String cases = """
            vehicleBasicInfoList vehicle_basic_info vehicleId
            vehicleStatusInfoList vehicle_status_info vehicleId
            safetyOfficerInfoList safety_officer_info officerId
            enterpriseInfo enterprise_info name
            vehicleOverview vehicle_overview totalVehicles
            violationParkingEventInfoList violation_parking_event_info eventId
            station station stationId
            construction /lsm/construction_area/ total_number
            trafficLight /lsm/traffic_light/ total_number
            """;
        return cases.lines().map(line -> DynamicTest.dynamicTest(line,() -> {
            var c = line.split(" ");
            boolean direct = c[1].startsWith("/");
            boolean array = !direct && !Set.of("enterpriseInfo","vehicleOverview").contains(c[0]);
            calls.clear();
            int before = grants;
            assertEquals(401,call(c[0],"bad").statusCode());
            assertEquals(before,grants);
            assertTrue(calls.isEmpty());
            if (grants == 0) {
                reject = true;
                assertEquals(502,call(c[0],"reader").statusCode());
                assertTrue(calls.isEmpty());
                reject = false;
                Thread.sleep(Duration.ofMillis(5100));
            }
            String row = "{\""+c[2]+"\":7,\"unknown\":1}";
            reply = direct ? row : "{\"success\":true,\"obj\":"+(array?"["+row+"]":row)+"}";
            var response = call(c[0],"reader");
            assertEquals(200,response.statusCode(),response.body());
            assertEquals(1,calls.size());
            assertEquals("GET",method);
            assertEquals(direct?c[1]:"/lsm/external/nansha_public_security/"+c[1],calls.getFirst().getPath());
            assertNull(loginToken);
            assertEquals("test-pass",json.readTree(loginBody).path("password").asText());
            assertEquals("fleet-session",captured.getFirst("token"));
            assertNull(captured.getFirst("Authorization"));
            assertFalse(response.body().contains("unknown"));
            assertEquals(7,json.readTree(response.body()).at("/data/"+(array?"0/":"")+c[2]).asInt());
            String query = calls.getFirst().getRawQuery();
            if (c[0].equals("construction")) {
                var fields = Set.of(query.split("&"));
                assertTrue(fields.containsAll(List.of("region_name=nansha","limit=20","from_id=1","min_area=","min_hours=")));
                assertEquals(6,fields.size());
            } else if (c[0].startsWith("violation")) assertEquals(Set.of("fromtime=a%20b","totime=c%2Bd"),Set.of(query.split("&")));
            else assertNull(query);
            before = grants;
            reply = direct ? "[]" : "{\"success\":false,\"obj\":[]}";
            var failure = call(c[0],"reader");
            if (direct) assertEquals(502,failure.statusCode());
            else assertEquals("400",json.readTree(failure.body()).path("code").asText());
            assertEquals(before,grants);
            assertEquals(2,calls.size());
            reply = "{\"msg\":\"fleet-session\"}";
            assertEquals(502,call(c[0],"reader").statusCode());
            assertEquals(3,calls.size());
        })).toList();
    }
}
