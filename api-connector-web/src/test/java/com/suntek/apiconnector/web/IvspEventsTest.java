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
class IvspEventsTest {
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
                boolean login = call.uri.getPath().equals("/mxap-sysmanager/account/plat/login");
                (login ? grants : calls).add(call);
                String answer = login ? "{\"opCode\":0,\"data\":{\"token\":\"mock-session\"}}" : reply;
                byte[] bytes = answer.getBytes(UTF_8);
                exchange.sendResponseHeaders(login ? 200 : status,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        var args = new ArrayList<>(List.of("--server.port=0","--pilot.enabled=false","--ivspsubscribe.master=https://fixture.invalid/events"));
        for (String group : List.of("read","subscribe","cancel")) {
            String prefix = "--ivsp"+group+".";
            args.addAll(List.of(prefix+"enabled=true",prefix+"token="+group+"-reader",prefix+"app-id=sample-platform",
                    prefix+"app-secret=test-secret",prefix+"base=http://127.0.0.1:"+server.getAddress().getPort()));
        }
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class).run(args.toArray(String[]::new));
        base = "http://127.0.0.1:"+context.getWebServer().getPort()+"/ivsp/eventInfo/";
    }

    @AfterAll void stop() {
        if (context!=null) context.close();
        if (server!=null) server.stop(0);
        client.close();
    }

    private HttpResponse<String> send(String path,String group,String body) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create(base+path)).header("Authorization","Bearer "+group+"-reader")
                .timeout(Duration.ofSeconds(15)).header("x_auth_token","spoof");
        if (body==null) builder.POST(HttpRequest.BodyPublishers.noBody());
        else builder.header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(body));
        return client.send(builder.build(),HttpResponse.BodyHandlers.ofString());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"getCount,read,getCount","list,read,EventList",
            "regSubscribe,subscribe,regSubscribe","delSubscribe,cancel,delSubscribe"})
    void event(String path,String group,String endpoint) throws Exception {
        calls.clear();
        String payload = switch (path) {
            case "getCount" -> "{\"eventType\":[1],\"cameraID\":[\"sample\"]}";
            case "list" -> "{\"pageNum\":2,\"pageSize\":10}";
            case "regSubscribe" -> "{\"httpAddressMaster\":\"https://fixture.invalid/events\"}";
            default -> "null";
        };
        String body = group.equals("cancel") ? null : "{\"data\":"+payload+",\"token\":\"bad\"}";
        int before = grants.size();
        assertEquals(401,send(path,"wrong",body).statusCode());
        if (body!=null) assertEquals(400,send(path,group,"{}").statusCode());
        if (group.equals("subscribe"))
            assertEquals(400,send(path,group,body.replace("fixture","other")).statusCode());
        assertTrue(calls.isEmpty());
        assertEquals(before,grants.size());
        String data = switch (path) {
            case "getCount" -> "5";
            case "list" -> "[{\"eventId\":\"demo\",\"extra\":\"hidden\"}]";
            default -> "true";
        };
        reply = "{\"opCode\":0,\"pageNum\":2,\"pageSize\":10,\"total\":15,\"data\":"+data+"}";
        var response = send(path,group,body);
        assertEquals(200,response.statusCode(),response.body());
        var result = json.readTree(response.body());
        assertEquals("200",result.path("code").asText());
        if (path.equals("list")) {
            assertEquals(15,result.at("/data/total").asInt());
            assertEquals(2,result.at("/data/current").asInt());
            assertEquals(10,result.at("/data/size").asInt());
            assertEquals("demo",result.at("/data/records/0/eventId").asText());
            assertFalse(response.body().contains("hidden"));
        } else assertEquals(json.readTree(data),result.path("data"));
        var grant = grants.getLast();
        assertTrue(grant.contentType.startsWith("multipart/form-data; boundary="));
        assertFalse(grant.body.contains("test-secret"));
        assertNull(grant.token);
        assertEquals(1,calls.size());
        var call = calls.getFirst();
        assertEquals("POST",call.method);
        assertEquals("/mxap-iap-ext/Event-info/"+endpoint,call.uri.toString());
        assertEquals("mock-session",call.token);
        assertNull(call.caller);
        assertEquals(json.readTree(payload),json.readTree(call.body));
        reply = "{\"opCode\":1,\"opDesc\":\"failed\"}";
        assertEquals("500",json.readTree(send(path,group,body).body()).path("code").asText());
        reply = "{\"opCode\":1,\"opDesc\":\"mock-session\"}";
        assertEquals(502,send(path,group,body).statusCode());
        status = 401;
        try { assertEquals(502,send(path,group,body).statusCode()); }
        finally { status = 200; }
        assertEquals(4,calls.size());
    }
}
