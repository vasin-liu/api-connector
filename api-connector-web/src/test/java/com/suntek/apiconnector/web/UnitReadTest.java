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
class UnitReadTest {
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
                .run("--server.port=0","--pilot.enabled=false","--jingyi.enabled=true","--jingyi.token=reader",
                        "--jingyi.app-secret=local+key","--jingyi.base="+origin);
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/jingyi/";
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
        "unitinfo,Unitinfo,jgdm,jgdm","policeinfo,Policeinfo,jyXm,realname","videoinfo,Videoinfo,wjbh,filename"
    })
    void read(String route,String target,String raw,String field) throws Exception {
        calls.clear();
        String path = route+"?unitcode=a%2Bb&authKey=spoof";
        boolean video = route.startsWith("video");
        String body = video ? "{\"jyXm\":\"demo\",\"pssjStart\":\"2026-01-02 10:00:00\",\"authKey\":\"bad\"}"
                : "{\"jgdm\":\"demo\",\"authKey\":\"bad\"}";
        assertEquals(401,post(path,"wrong",body).statusCode());
        assertEquals(400,post(route,"reader",body).statusCode());
        if (video) assertEquals(400,post(path,"reader",body.replace("01-02","02-31")).statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"code\":1,\"message\":\"ok\",\"record\":[{\""+raw+"\":\"demo\",\"extra\":\"hidden\"}]}";
        var response = post(path,"reader",body);
        assertEquals(200,response.statusCode(),response.body());
        assertEquals("demo",json.readTree(response.body()).at("/data/0/"+field).asText(),response.body());
        assertFalse(response.body().contains("hidden"));
        assertEquals(1,calls.size());
        var call = calls.getFirst();
        assertEquals("POST",call.method);
        assertNull(call.bearer);
        assertEquals("/joinApi/"+target+".php",call.uri.getPath());
        assertEquals(Set.of("unitcode=a%2Bb","authKey=local%2Bkey"),Set.of(call.uri.getRawQuery().split("&")));
        assertEquals(json.readTree(video ? "{\"jy_xm\":\"demo\",\"pssj_start\":\"2026-01-02 10:00:00\"}"
                : "{\"jgdm\":\"demo\"}"),json.readTree(call.body));
        reply = "{\"code\":2,\"message\":\"denied\",\"record\":[]}";
        assertEquals("400",json.readTree(post(path,"reader",body).body()).path("code").asText());
        reply = "{\"code\":2,\"message\":\"local+key\"}";
        assertEquals(502,post(path,"reader",body).statusCode());
        assertEquals(3,calls.size());
    }
}
