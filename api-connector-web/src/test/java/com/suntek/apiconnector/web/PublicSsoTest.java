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

class PublicSsoTest {
    private volatile String reply;

    @org.junit.jupiter.api.Test
    void lookups() throws Exception {
        var json = new ObjectMapper();
        var calls = new CopyOnWriteArrayList<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/sso/",exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestMethod()+" "+exchange.getRequestURI()+" "+new String(exchange.getRequestBody().readAllBytes(),UTF_8));
                var bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        try (var app = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--publicsso.enabled=true","--publicsso.token=reader",

                        "--publicsso.base=http://127.0.0.1:"+server.getAddress().getPort());
             var client = HttpClient.newHttpClient()) {
            String base = "http://127.0.0.1:"+app.getWebServer().getPort()+"/publicService/";
            String url = base+"validateSsoToken";
            assertEquals(401,post(client,url,"wrong").statusCode());
            assertEquals(400,post(client,url,"reader").statusCode());
            reply = "{\"OpCode\":1,\"OpDesc\":\"expired\"}";
            var data = json.readTree(post(client,url+"?token=subject-a","reader").body()).required("data");
            assertEquals(1,data.required("code").asInt());
            assertEquals("expired",data.required("message").asText());
            var get = HttpRequest.newBuilder(URI.create(base+"getSsoUserIdByToken?token=b%26%2B"))
                    .header("Authorization","Bearer reader").GET().build();
            assertEquals(401,client.send(HttpRequest.newBuilder(get.uri()).build(),HttpResponse.BodyHandlers.ofString()).statusCode());
            reply = "{\"Data\":\"example\",\"extra\":\"hidden\"}";
            var user = client.send(get,HttpResponse.BodyHandlers.ofString());
            assertEquals("{\"userId\":\"example\"}",json.readTree(user.body()).required("data").toString());
            assertEquals(List.of("POST /sso/validateToken {\"token\":\"subject-a\"}",
                    "GET /sso/getUserInfo?x_auth_token=b%26%2B "),calls);
            reply = "{\"Data\":\"b&+\"}";
            assertEquals(502,client.send(get,HttpResponse.BodyHandlers.ofString()).statusCode());
            reply = "{}";
            assertEquals(502,post(client,url+"?token=subject-c","reader").statusCode());
            assertEquals(4,calls.size());
        } finally {
            server.stop(0);
        }
    }

    private HttpResponse<String> post(HttpClient client,String url,String reader) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(url)).header("Authorization","Bearer "+reader)
                .header("Cookie","ignored=1").POST(HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
