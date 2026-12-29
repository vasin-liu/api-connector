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
class HuaweiIvsTest {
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
        server.createContext("/",exchange -> {
            try (exchange) {
                var h = exchange.getRequestHeaders();
                String body = new String(exchange.getRequestBody().readAllBytes(),UTF_8);
                calls.add(new Call(exchange.getRequestMethod(),exchange.getRequestURI(),null,null,
                        h.getFirst("Authorization"),h.getFirst("Cookie"),body));
                String answer = reply;
                if (exchange.getRequestURI().getPath().equals("/loginInfo/login/v1.0")) {
                    exchange.getResponseHeaders().add("Set-Cookie","JSESSIONID=demo-"+json.readTree(body).path("userName").asText()+"; HttpOnly");
                    answer = "{\"resultCode\":\"0\"}";
                }
                byte[] bytes = answer.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        String origin = "http://127.0.0.1:"+server.getAddress().getPort();
        var args = new ArrayList<>(List.of("--server.port=0","--pilot.enabled=false","--huawei-ivs.enabled=true",
                "--huawei-sources.codes=a,b"));
        for (String code : List.of("a","b")) {
            String p = "--huawei-ivs."+code+".";
            args.addAll(List.of(p+"base="+origin,p+"user="+code,p+"password=secret-"+code,
                    p+"token=reader-"+code,p+"timeout-ms=5000"));
        }
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run(args.toArray(String[]::new));
        base = "http://127.0.0.1:"+context.getWebServer().getPort()+"/huawei/";
    }

    @AfterAll void stop() {
        if (context!=null) context.close();
        server.stop(0);
        client.close();
    }

    private HttpResponse<String> send(String path,String code,String reader) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(base+path+"?code3rd="+code))
                .header("Authorization","Bearer reader-"+reader).header("Cookie","JSESSIONID=ignored");
        if (!path.equals("usersLogout")) request.header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"deviceType\":\"1\",\"cameraCode\":\"unit\",\"bad\":1}"));
        return client.send(request.build(),HttpResponse.BodyHandlers.ofString());
    }

    @Test void separateSessionsAndLogout() throws Exception {
        String list = "deviceDeviceList", video = "videoRtspurl", logout = "usersLogout";
        for (var path : List.of(list,video,logout)) {
            assertEquals(401,send(path,"a","b").statusCode());
            assertEquals(400,send(path,"bad","b").statusCode());
        }
        assertTrue(calls.isEmpty());
        reply = "{\"resultCode\":\"0\",\"cameraBriefInfos\":{\"total\":2}}";
        assertEquals(2,json.readTree(send(list,"a","a").body()).at("/data/cameraBriefInfos/total").asInt());
        assertEquals("POST",calls.getFirst().method());
        assertNull(calls.getFirst().cookie());
        assertEquals("GET",calls.getLast().method());
        assertEquals("/device/deviceList/v1.0?deviceType=1",calls.getLast().uri().toString());
        assertEquals("JSESSIONID=demo-a",calls.getLast().cookie());
        reply = "{\"resultCode\":\"0\",\"rtspURL\":\"rtsp://fixture.invalid/v\"}";
        assertEquals("rtsp://fixture.invalid/v",json.readTree(send(video,"b","b").body()).at("/data/rtspURL").asText());
        assertEquals("JSESSIONID=demo-b",calls.getLast().cookie());
        assertEquals("/video/rtspurl/v1.0",calls.getLast().uri().toString());
        assertEquals("{\"cameraCode\":\"unit\"}",calls.getLast().body());
        reply = "{\"resultCode\":\"0\"}";
        assertEquals("200",json.readTree(send(logout,"a","a").body()).path("code").asText());
        assertEquals("/users/logout",calls.getLast().uri().toString());
        assertEquals("JSESSIONID=demo-a",calls.getLast().cookie());
        assertEquals(5,calls.size());
        reply = "{\"resultCode\":\"7\"}";
        assertEquals("500",json.readTree(send(list,"a","a").body()).path("code").asText());
        assertEquals(7,calls.size());
        assertEquals("400",json.readTree(send(logout,"a","a").body()).path("code").asText());
        reply = "{\"resultCode\":\"0\",\"rtspURL\":\"rtsp://demo-b@fixture.invalid/v\"}";
        assertEquals(502,send(video,"b","b").statusCode());
        assertEquals(9,calls.size());
        assertTrue(calls.stream().allMatch(c -> c.bearer()==null));
    }
}
