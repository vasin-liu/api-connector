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
class GzParkTest {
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
                .run("--server.port=0","--pilot.enabled=false","--gzparkinside.enabled=true","--gzparkinside.token=reader","--gzparkinside.base="+origin,
                        "--gzparkinside.target-url=https://files.example/inside","--gzparkinside.app-key=local-key","--gzparkinside.app-secret=local-secret",
                        "--gzparkoutside.enabled=true","--gzparkoutside.token=reader","--gzparkoutside.base="+origin,
                        "--gzparkoutside.target-url=https://files.example/outside","--gzparkoutside.app-key=local-key","--gzparkoutside.app-secret=local-secret",
                        "--gzparkgames.enabled=true","--gzparkgames.token=reader","--gzparkgames.base="+origin,
                        "--gzparkgames.target-url=https://files.example/games");
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/gz/parking/";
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
            "getParkingLotBaseRoadInsideList,inside,S10-00000226,S10-00001342",
            "getParkingLotBaseRoadOutsideList,outside,S10-00000227,S10-00001343",
            "getQyhParkingLotBaseList,games,S10-00000261,S10-00001372"
    })
    void envelope(String path,String kind,String outer,String inner) throws Exception {
        calls.clear();
        boolean games = kind.equals("games");
        String body = "{\"appKey\":\"override\",\"appSecret\":\"override\",\"url\":\"ignored\"}";
        assertEquals(401,post(path,"wrong",body).statusCode());
        assertEquals(400,post(path,"reader","{\"pageSize\":\"bad\"}").statusCode());
        assertTrue(calls.isEmpty());
        reply = games ? "{\"retCode\":\"0\",\"retData\":[{\"tccName\":\"demo\"}]}"
                : "{\"success\":true,\"result\":{\"list\":[{\"parkingName\":\"demo\"}]}}";
        var response = post(path,"reader",body);
        assertEquals(200,response.statusCode());
        assertEquals("demo",json.readTree(response.body()).at(games ? "/data/0/tccName" : "/data/0/parkingName").asText());
        var call = calls.getFirst();
        assertEquals("POST",call.method());
        assertEquals(URI.create("/invok"),call.uri());
        assertNull(call.bearer());
        assertNull(call.cookie());
        var tree = json.readTree(call.body());
        assertEquals(outer,tree.path("serviceID").asText());
        assertEquals(inner,tree.at("/serviceDescript/data/serviceID").asText());
        var nested = tree.at("/serviceDescript/data/serviceDescript/data");
        assertEquals("https://files.example/"+kind,nested.path("url").asText());
        assertEquals(json.readTree(games ? "{\"businessID\":\"zhtc_jgpt_qyh_tcc\",\"page\":1,\"pageSize\":100}"
                : "{\"appKey\":\"local-key\",\"appSecret\":\"local-secret\",\"pageNum\":1,\"pageSize\":100000,\"method\":\"queryPage\"}"),
                json.readTree(nested.path("body").asText()));
        reply = games ? "{\"retCode\":\"1\"}" : "{\"success\":false}";
        assertEquals("500",json.readTree(post(path,"reader",body).body()).path("code").asText());
        reply = games ? "{\"retCode\":\"0\"}" : "{\"success\":true,\"result\":{\"list\":[{\"parkingName\":\"local-secret\"}]}}";
        assertEquals(502,post(path,"reader",body).statusCode());
        assertEquals(3,calls.size());
    }
}
