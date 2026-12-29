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
class ViewReadsTest {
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
                .run("--server.port=0","--pilot.enabled=false","--viewreads.enabled=true","--viewreads.token=reader",
                        "--viewreads.base="+origin);
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/viewlib/";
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
        "person/v2/structPage,/archive-search-service/person/v2/structPage,archive",
        "track/person,/archive-person-service/track/person,track",
        "track/person/getPersonTrackCount,/archive-person-service/track/person/getPersonTrackCount,count"
    })
    void read(String path, String target, String shape) throws Exception {
        calls.clear();
        String body = "{\"pageNum\":2,\"token\":\"ignored\"}";
        assertEquals(401,post(path,"wrong",body).statusCode());
        assertEquals(400,post(path,"reader","{\"pageNum\":\"bad\"}").statusCode());
        assertTrue(calls.isEmpty());
        String data = switch(shape) {
            case "archive" -> "[{\"ProfileId\":\"demo\",\"TagCodeList\":[\"T\"],\"Secret\":\"hidden\"}]";
            case "track" -> "[{\"StorageTime\":\"2025-01-02 00:00:00\",\"ShotTime\":\"2025-01-01 00:00:00\"}]";
            default -> "0";
        };
        reply = "{\"StatusCode\":200,\"Data\":"+data+"}";
        var response = post(path,"reader",body);
        assertEquals(200,response.statusCode());
        assertFalse(response.body().contains("hidden"));
        var result = json.readTree(response.body()).path("data");
        switch (shape) {
            case "archive" -> {
                assertEquals("demo",result.at("/0/profileId").asText());
                assertEquals("T",result.at("/0/tagCodeList/0").asText());
                assertTrue(result.at("/0/similarity").isInt());
            }
            case "track" -> {
                assertEquals("2025-01-02 00:00:00",result.at("/0/shotTime").asText());
                assertEquals("2025-01-01 00:00:00",result.at("/0/storageTime").asText());
            }
            default -> assertEquals(json.readTree("0"),result);
        }
        var call = calls.getFirst();
        assertEquals("POST",call.method());
        assertEquals(URI.create(target),call.uri());
        assertEquals(json.readTree(shape.equals("archive") ? "{\"pageNum\":2,\"searchTag\":false}"
                : "{\"pageNum\":2,\"pageSize\":0,\"algorithmVersion\":0}"),json.readTree(call.body()));
        assertNull(call.bearer());
        assertNull(call.cookie());
        assertNull(call.token());
        reply = "{\"StatusCode\":500,\"OpDesc\":\"failed\"}";
        assertNotEquals("200",json.readTree(post(path,"reader",body).body()).path("code").asText());
        reply = "{\"StatusCode\":200}";
        assertEquals(502,post(path,"reader",body).statusCode());
        assertEquals(3,calls.size());
    }

    @Test void detail() throws Exception {
        calls.clear();
        String path = "archivePerson/demo";
        assertEquals(401,post(path,"invalid","").statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"StatusCode\":200,\"Data\":{\"ImageID\":\"fixture\",\"ExtraInfo\":{\"hidden\":1},"
                +"\"FirstDevice\":{\"DeviceId\":\"unit\"},\"TagList\":[{\"Name\":\"example\"}]}}";
        var result = post(path+"?supplierCode=a%26b","reader","");
        assertEquals(200,result.statusCode());
        var data = json.readTree(result.body()).required("data");
        assertEquals("fixture",data.at("/imageId").asText());
        assertEquals("unit",data.at("/firstDevice/deviceId").asText());
        assertEquals("example",data.at("/tagList/0/name").asText());
        assertFalse(result.body().contains("hidden"));
        var call = calls.getFirst();
        assertEquals("GET",call.method());
        assertNull(call.cookie());
        assertNull(call.bearer());
        assertEquals("/archive-person-service/archive-person/demo?SupplierCode=a%26b",call.uri().toString());
        reply = "{\"StatusCode\":200}";
        assertEquals(502,post(path,"reader","").statusCode());
        assertNull(calls.getLast().uri().getRawQuery());
        assertEquals(2,calls.size());
    }
}
