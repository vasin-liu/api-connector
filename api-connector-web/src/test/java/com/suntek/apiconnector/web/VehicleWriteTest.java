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
class VehicleWriteTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private volatile com.sun.net.httpserver.Headers captured;
    private volatile String method, payload;
    private HttpServer stub;
    private ServletWebServerApplicationContext app;
    private String url;

    private final List<String> logins = new CopyOnWriteArrayList<>();
    private volatile boolean unsupported;
    private volatile int status = 200;
    private volatile boolean leaked;
    @BeforeAll void start() throws Exception {
        stub = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        stub.createContext("/", exchange -> {
            try (exchange) {
                if (exchange.getRequestURI().getPath().equals("/videoService/accounts/authorize")) {
                    leaked |= exchange.getRequestHeaders().containsKey("X-Subject-Token");
                    String login = new String(exchange.getRequestBody().readAllBytes(),UTF_8);
                    logins.add(login);
                    boolean signed = json.readTree(login).has("signature");
                    String challenge = "{\"realm\":\"test-realm\",\"randomKey\":\"test-random-key\",\"encryptType\":\"MD5\""
                            + (unsupported ? ",\"method\":\"other\"}" : "}");
                    byte[] bytes = (signed ? "{\"token\":\"test-token\",\"duration\":86400}" : challenge).getBytes(UTF_8);
                    exchange.sendResponseHeaders(signed ? 200 : 401,bytes.length);
                    exchange.getResponseBody().write(bytes);
                    return;
                }
                calls.add(exchange.getRequestURI());
                captured = exchange.getRequestHeaders();
                method = exchange.getRequestMethod();
                payload = new String(exchange.getRequestBody().readAllBytes(),UTF_8);
                byte[] bytes = reply.getBytes(UTF_8);
                if (status == -1) {
                    try { Thread.sleep(1800); } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
                    return;
                }
                exchange.sendResponseHeaders(status,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        stub.start();
        String origin = "http://127.0.0.1:"+stub.getAddress().getPort();
        app = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
            .run("--server.port=0","--pilot.enabled=false",
                 "--vehicleinsert.enabled=true","--vehicleinsert.token=insert","--vehicleinsert.base="+origin,
                 "--vehicleinsert.username=test-user","--vehicleinsert.password=test-pass",
                 "--vehicledelete.enabled=true","--vehicledelete.token=delete","--vehicledelete.base="+origin,
                 "--vehicledelete.timeout-ms=1200","--vehicledelete.username=test-user","--vehicledelete.password=test-pass");
        url = "http://127.0.0.1:"+app.getWebServer().getPort()+"/trafficDaHua/";
    }

    @AfterAll void stop() {
        if (app != null) app.close();
        if (stub != null) stub.stop(0);
        client.close();
    }

    private HttpResponse<String> post(String name, String token, String body) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(url+name))
            .timeout(Duration.ofSeconds(15)).header("Content-Type","application/json")
            .header("Authorization","Bearer "+token).POST(HttpRequest.BodyPublishers.ofString(body)).build(),
            HttpResponse.BodyHandlers.ofString());
    }

    @Test void isolatedMutations() throws Exception {
        for (boolean remove : List.of(false,true)) {
            String route = remove ? "jg/eventdetect/v1/trafficevent/deletetrafficevent" : "jg/trafficVehicle/illegalLib/insert";
            String token = remove ? "delete":"insert";
            String input = remove ? "{\"recordId\":[\"r\"],\"extra\":1}" : "{\"recordId\":\"r\",\"extra\":1}";
            calls.clear();
            logins.clear();
            status = 200;
            assertEquals(401,post(route,remove ? "insert":"delete",input).statusCode());
            if (remove) assertEquals(400,post(route,token,"{\"recordId\":[]}").statusCode());
            assertTrue(calls.isEmpty());
            assertTrue(logins.isEmpty());
            reply = remove ? "" : "{\"code\":0,\"insertCount\":1,\"extra\":1}";
            var result = post(route,token,input);
            assertEquals(200,result.statusCode(),result.body());
            assertEquals(1,calls.size());
            assertEquals(2,logins.size());
            assertEquals("/"+route,calls.getFirst().toString());
            assertFalse(payload.contains("extra"));
            assertEquals("test-token",captured.getFirst("X-Subject-Token"));
            assertEquals("POST",method);
            var data = json.readTree(result.body()).path("data");
            if (remove) assertTrue(data.asBoolean());
            else assertEquals(1,data.path("insertCount").asInt());
            reply = "{\"code\":91,\"message\":\"denied\"}";
            assertEquals("91",json.readTree(post(route,token,input).body()).path("code").asText());
            assertEquals(2,calls.size());
            for (int error : List.of(401,503)) {
                status = error;
                int before = calls.size();
                assertEquals(502,post(route,token,input).statusCode());
                assertEquals(before+1,calls.size());
            }
            if (remove) {
                status = -1;
                int before = calls.size();
                var timeout = post(route,token,input);
                assertTrue(Set.of(502,504).contains(timeout.statusCode()));
                assertEquals(before+1,calls.size());
            }
        }
    }
}
