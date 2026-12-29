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
class ParkingReadTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private volatile com.sun.net.httpserver.Headers captured;
    private volatile String method, payload;
    private HttpServer stub;
    private ServletWebServerApplicationContext app;
    private String url;

    @BeforeAll void start() throws Exception {
        stub = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        stub.createContext("/", exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestURI());
                captured = exchange.getRequestHeaders();
                method = exchange.getRequestMethod();
                payload = new String(exchange.getRequestBody().readAllBytes(),UTF_8);
                byte[] bytes = reply.replace("ECHO",json.readTree(payload).path("key").asText()).getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        stub.start();
        app = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
            .run("--server.port=0","--pilot.enabled=false","--keytop.enabled=true","--keytop.token=reader",
                 "--keytop.app-id=85","--keytop.app-secret=test-key","--keytop.base=http://127.0.0.1:"+stub.getAddress().getPort());
        url = "http://127.0.0.1:"+app.getWebServer().getPort()+"/parking-lot/keytop/";
    }

    @AfterAll void stop() {
        if (app != null) app.close();
        if (stub != null) stub.stop(0);
        client.close();
    }

    private HttpResponse<String> get(String path,String token) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(url+path)).timeout(Duration.ofSeconds(15))
                .header("Authorization","Bearer "+token).GET().build(),HttpResponse.BodyHandlers.ofString());
    }

    @TestFactory List<DynamicTest> queries() {
        return List.of("getCarInoutInfo","getFreeSpaceNum").stream().map(name -> DynamicTest.dynamicTest(name,() -> {
            calls.clear();
            boolean records = name.equals("getCarInoutInfo");
            String path = name+"?parkId=7&key=caller&appId=900"+(records ?
                    "&startTime=2025-01-01%2000:00:00&endTime=2025-01-02%2000:00:00" : "");
            reply = json.createObjectNode().put("resCode","0").put("data",records
                    ? "{\"totalCount\":1,\"detailList\":[{\"trafficId\":\"x\",\"extra\":1}]}"
                    : "{\"freeSpaceNum\":9,\"extra\":1}").toString();
            assertEquals(401,get(path,"wrong").statusCode());
            assertEquals(400,get(path.replace(records ? "2025-01-01":"parkId=7",records ? "2025-02-30":"parkId=x"),"reader").statusCode());
            assertTrue(calls.isEmpty());
            var response = get(path,"reader");
            assertEquals(200,response.statusCode(),response.body());
            assertEquals(1,calls.size());
            assertEquals("POST",method);
            assertEquals(records ? "/api/wec/GetCarInoutInfo":"/api/wec/GetFreeSpaceNum",calls.getFirst().toString());
            assertEquals("1.0.0",captured.getFirst("version"));
            assertEquals("zh-CN",captured.getFirst("accept-language"));
            assertNull(captured.getFirst("Authorization"));
            var body = json.readTree(payload);
            assertEquals(85,body.path("appId").intValue());
            assertEquals(7,body.path("parkId").intValue());
            assertEquals(name,body.path("serviceCode").textValue());
            assertTrue(body.path("ts").textValue().matches("[0-9]{13}"));
            assertTrue(body.path("reqId").textValue().matches("[0-9]+"));
            var parts = new TreeSet<String>();
            body.fields().forEachRemaining(e -> {
                if (!Set.of("appId","key").contains(e.getKey())) parts.add(e.getKey()+"="+e.getValue().asText());
            });
            String canonical = String.join("&",parts)+"&test-key";
            assertEquals(HexFormat.of().withUpperCase().formatHex(java.security.MessageDigest.getInstance("MD5")
                    .digest(canonical.getBytes(UTF_8))),body.path("key").asText());
            assertFalse(response.body().contains("extra"));
            var data = json.readTree(response.body()).path("data");
            if (records) {
                assertEquals(1000,body.path("pageSize").intValue());
                assertEquals(1,body.path("pageIndex").intValue());
                assertEquals("2025-01-01 00:00:00",body.path("startTime").asText());
                assertEquals("x",data.at("/detailList/0/trafficId").asText());
            } else assertEquals(9,data.path("freeSpaceNum").intValue());
            reply = "{\"resCode\":\"1\",\"resMsg\":\"denied\"}";
            assertEquals("400",json.readTree(get(path,"reader").body()).path("code").asText());
            reply = "{\"resCode\":\"0\",\"data\":\"invalid\"}";
            assertEquals(502,get(path,"reader").statusCode());
            reply = "{\"resCode\":\"1\",\"resMsg\":\"ECHO\"}";
            assertEquals(502,get(path,"reader").statusCode());
            assertEquals(4,calls.size());
        })).toList();
    }
}
