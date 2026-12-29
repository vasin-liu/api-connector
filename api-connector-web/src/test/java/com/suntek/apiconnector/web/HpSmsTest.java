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

class HpSmsTest {
    private volatile String reply;

    @org.junit.jupiter.api.Test
    void sendOnce() throws Exception {
        var json = new ObjectMapper();
        var calls = new CopyOnWriteArrayList<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/emp/send",exchange -> {
            try (exchange) {
                calls.add(new String(exchange.getRequestBody().readAllBytes(),UTF_8));
                if (!exchange.getRequestMethod().equals("POST") || exchange.getRequestURI().getQuery()!=null
                        || !"application/x-www-form-urlencoded".equals(exchange.getRequestHeaders().getFirst("Content-Type"))) {
                    exchange.sendResponseHeaders(400,-1);
                    return;
                }
                var bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        try (var app = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--hpgovsms.enabled=true","--hpgovsms.token=reader",
                        "--hpgovsms.app-id=pass-demo","--hpgovsms.app-secret=local&secret",
                        "--hpgovsms.base=http://127.0.0.1:"+server.getAddress().getPort());
             var client = HttpClient.newHttpClient()) {
            String base = "http://127.0.0.1:"+app.getWebServer().getPort()+"/hpgovsms/sendSMS";
            assertEquals(401,post(client,base,"wrong").statusCode());
            assertEquals(400,post(client,base,"reader").statusCode());
            assertTrue(calls.isEmpty());
            String url = base+"?phoneNo=demo&content=%E6%B5%8B%20%2B%26&pass=bad";
            reply = "{\"status\":\"0\"}";
            assertTrue(json.readTree(post(client,url,"reader").body()).required("data").booleanValue());
            assertEquals(List.of("mobile=demo&content=%E6%B5%8B%20%2B%26&extno=0&cid=pass-demo&pass=local%26secret"),calls);
            reply = "{\"status\":1}";
            assertEquals("false",json.readTree(post(client,url,"reader").body()).required("data").toString());
            reply = "{}";
            assertEquals(502,post(client,url,"reader").statusCode());
            assertEquals(3,calls.size());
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
