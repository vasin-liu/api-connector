package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.*;
import java.net.*;
import java.net.http.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class YhbTest {
    private volatile String reply;

    @ParameterizedTest @ValueSource(strings={"v1.2","v2"})
    void user(String version) throws Exception {
        var json = new ObjectMapper();
        var calls = new CopyOnWriteArrayList<Headers>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/webservice/api/auth/getExteriorAuthUserInfo",exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestHeaders());
                if (!exchange.getRequestMethod().equals("POST") || exchange.getRequestURI().getQuery()!=null
                        || !new String(exchange.getRequestBody().readAllBytes(),UTF_8).equals("{}")) {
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
                .run("--server.port=0","--pilot.enabled=false","--yhb.enabled=true","--yhb.token=reader",
                        "--yhb.app-id=pass-demo","--yhb.app-secret=local-secret","--yhb.version="+version,
                        "--yhb.base=http://127.0.0.1:"+server.getAddress().getPort());
             var client = HttpClient.newHttpClient()) {
            String base = "http://127.0.0.1:"+app.getWebServer().getPort()+"/pygs/getExteriorAuthUser";
            assertEquals(401,post(client,base,"wrong").statusCode());
            assertEquals(400,post(client,base,"reader").statusCode());
            assertTrue(calls.isEmpty());
            String data = "{\"code\":\"demo-id\",\"userName\":\"demo\",\"extra\":\"hidden\"}";
            boolean signed = version.equals("v1.2");
            reply = "{\"code\":200,\"data\":"+(signed ? data : "{\"code\":200,\"msg\":\"ok\",\"data\":"+data+"}")+"}";
            var response = post(client,base+"?yhbToken=subject-a","reader");
            assertEquals(200,response.statusCode(),()->"calls="+calls.size());
            assertEquals("demo-id",json.readTree(response.body()).at("/data/code").asText());
            assertFalse(response.body().contains("hidden"));
            var headers = calls.getFirst();
            assertEquals("Bearer subject-a",headers.getFirst("Authorization"));
            assertEquals("pass-demo",headers.getFirst("x-yhb-passid"));
            assertNull(headers.getFirst("Cookie"));
            String stamp = headers.getFirst("x-yhb-timestamp");
            String nonce = headers.getFirst("x-yhb-nonce");
            assertEquals(signed ? 10 : 13,stamp.length());
            if (signed) {
                assertTrue(Integer.parseInt(nonce)>0 && Integer.parseInt(nonce)<99);
                byte[] digest = MessageDigest.getInstance("SHA-256").digest((stamp+"local-secret"+nonce+stamp).getBytes(UTF_8));
                assertEquals(HexFormat.of().withUpperCase().formatHex(digest),headers.getFirst("x-yhb-signature"));
            } else {
                assertTrue(nonce.matches("[0-9]{10}"));
                assertNull(headers.getFirst("x-yhb-signature"));
            }
            reply = "{\"code\":200,\"data\":{\"code\":403,\"msg\":\"denied\",\"data\":{}}}";
            assertEquals(502,post(client,base+"?yhbToken=subject-b","reader").statusCode());
            assertEquals("Bearer subject-b",calls.getLast().getFirst("Authorization"));
            reply = "{\"code\":200,\"data\":{\"userName\":\"subject-c\"}}";
            assertEquals(502,post(client,base+"?yhbToken=subject-c","reader").statusCode());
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
