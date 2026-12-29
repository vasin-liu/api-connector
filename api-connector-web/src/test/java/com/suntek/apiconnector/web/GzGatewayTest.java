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
class GzGatewayTest {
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
                .run("--server.port=0","--pilot.enabled=false","--gzgwlogin.enabled=true","--gzgwlogin.token=reader","--gzgwlogin.base="+origin,
                        "--gzgwlogin.account=demo-account","--gzgwlogin.password=demo-password",
                        "--gzgwforecast.enabled=true","--gzgwforecast.token=reader","--gzgwforecast.base="+origin,
                        "--gzgwforecast.account=demo-account","--gzgwforecast.password=demo-password");
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/gz/";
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

    @Test void login() throws Exception {
        calls.clear();
        String path = "parking/loginV2";
        assertEquals(401,post(path,"wrong","").statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"success\":true,\"result\":{\"accessToken\":\"demo-vendor-token\",\"expireInSeconds\":300}}";
        var response = post(path,"reader","{}");
        assertTrue(json.readTree(response.body()).path("data").asBoolean());
        assertFalse(response.body().contains("demo-vendor-token"));
        var call = calls.getFirst();
        assertEquals(URI.create("/invok"),call.uri());
        assertEquals("POST",call.method());
        assertNull(call.bearer());
        var tree = json.readTree(call.body());
        assertEquals("S10-00000144",tree.path("serviceID").asText());
        assertEquals("S10-00001289",tree.at("/serviceDescript/data/serviceID").asText());
        assertEquals("demo-password",tree.at("/serviceDescript/data/serviceDescript/data/passWord").asText());
        reply = "{\"success\":false}";
        assertEquals("500",json.readTree(post(path,"reader","").body()).path("code").asText());
        reply = "{\"success\":true}";
        assertEquals(502,post(path,"reader","").statusCode());
        assertEquals(3,calls.size());
    }

    @Test void forecast() throws Exception {
        calls.clear();
        String path = "forecast?date=2025-01-02&ftime=08&area=demo";
        assertEquals(401,post(path,"wrong","").statusCode());
        assertEquals(400,post("forecast?date=invalid","reader","").statusCode());
        assertTrue(calls.isEmpty());
        reply = """
            <getDataResponse xmlns="http://service.whole.qx.com"><return xmlns:m="http://model.whole.qx.com/xsd">
            <m:code>0000</m:code><m:content><![CDATA[
            [{"RTIME":"2025-01-02 08:00:00","FTIME":"08","AREA":"demo-1","F12ICON":"00","L12ICON":"00"},
             {"RTIME":"2025-01-03 08:00:00","FTIME":"08","AREA":"demo-1"}]
            ]]></m:content></return></getDataResponse>""";
        var response = post(path,"reader","");
        assertEquals(200,response.statusCode());
        var rows = json.readTree(response.body()).path("data");
        assertEquals(1,rows.size());
        assertEquals("晴",rows.at("/0/weatherTypeView").asText());
        var call = calls.getFirst();
        assertEquals(URI.create("/invok"),call.uri());
        assertNull(call.cookie());
        var tree = json.readTree(call.body());
        assertEquals("S10-00000069",tree.path("serviceID").asText());
        assertEquals("S10-00001277",tree.at("/serviceDescript/data/serviceID").asText());
        var param = tree.at("/serviceDescript/data/serviceDescript/data/param").asText();
        assertTrue(param.startsWith("json="));
        assertEquals("SEVENDAYSFORECAST",json.readTree(param.substring(5)).path("interfaceId").asText());
        reply = "<!DOCTYPE getDataResponse>"+reply;
        assertEquals(502,post(path,"reader","").statusCode());
        reply = "<invalid/>";
        assertEquals(502,post(path,"reader","").statusCode());
        assertEquals(3,calls.size());
    }
}
