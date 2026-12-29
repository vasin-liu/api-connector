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
class MapMoreBatchTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private volatile String method;
    private volatile String captured;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestURI());
                method = exchange.getRequestMethod();
                captured = new String(exchange.getRequestBody().readAllBytes(), UTF_8);
                if (exchange.getRequestHeaders().containsKey("Authorization")) {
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
                .run("--server.port=0","--pilot.enabled=false","--gaode.enabled=true",
                     "--gaode.base=http://127.0.0.1:" + server.getAddress().getPort(),
                     "--gaode.token=reader","--gaode.client-key=server+key","--gaode.app-secret=local-secret","--gaode.timeout-ms=10000");
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/gaode/traffic";
    }

    @AfterAll
    void stop() {
        if (context != null) context.close();
        if (server != null) server.stop(0);
        client.close();
    }

    private HttpResponse<String> post(String path, String body, String token) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base).resolve(path.startsWith("/") ? path : "/gaode/traffic/" + path))
                .header("Authorization", "Bearer " + token).header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(15)).POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @TestFactory
    List<DynamicTest> reads() {
        return List.of("congestion/realtime","congestion/history","congestion/replay","cityFlowList")
                .stream().map(path -> DynamicTest.dynamicTest(path, () -> {
                    calls.clear();
                    boolean replay = path.endsWith("replay");
                    boolean city = path.equals("cityFlowList");
                    boolean history = path.endsWith("history");
                    String input = replay ? "{\"data\":{\"adcode\":\"12\",\"congestId\":\"a+b\",\"clientKey\":\"fake\"}}" :
                            city ? "{\"adcode\":\"12\",\"roadids\":[14],\"render\":true,\"digest\":\"fake\"}" :
                            "{\"adCodes\":[\"12\"],\"queryList\":[{\"congestRate\":0.1,\"clientKey\":\"fake\"}],"
                                    + "\"startTime\":1700000000000,\"pageNum\":2,\"timestamp\":\"fake\"}";
                    assertEquals(401,post(path,input,"wrong").statusCode());
                    String bad = replay ? "{\"data\":{\"adcode\":{}}}" : city ? "{\"roadids\":[{}]}" : "{\"pageNum\":{}}";
                    assertEquals(400,post(path,bad,"reader").statusCode());
                    assertTrue(calls.isEmpty());
                    String rows = city ? "[{\"roadId\":\"a\",\"unknown\":1}]" :
                            "[{\"roadName\":\"a\",\"unknown\":1,\"listLinkInfoState\":[{\"listSectionStatus\":[{\"speed\":12}]}]}]";
                    reply = "{\"code\":0,\"msg\":\"ok\",\"data\":" +
                            (replay ? rows : "{\"currentPage\":1,\"list\":"+rows+"}")+"}";
                    var response = post(path,input,"reader");
                    assertEquals(200,response.statusCode(),response.body());
                    assertEquals(1,calls.size());
                    assertEquals(replay ? "GET" : "POST",method);
                    URI uri = calls.getFirst();
                    assertEquals(city ? "/support/city/flow/list" : "/"+path,uri.getPath());
                    var query = new TreeMap<String,String>();
                    for (String pair : uri.getRawQuery().split("&")) {
                        String[] kv = pair.split("=",2);
                        assertNull(query.put(kv[0],URLDecoder.decode(kv[1],UTF_8)));
                    }
                    String digest = query.remove("digest");
                    var expected = new TreeMap<>(Map.of("clientKey","server+key","timestamp",query.get("timestamp")));
                    if (replay) {
                        expected.put("adcode","12");
                        expected.put("congestId","a+b");
                        assertEquals("",captured);
                    } else {
                        var payload = json.readTree(captured);
                        assertFalse(captured.contains("fake") || captured.contains("server+key") || captured.contains("local-secret"));
                        if (city) {
                            assertTrue(payload.path("render").booleanValue());
                            assertEquals(14,payload.at("/roadids/0").intValue());
                        } else {
                            assertEquals(history,payload.has("startTime"));
                            assertEquals(2,payload.path("pageNum").intValue());
                            assertEquals(0.1,payload.at("/queryList/0/congestRate").doubleValue());
                        }
                    }
                    assertEquals(expected,query);
                    var mac = javax.crypto.Mac.getInstance("HmacSHA256");
                    mac.init(new javax.crypto.spec.SecretKeySpec("local-secret".getBytes(UTF_8),"HmacSHA256"));
                    assertEquals(HexFormat.of().formatHex(mac.doFinal(String.join("",expected.values()).getBytes(UTF_8))),digest);
                    var row = json.readTree(response.body()).at(replay ? "/data/0" : "/data/list/0");
                    assertEquals("a",row.path(city ? "roadId" : "roadName").asText());
                    assertFalse(row.has("unknown"));
                    if (!city) assertEquals(12,row.at("/listLinkInfoState/0/listSectionStatus/0/speed").intValue());
                    reply = "{\"code\":1,\"errmsg\":\"denied\"}";
                    var error = json.readTree(post(path,input,"reader").body());
                    assertEquals("400",error.path("code").asText());
                    assertEquals("denied",error.path("message").asText());
                    assertEquals(2,calls.size());
                })).toList();
    }
}
