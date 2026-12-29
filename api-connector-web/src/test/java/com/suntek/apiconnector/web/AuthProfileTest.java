package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.StandardEnvironment;

import java.net.*;
import java.net.http.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class AuthProfileTest {
    static class Fixtures {
        @Bean @Primary
        OperationRegistry.Catalog fleet(ObjectMapper mapper) throws Exception {
            return WebApplication.loadCatalog(mapper, "/fleet.json", "/fleet-profiles.json");
        }
    }

    @Test
    void rejectsUnknownMissingAndMismatchedProfiles() throws Exception {
        var mapper = new ObjectMapper();
        assertThrows(IllegalArgumentException.class, () ->
                WebApplication.loadCatalog(mapper, "/fleet.json", "/auth-profiles.json"));
        var app = new WebApplication().catalog(mapper);
        var fleet = new Fixtures().fleet(mapper);
        var profile = fleet.instances().get("site").profile();
        var env = new StandardEnvironment();
        env.getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource("fixture",Map.of(
                "missing-fixture.auth-uri","/login", "missing-fixture.read-uri","/read",
                "missing-fixture.account","sample")));
        var missing = assertThrows(IllegalStateException.class, () ->
                new AuthBinding(profile, env, "missing-fixture.", "caller"));
        assertTrue(missing.getMessage().contains("missing-fixture.password"));
        assertThrows(IllegalArgumentException.class, () ->
                ProtocolCheck.verify(fleet.operations().getFirst(), app.instances().get("JIUSHIWULIAN"), mapper));
        var signed = app.operations().stream().filter(op -> op.instance().equals("HIKVISION_PARK")).findFirst().orElseThrow();
        assertThrows(IllegalArgumentException.class, () -> ProtocolCheck.verify(signed, app.instances().get("BAIDU_MAP"), mapper));
        assertThrows(IllegalArgumentException.class, () -> new AuthProfile(null,Set.of("Cookie"),null,null));
    }

    @Test
    void configurationOnlySessionVariant() throws Exception {
        var json = new ObjectMapper();
        var logins = new AtomicInteger();
        var queries = new CopyOnWriteArrayList<String>();
        var bodies = new CopyOnWriteArrayList<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                bodies.add(new String(exchange.getRequestBody().readAllBytes(), UTF_8));
                int status = 200;
                String text;
                if (exchange.getRequestURI().getPath().equals("/login")) {
                    text = """
                            {"success":true,"auth":{"lifetime":120,"bearer":"session-%d"}}
                            """.formatted(logins.incrementAndGet());
                } else {
                    queries.add(exchange.getRequestHeaders().getFirst("X-Fleet"));
                    if (queries.size() == 1) status = 403;
                    if (queries.size() == 3) status = 401;
                    text = """
                            {"code":"OK","text":"done","rows":[{"id":7}]}
                            """;
                }
                byte[] bytes = text.getBytes(UTF_8);
                exchange.getResponseHeaders().set("Content-Type","application/json");
                exchange.sendResponseHeaders(status,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        try (var client = HttpClient.newHttpClient();
             var context = new SpringApplicationBuilder(WebApplication.class,Fixtures.class)
                .run("--server.port=0","--fleet.base=http://127.0.0.1:" + server.getAddress().getPort(),
                     "--fleet.account=sample","--fleet.password=pass-test","--fleet.timeout-ms=10000",
                     "--fleet.token=caller","--fleet.auth-uri=/login","--fleet.read-uri=/lookup")) {
            int port = ((ServletWebServerApplicationContext) context).getWebServer().getPort();
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/vehicles"))
                    .header("Authorization","Bearer caller").header("Content-Type","application/json")
                    .header("X-Fleet","forged")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"vehicle\":\"v\"}")).build();
            var ok = client.send(request,HttpResponse.BodyHandlers.ofString());
            assertEquals(200,ok.statusCode());
            assertEquals(7,json.readTree(ok.body()).at("/data/0/id").asInt());
            assertEquals(502,client.send(request,HttpResponse.BodyHandlers.ofString()).statusCode());
            assertEquals(2,logins.get());
            assertEquals(List.of("session-1","session-2","session-2"),queries);
            assertEquals(json.readTree("{\"user\":\"sample\",\"password\":\"pass-test\"}"),json.readTree(bodies.getFirst()));
            assertEquals(json.readTree("{\"vehicle\":\"v\"}"),json.readTree(bodies.get(1)));
        } finally {
            server.stop(0);
        }
    }
}
