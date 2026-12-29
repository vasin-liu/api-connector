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
class OmofReadTest {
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
                var call = new Call(exchange.getRequestMethod(),exchange.getRequestURI(),headers.getFirst("SecurityToken"),
                        new String(exchange.getRequestBody().readAllBytes(),UTF_8),headers.getFirst("Content-Type"),
                        headers.getFirst("Authorization"));
                boolean login = call.uri.getPath().equals("/VIID/External/Login");
                (login ? grants : calls).add(call);
                String answer = login ? "{\"StatusCode\":200,\"SecurityToken\":\"mock-session\"}" : reply;
                byte[] bytes = answer.getBytes(UTF_8);
                exchange.sendResponseHeaders(login ? 200 : status,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        var args = new ArrayList<>(List.of("--server.port=0","--pilot.enabled=false","--omofshare.types=Devices","--omofshare.fields=DeviceID","--omofraw.fields=SBBM"));
        for (String group : List.of("camera","raw","share")) {
            String prefix = "--omof"+group+".";
            args.addAll(List.of(prefix+"enabled=true",prefix+"token="+group+"-reader",prefix+"app-id=sample-platform",
                    prefix+"app-secret=test-secret",prefix+"base=http://127.0.0.1:"+server.getAddress().getPort()));
        }
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class).run(args.toArray(String[]::new));
        base = "http://127.0.0.1:"+context.getWebServer().getPort()+"/omof/";
    }

    @AfterAll void stop() {
        if (context!=null) context.close();
        if (server!=null) server.stop(0);
        client.close();
    }

    private HttpResponse<String> send(String path,String group,String body) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create(base+path)).header("Authorization","Bearer "+group+"-reader")
                .timeout(Duration.ofSeconds(15)).header("SecurityToken","spoof");
        if (body!=null) builder.header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(body));
        return client.send(builder.build(),HttpResponse.BodyHandlers.ofString());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "camera/list,camera,Cameras,sbbm","camera/listRaw,raw,Cameras,SBBM",
        "device/listDeviceShareRaw,share,Devices,DeviceID"
    })
    void read(String path,String group,String target,String field) throws Exception {
        calls.clear();
        boolean share = group.equals("share");
        String body = "{\"current\":2,\"size\":5,\"typeAlias\":\"Devices\",\"districtCode\":\"demo\",\"offset\":500,"
                +"\"updateTimeRange1\":\"2026-01-02\"}";
        int before = grants.size();
        assertEquals(401,send(path,"wrong",body).statusCode());
        assertEquals(400,send(path,group,body.replace("2026-01","2026-13")).statusCode());
        if (share) assertEquals(400,send(path,group,body.replace("Devices","../Login")).statusCode());
        assertEquals(before,grants.size());
        assertTrue(calls.isEmpty());
        reply = "{\"StatusCode\":\"0\",\"TotalCount\":6,\""+(share?"DataList":"CameraList")
                +"\":[{\"SBBM\":\"demo\",\"DeviceID\":\"demo\",\"SBKL\":\"hidden\",\"SBYHM\":\"hidden\"}]}";
        var response = send(path,group,body);
        assertEquals(200,response.statusCode(),response.body());
        var result = json.readTree(response.body());
        assertEquals("demo",result.at("/data/records/0/"+field).asText(),response.body());
        assertEquals(6,result.at("/data/total").asInt());
        assertEquals(2,result.at("/data/current").asInt());
        assertFalse(response.body().contains("hidden"));
        var grant = grants.getLast();
        assertEquals("POST",grant.method);
        assertNull(grant.token);
        assertEquals(json.readTree("{\"USERID\":\"sample-platform\",\"PASSWORD\":\"test-secret\"}"),json.readTree(grant.body));
        assertEquals(1,calls.size());
        var call = calls.getFirst();
        assertEquals("POST",call.method);
        assertEquals("/VIID/External/"+target,call.uri.toString());
        assertEquals("mock-session",call.token);
        assertNull(call.caller);
        var wire = json.readTree(call.body);
        assertEquals(5,wire.path("offset").asInt());
        assertEquals(5,wire.path("limit").asInt());
        assertEquals("2026-01-02 00:00:00",wire.path("st").asText());
        assertEquals(!share,wire.has("XZQY"));
        assertFalse(wire.has("typeAlias"));
        reply = "{\"StatusCode\":403}";
        assertEquals("400",json.readTree(send(path,group,body).body()).path("code").asText());
        reply = "{\"StatusCode\":0,\"StatusString\":\"mock-session\"}";
        assertEquals(502,send(path,group,body).statusCode());
        assertEquals(3,calls.size());
    }
}
