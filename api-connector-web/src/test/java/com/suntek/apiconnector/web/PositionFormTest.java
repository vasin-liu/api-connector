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
class PositionFormTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    private volatile com.sun.net.httpserver.Headers captured;
    private volatile String method;
    private final List<String> forms = new CopyOnWriteArrayList<>();
    private volatile String payload;
    private final List<com.sun.net.httpserver.Headers> history = new CopyOnWriteArrayList<>();

    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestURI());
                captured = exchange.getRequestHeaders();
                method = exchange.getRequestMethod();
                history.add(captured);
                payload = new String(exchange.getRequestBody().readAllBytes(),UTF_8);
                forms.add(payload);
                byte[] bytes = (payload.contains("method=jimi.oauth.token.get") ?
                        "{\"code\":0,\"result\":{\"expires_in\":7200,\"access_token\":\"session+demo\"}}" : reply).getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--tuqiang.enabled=true","--tuqiang.token=reader","--tuqiang.app-key=app-demo","--tuqiang.app-secret=secret-demo","--tuqiang.api-path=/form","--tuqiang.account=mock-account","--tuqiang.password=mock-password",
                        "--tuqiang.base=http://127.0.0.1:" + server.getAddress().getPort());
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/tuqiang/";
    }

    @AfterAll
    void stop() {
        if (context != null) context.close();
        if (server != null) server.stop(0);
        client.close();
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base + path))
                .header("Authorization","Bearer "+token).timeout(Duration.ofSeconds(10)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> track(String token,String body) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base+"getTrackList?signature=spoof"))
                .header("Authorization","Bearer "+token).header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).timeout(Duration.ofSeconds(15)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private Map<String,String> verify(int i) throws Exception {
        var args = new TreeMap<String,String>();
        for (var pair : forms.get(i).split("&")) {
            var fields = pair.split("=",2);
            assertNull(args.put(fields[0],URLDecoder.decode(fields[1],UTF_8)));
        }
        assertEquals("/form",calls.get(i).toString());
        var headers = history.get(i);
        assertNull(headers.getFirst("X-Position-Session"));
        assertNull(headers.getFirst("Authorization"));
        assertEquals("application/x-www-form-urlencoded",headers.getFirst("Content-Type"));
        assertEquals("app-demo",args.get("app_key"));
        assertEquals("1.0",args.get("v"));
        assertEquals("md5",args.get("sign_method"));
        assertEquals("json",args.get("format"));
        assertFalse(forms.get(i).contains("mock-password"));
        String sign = args.remove("sign");
        String joined = args.entrySet().stream().map(e -> e.getKey()+e.getValue()).collect(java.util.stream.Collectors.joining());
        assertEquals(HexFormat.of().withUpperCase().formatHex(java.security.MessageDigest.getInstance("MD5")
                .digest(("secret-demo"+joined+"secret-demo").getBytes(UTF_8))),sign);
        return args;
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans={true,false})
    void read(boolean batch) throws Exception {
        int count = calls.size();
        String path = "getLatestGpsByImei?imei=a%2Bb&access_token=spoof";
        String body = "{\"imei\":\"a+b\",\"mapType\":\"GOOGLE\",\"beginTime\":\"2026-01-01 10:00:00\",\"calMile\":\"1\"}";
        assertEquals(401,(batch?track("bad",body):get(path,"bad")).statusCode());
        assertEquals(400,(batch?track("reader","{}"):get("getLatestGpsByImei","reader")).statusCode());
        assertEquals(count,calls.size());
        reply = "{\"code\":0,\"message\":\"ok\",\"result\":[{\"lng\":1,\"extra\":\"hidden\"}]}";
        var response = batch?track("reader",body):get(path,"reader");
        assertEquals(200,response.statusCode(),response.body());
        assertEquals(1,json.readTree(response.body()).at("/data/0/lng").asInt(),response.body());
        assertFalse(response.body().contains("hidden"));
        assertEquals("POST",method);
        var login = verify(0);
        assertEquals("jimi.oauth.token.get",login.get("method"));
        assertEquals("mock-account",login.get("user_id"));
        assertEquals(HexFormat.of().formatHex(java.security.MessageDigest.getInstance("MD5")
                .digest("mock-password".getBytes(UTF_8))),login.get("user_pwd_md5"));
        var call = verify(calls.size()-1);
        assertEquals(batch?"jimi.device.track.list":"jimi.device.location.get",call.get("method"));
        assertEquals("a+b",call.get(batch?"imei":"imeis"));
        assertEquals("session+demo",call.get("access_token"));
        assertEquals("GOOGLE",call.get("map_type"));
        if (batch) assertEquals("2026-01-01 10:00:00",call.get("begin_time"));
        count = calls.size();
        reply = "{\"code\":403,\"message\":\"denied\"}";
        response = batch?track("reader",body):get(path,"reader");
        assertEquals("400",json.readTree(response.body()).path("code").asText());
        reply = "{\"code\":403,\"message\":\"session+demo\"}";
        assertEquals(502,(batch?track("reader",body):get(path,"reader")).statusCode());
        assertEquals(count+2,calls.size());
    }
}
