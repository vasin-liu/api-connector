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
class UtcsSiteTest {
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
                .run("--server.port=0","--pilot.enabled=false","--utcssite.enabled=true","--utcssite.token=reader",
                        "--utcssite.base="+origin);
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/";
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
            "schedulePlan/getSiteLaneList,getsitelanelist,lane",
            "schedulePlan/getSiteRoadcl,getsitenextIntersectionlist,road",
            "schedulePlan/pageBasSiteinfo,pageBasSiteinfo,page",
            "signalStaticRunningData/getsitelanelist?siteCode=S,getsitelanelist,static"
    })
    void site(String path, String endpoint, String shape) throws Exception {
        calls.clear();
        boolean page = shape.equals("page");
        String body = shape.equals("static") ? "" : page
                ? "{\"code3rd\":\"xinKong\",\"currentPage\":2,\"pageSize\":10,\"crossingId\":\"C\",\"ignored\":1}"
                : "{\"code3rd\":\"xinKong\",\"crossId\":\"S\",\"ignored\":1}";
        String data = switch (shape) {
            case "page" -> "{\"total\":12,\"rows\":[]}";
            case "road" -> "[{\"nextSiteCode\":\"B\",\"distance\":3.5}]";
            default -> "[{\"siteCode\":\"S\",\"laneNum\":2}]";
        };
        reply = "{\"code\":200,\"obj\":"+data+"}";
        assertEquals(401,post(path,"wrong",body).statusCode());
        assertEquals(400,post(path.split("[?]")[0],"reader","{\"code3rd\":\"yunChuang\"}").statusCode());
        assertTrue(calls.isEmpty());
        var response = post(path,"reader",body);
        assertEquals(200,response.statusCode());
        assertEquals(json.readTree(data),json.readTree(response.body()).path("data"));
        var call = calls.getFirst();
        assertEquals("POST",call.method());
        assertEquals(URI.create("/utcs/unifysignal/"+endpoint),call.uri());
        assertEquals(json.readTree(page ? "{\"currentPage\":2,\"pageSize\":10,\"crossingId\":\"C\"}"
                : "{\"siteCode\":\"S\"}"),json.readTree(call.body()));
        assertNull(call.bearer());
        assertNull(call.cookie());
        reply = "{\"code\":500,\"msg\":\"failed\"}";
        assertNotEquals("200",json.readTree(post(path,"reader",body).body()).path("code").asText());
        reply = "{\"code\":200}";
        assertEquals(502,post(path,"reader",body).statusCode());
        assertEquals(3,calls.size());
    }
}
