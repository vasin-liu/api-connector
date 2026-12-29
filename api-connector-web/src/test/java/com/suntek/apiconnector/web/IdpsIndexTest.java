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
class IdpsIndexTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile boolean fail;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    private volatile com.sun.net.httpserver.Headers captured;
    private volatile String method;
    private final List<String> signatures = new CopyOnWriteArrayList<>();

    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestURI());
                captured = exchange.getRequestHeaders();
                method = exchange.getRequestMethod();
                signatures.add(captured.getFirst("X-Auth-Signature"));
                String path = exchange.getRequestURI().getPath();
                String value = path.endsWith("/speeds") ? "\"value\":\"35.5\"" :
                        path.endsWith("/road-speeds") ? "\"roadSpeed\":\"35.5\"" :
                        path.endsWith("/congestion-indexes") ? "\"congestionIndexe\":2" : "\"congestionMiles\":\"1234.5\"";
                String extra = calls.size()==1 ? "{\"time\":\"2026-01-01 11:30:00\","+value+"}," : "";
                String reply = fail && calls.size()==2 ? "{\"success\":false,\"obj\":[]}" :
                        "{\"success\":true,\"obj\":["+extra+"{\"time\":\"2026-01-01 10:00:00\","+value+"}]}";
                byte[] bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--idps.enabled=true","--idps.token=reader","--idps.access-key=access-a","--idps.secret-key=secret-b",
                        "--idps.base=http://127.0.0.1:" + server.getAddress().getPort());
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/idps/";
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

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans={false,true})
    void index(boolean district) throws Exception {
        calls.clear();
        signatures.clear();
        fail = false;
        String route = district ? "districtIndex?domain_code=a&domain_type=b" : "roadIndex?roadclid=a";
        assertEquals(400,get(route,"reader").statusCode());
        route += "&from_time=c&to_time=d";
        assertEquals(401,get(route,"wrong").statusCode());
        assertTrue(calls.isEmpty());
        var response = get(route,"reader");
        assertEquals(200,response.statusCode(),response.body());
        var rows = json.readTree(response.body()).path("data");
        assertEquals(2,rows.size(),response.body());
        assertEquals("10:00",rows.at("/0/pureHhMmTime").asText());
        assertEquals(35.5,rows.at("/0/speeds").asDouble());
        assertEquals(2,rows.at("/0/congestionIndexe").asInt());
        assertEquals(1.235,rows.at("/0/congestionMilesKm").asDouble());
        assertFalse(rows.get(1).has("congestionMiles"));
        assertEquals(3,new HashSet<>(signatures).size());
        var names = district ? List.of("road-speeds","congestion-miles","congestion-indexes")
                             : List.of("speeds","congestion-indexes","congestion-miles");
        assertEquals(3,calls.size());
        for (int i=0;i<3;i++) {
            assertEquals("/api/v2/traffic-aware/"+(district?"macro":"road")+"-aware/"+names.get(i),calls.get(i).getPath());
            String params = district ? (i==1?"domain_code=a&domain_type=b":"district=a") : "roadclid=a";
            assertEquals(Set.of((params+"&from_time=c&to_time=d").split("&")),Set.of(calls.get(i).getQuery().split("&")));
        }
        calls.clear();
        fail = true;
        assertEquals(502,get(route,"reader").statusCode());
        assertEquals(2,calls.size());
    }
}
