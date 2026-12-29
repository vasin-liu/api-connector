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
class VideoApplicationTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private record Call(String method, URI uri, String token, String body, String contentType, String caller) {}
    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private final List<Call> grants = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private volatile int status = 200;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    @BeforeAll void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                var headers = exchange.getRequestHeaders();
                var call = new Call(exchange.getRequestMethod(),exchange.getRequestURI(),headers.getFirst("x_auth_token"),
                        new String(exchange.getRequestBody().readAllBytes(),UTF_8),headers.getFirst("Content-Type"),
                        headers.getFirst("Authorization"));
                boolean login = call.uri.getPath().equals("/video-application-service/account/plat/login");
                (login ? grants : calls).add(call);
                String answer = login ? "{\"opCode\":0,\"data\":{\"token\":\"mock-session\"}}" : reply;
                byte[] bytes = answer.getBytes(UTF_8);
                exchange.sendResponseHeaders(login ? 200 : status,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        var args = new ArrayList<>(List.of("--server.port=0","--pilot.enabled=false"));
        for (String group : List.of("read","play","preset","ptz","plan")) {
            String prefix = "--video"+group+".";
            args.addAll(List.of(prefix+"enabled=true",prefix+"token="+group+"-reader",prefix+"app-id=sample-platform",
                    prefix+"app-secret=test-secret",prefix+"base=http://127.0.0.1:"+server.getAddress().getPort()));
        }
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class).run(args.toArray(String[]::new));
        base = "http://127.0.0.1:"+context.getWebServer().getPort()+"/video-application-service/";
    }

    @AfterAll void stop() {
        if (context!=null) context.close();
        if (server!=null) server.stop(0);
        client.close();
    }

    private HttpResponse<String> send(String path,String group,String body) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create(base+path)).header("Authorization","Bearer "+group+"-reader")
                .timeout(Duration.ofSeconds(15)).header("x_auth_token","spoof");
        if (body!=null) builder.header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(body));
        return client.send(builder.build(),HttpResponse.BodyHandlers.ofString());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "plan/getCat,read","plan/loadPlan,plan","v1/get-record-list,read","v1/play,play","v1/playback,play",
        "v1/get-progress,play","v1/pause,play","v1/resume,play","v1/seek,play","v1/set-speed,play",
        "v1/preset-ctrl,preset","v1/ptz-ctrl,ptz"
    })
    void contract(String path,String group) throws Exception {
        calls.clear();
        String body = switch (path) {
            case "plan/getCat","plan/loadPlan" -> null;
            case "v1/get-record-list","v1/playback" -> "{\"uuid\":\"u\",\"deviceId\":\"d\",\"startTime\":\"a\",\"endTime\":\"b\"}";
            case "v1/play" -> "{\"uuid\":\"u\",\"deviceId\":\"d\",\"protocol\":\"hls\"}";
            case "v1/set-speed" -> "{\"uuid\":\"u\",\"sessionId\":7,\"speed\":1.5}";
            case "v1/seek" -> "{\"uuid\":\"u\",\"sessionId\":7,\"pos\":1}";
            case "v1/preset-ctrl" -> "{\"uuid\":\"u\",\"deviceId\":\"d\",\"action\":\"goto\",\"presetNum\":1}";
            case "v1/ptz-ctrl" -> "{\"uuid\":\"u\",\"deviceId\":\"d\",\"command\":1,\"stop\":1,\"speed\":2}";
            default -> "{\"uuid\":\"u\",\"sessionId\":7}";
        };
        String data = switch (path) {
            case "plan/getCat" -> "[{\"catName\":\"example\",\"children\":[{\"planId\":2}]}]";
            case "v1/get-record-list" -> "[{\"startTime\":\"a\",\"endTime\":\"b\"}]";
            case "v1/play","v1/playback" -> "{\"sessionId\":7}";
            case "v1/get-progress" -> "{\"pos\":2,\"total\":100}";
            default -> "null";
        };
        if (path.endsWith("loadPlan")) path += "?pageNo=2&pageSize=10&planId=a";
        int before = grants.size();
        assertEquals(401,send(path,"wrong",body).statusCode());
        if (body!=null) assertEquals(400,send(path,group,"{}").statusCode());
        assertEquals(before,grants.size());
        assertTrue(calls.isEmpty());
        reply = "{\"opCode\":0,\"data\":"+data+"}";
        var response = send(path,group,body);
        assertEquals(200,response.statusCode(),response.body());
        var result = json.readTree(response.body());
        assertEquals("200",result.path("code").asText());
        if (!"null".equals(data)) assertEquals(json.readTree(data),result.path("data"));
        assertEquals(1,calls.size());
        var call = calls.getFirst();
        assertEquals(body==null?"GET":"POST",call.method);
        assertEquals("/video-application-service/"+path,call.uri.toString());
        assertEquals("mock-session",call.token);
        assertNull(call.caller);
        if (body!=null) assertEquals(json.readTree(body),json.readTree(call.body));
        var grant = grants.getLast();
        assertEquals("POST",grant.method);
        assertNull(grant.token);
        assertNull(grant.caller);
        assertTrue(grant.contentType.startsWith("multipart/form-data; boundary="));
        assertTrue(grant.body.contains("name=\"platFlag\"\r\n\r\nsample-platform\r\n"));
        var expected = HexFormat.of().formatHex(java.security.MessageDigest.getInstance("MD5").digest("test-secret".getBytes(UTF_8)));
        assertTrue(grant.body.contains("name=\"password\"\r\n\r\n"+expected+"\r\n"));
        assertFalse(grant.body.contains("test-secret"));
        reply = "{\"opCode\":1,\"opDesc\":\"denied\"}";
        assertEquals("500",json.readTree(send(path,group,body).body()).path("code").asText());
        reply = "{\"opCode\":1,\"opDesc\":\"mock-session\"}";
        assertEquals(502,send(path,group,body).statusCode());
        status = 401;
        try {
            reply = "{}";
            assertEquals(502,send(path,group,body).statusCode());
        } finally { status = 200; }
        assertEquals(4,calls.size());
    }
}
