package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.*;
import java.net.*;
import java.net.http.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class IdpsUserTest {
    private volatile String reply;

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"/idps/currentUserInfo","/traffic-brain/user/currentUserInfo"})
    void lookups(String path) throws Exception {
        var json = new ObjectMapper();
        var calls = new CopyOnWriteArrayList<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/brain-auth/check/",exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestMethod()+" "+exchange.getRequestURI()+" "+new String(exchange.getRequestBody().readAllBytes(),UTF_8));
                var bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        try (var app = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--idpsuser.enabled=true","--idpsuser.token=reader",

                        "--idpsuser.base=http://127.0.0.1:"+server.getAddress().getPort());
             var client = HttpClient.newHttpClient()) {
            String base = "http://127.0.0.1:"+app.getWebServer().getPort()+"";
            var uri = URI.create(base+path+"?token=test%26subject");
            var request = HttpRequest.newBuilder(uri).header("Authorization","Bearer reader").build();
            var handler = HttpResponse.BodyHandlers.ofString();
            assertEquals(401,client.send(HttpRequest.newBuilder(uri).build(),handler).statusCode());
            assertTrue(calls.isEmpty());
            reply = "{\"success\":true,\"msg\":\"ok\",\"obj\":{\"id\":\"example\"}}";
            assertEquals("example",json.readTree(client.send(request,handler).body()).at("/data/id").asText());
            assertEquals(List.of("POST /brain-auth/check/getUserInfo?token=test%26subject null"),calls);
            reply = "{\"success\":false,\"msg\":\"expired\"}";
            assertEquals("400",json.readTree(client.send(request,handler).body()).path("code").asText());
            for (String bad : List.of("{\"token\":\"secret\"}","{\"id\":\"test&subject\"}")) {
                reply = "{\"success\":true,\"obj\":"+bad+"}";
                assertEquals(502,client.send(request,handler).statusCode());
            }
            assertEquals(4,calls.size());
        } finally {
            server.stop(0);
        }
    }
}
