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
class ResPostBatchTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private record Call(String method, URI uri, String token, String directoryToken, String bearer, String cookie, String body) {}
    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private final List<Call> logins = new CopyOnWriteArrayList<>();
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
                String result;
                if (call.uri().getPath().equals("/device-viid/viid/login")) {
                    logins.add(call);
                    result = "{\"statusCode\":\"200\",\"data\":\"sample-grant\"}";
                } else {
                    calls.add(call);
                    result = reply;
                }
                byte[] bytes = result.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        String origin = "http://127.0.0.1:" + server.getAddress().getPort();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--resplatform.enabled=true","--resplatform.token=reader",
                     "--resplatform.base="+origin,"--resplatform.user-id=fixture+user","--resplatform.app-secret=fixture-password",
                     "--restraffic.enabled=true","--restraffic.token=traffic","--restraffic.base="+origin);
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/resourcePlatform/";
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

    @BeforeEach
    void clearCalls() {
        calls.clear();
        logins.clear();
    }

    @Test
    void readsShareListWithoutCredentials() throws Exception {
        String path = "getSysPlatformShareList";
        reply = "{\"StatusCode\":200,\"Data\":[{\"PlatName\":\"sample\",\"private\":1}],\"PageNum\":1,\"PageSize\":10,\"Total\":34}";
        assertEquals(401,post(path,"reader","{}").statusCode());
        assertEquals(400,post(path,"traffic","{\"size\":[]}").statusCode());
        assertTrue(calls.isEmpty());
        var response = post(path,"traffic","{\"current\":0,\"keyword\":\"a\",\"unknown\":1}");
        assertEquals(200,response.statusCode());
        var data = json.readTree(response.body()).path("data");
        assertEquals("sample",data.at("/records/0/platName").asText());
        assertFalse(data.at("/records/0").has("private"));
        assertEquals(34,data.path("total").asInt());
        var call = calls.getFirst();
        assertEquals("/traffic-data-serv/sysPlatformShare/getSysPlatformShareList",call.uri().getPath());
        assertEquals("POST",call.method());
        assertEquals(json.readTree("{\"keyword\":\"a\",\"pageNum\":1,\"pageSize\":10}"),json.readTree(call.body()));
        assertNull(call.bearer());
        assertNull(call.cookie());
        assertNull(call.token());
        assertNull(call.directoryToken());
        reply = "{\"statusCode\":403,\"OpDesc\":\"denied\"}";
        var error = post(path,"traffic","{\"current\":2,\"size\":25}");
        assertEquals("400",json.readTree(error.body()).path("code").asText());
        assertEquals(json.readTree("{\"pageNum\":2,\"pageSize\":25}"),json.readTree(calls.getLast().body()));
        assertEquals(2,calls.size());
        assertTrue(logins.isEmpty());
    }

    @Test
    void readsSignalPhasesUsingDedicatedHeader() throws Exception {
        String path = "semforoInfoPage";
        reply = "{\"statusCode\":200,\"data\":[{\"DeviceId\":\"a\",\"GroupDetail\":[{\"GroupName\":\"right\",\"private\":true}]}]}";
        assertEquals(401,post(path,"traffic","{}").statusCode());
        assertEquals(400,post(path,"reader","{\"deviceIds\":\"a\"}").statusCode());
        assertTrue(logins.isEmpty());
        assertTrue(calls.isEmpty());
        var response = post(path,"reader","""
                {"deviceIds":["a","b"],"xzqhs":["1","2"],"deviceName":"main +","minlng":1,"pageNum":2,"token":"ignored"}
                """);
        assertEquals(200,response.statusCode());
        assertEquals("right",json.readTree(response.body()).at("/data/0/groupDetail/0/groupName").asText());
        assertFalse(response.body().contains("private"));
        var call = calls.getFirst();
        assertEquals("/traffic-data-serv/tSignalDevicePhaseStatus/semaforoInfoPage",call.uri().getPath());
        assertEquals("GET",call.method());
        assertEquals(Set.of("deviceIds=a%2Cb","xzqhs=1%2C2","deviceName=main%20%2B","minlng=1.0","pageNum=2"),
                Set.of(call.uri().getRawQuery().split("&")));
        assertEquals("sample-grant",call.token());
        assertNull(call.directoryToken());
        assertNull(call.bearer());
        assertNull(call.cookie());
        assertEquals(1,logins.size());
        assertNull(logins.getFirst().token());
        assertNull(logins.getFirst().directoryToken());
        reply = "{\"statusCode\":200,\"data\":[{\"DeviceId\":\"sample-grant\"}]}";
        var rejected = post(path,"reader","{}");
        assertEquals(502,rejected.statusCode());
        assertFalse(rejected.body().contains("sample-grant"));
        assertEquals(2,calls.size());
        assertNull(calls.getLast().uri().getRawQuery());
        assertEquals(1,logins.size());
    }
}
