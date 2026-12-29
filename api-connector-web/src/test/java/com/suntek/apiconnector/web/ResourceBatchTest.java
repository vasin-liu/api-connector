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
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ResourceBatchTest {
    private volatile boolean reject;
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    private volatile String captured;
    private HttpServer login;
    private volatile com.sun.net.httpserver.Headers headers;
    private volatile String loginBody;
    private volatile int sessions;

    @BeforeAll
    void start() throws Exception {
        login = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        login.createContext("/xsp-auth/oauth2/token",exchange -> {
            try (exchange) {
                loginBody = new String(exchange.getRequestBody().readAllBytes(),UTF_8);
                if (exchange.getRequestHeaders().containsKey("Authorization")) {
                    exchange.sendResponseHeaders(400,-1);
                    return;
                }
                sessions++;
                if (reject) {
                    exchange.sendResponseHeaders(401,-1);
                    return;
                }
                byte[] bytes = "{\"access_token\":\"sample-token\",\"token_type\":\"Bearer\",\"expires_in\":7200}".getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        login.start();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestURI());
                captured = new String(exchange.getRequestBody().readAllBytes(),UTF_8);
                headers = exchange.getRequestHeaders();
                byte[] bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--meiya.enabled=true","--meiya.token=reader",
                     "--meiya.client-id=test-client","--meiya.client-secret=example-secret","--meiya.task-id=test-task",
                     "--meiya.token-base=http://127.0.0.1:"+login.getAddress().getPort(),
                     "--meiya.base=http://127.0.0.1:"+server.getAddress().getPort());
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/meiya/api/res/";
    }

    @AfterAll
    void stop() {
        if (context != null) context.close();
        if (server != null) server.stop(0);
        if (login != null) login.stop(0);
        client.close();
    }

    private HttpResponse<String> post(String path,String token) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base+path))
                .header("Authorization","Bearer "+token).header("Content-Type","application/json")
                .timeout(Duration.ofSeconds(15)).POST(HttpRequest.BodyPublishers.ofString(
                        "{\"data\":{\"page\":{\"limit\":10},\"params\":{\"unknown\":true},\"idList\":[\"a\"],\"client_secret\":\"fake\"}}")).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test @Order(1)
    void failedGrantStopsBeforeResource() throws Exception {
        reject = true;
        try {
            var result = post("police","reader");
            assertEquals(502,result.statusCode());
            assertFalse(result.body().contains("example-secret"));
            assertTrue(calls.isEmpty());
            assertEquals(1,sessions);
        } finally {
            reject = false;
        }
        // The protocol suppresses new grants for five seconds after a failed login.
        assertEquals(502,post("police","reader").statusCode());
        assertEquals(1,sessions);
        assertTrue(calls.isEmpty());
        Thread.sleep(Duration.ofMillis(5100));
    }

    @Test @Order(3)
    void rejectEchoedToken() throws Exception {
        reply = "{\"code\":1,\"data\":[{\"pinyin\":\"sample-token\"}]}";
        var result = post("police","reader");
        assertEquals(502,result.statusCode());
        assertFalse(result.body().contains("sample-token"));
    }

    @TestFactory @Order(2)
    List<DynamicTest> resources() {
        String cases = """
            police 440100080000-50001158 pinyin
            department 440100080000-50001153 type
            barrier 440100080000-50001155 id
            class 440100080000-50001152 id
            clasPolice 440100080000-50001162 JHSJ
            policeEquipmentQuery 440100080000-50001163 id
            trafficPoliceAlert 440100230000-10000032 sfyxx_2
            dispatch110Flow 440100080000-50001292 bh
            qingzhi110Alert 440100000000-80000513 ssjq_cn
            busTaxiGps 440100000000-10012261 iseffective
            electricBikeRegister 440100000000-50003377_1 apply_user_id_type
            personArchive 440100080000-50001147 depa_zxdkysfd
            ckBatchGpsQuery gps location
            """;
        return cases.lines().map(line -> DynamicTest.dynamicTest(line, () -> {
            var c = line.split(" ");
            boolean gps = c[1].equals("gps");
            calls.clear();
            int before = sessions;
            assertEquals(401,post(c[0],"wrong").statusCode());
            assertTrue(calls.isEmpty());
            assertEquals(before,sessions);
            reply = gps ? "[{\"location\":\"1,2\"}]" :
                    "{\"code\":1,\"states\":{\"total\":99},\"data\":[{\""+c[2]+"\":\"v\",\"unknown\":1}]}";
            var response = post(c[0],"reader");
            assertEquals(200,response.statusCode());
            assertEquals(1,calls.size());
            assertEquals(gps ? "/search/CkSearchService/batchGPS" : "/api/res/R-"+c[1],calls.get(0).toString());
            assertEquals("example-secret",json.readTree(loginBody).path("client_secret").asText());
            assertEquals("client_credentials",json.readTree(loginBody).path("grant_type").asText());
            assertEquals("Bearer sample-token",headers.getFirst("Authorization"));
            String trust = headers.getFirst("zero-trust");
            assertEquals(trust,headers.getFirst("zero-turst"));
            assertEquals(trust,headers.getFirst("zerotrust"));
            var auth = json.readTree(Base64.getDecoder().decode(trust));
            assertEquals("sample-token",auth.path("tokenId").asText());
            assertEquals("test-task",auth.path("taskId").asText());
            assertFalse(captured.contains("unknown") || captured.contains("secret"));
            assertEquals("POST",json.readTree(captured).path("methods").asText());
            var data = json.readTree(response.body()).path("data");
            if (gps) {
                assertEquals("1",data.at("/0/latitude").asText());
                assertEquals("2",data.at("/0/longitude").asText());
                assertFalse(json.readTree(captured).at("/config/schema").asBoolean());
            } else {
                assertEquals(99,data.path("total").intValue());
                assertEquals("v",data.at("/records/0").path(c[2]).asText());
                assertEquals(1,data.at("/records/0").size());
            }
            before = sessions;
            reply = gps ? "{\"error\":\"bad\"}" : "{\"code\":0,\"msg\":\"denied\"}";
            var failure = post(c[0],"reader");
            if (gps) assertEquals(502,failure.statusCode());
            else assertEquals("400",json.readTree(failure.body()).path("code").asText());
            assertEquals(before,sessions);
            assertEquals(2,calls.size());
        })).toList();
    }
}
