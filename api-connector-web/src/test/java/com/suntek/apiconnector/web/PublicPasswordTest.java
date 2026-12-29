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

class PublicPasswordTest {
    private volatile String reply;

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"modify","reset"})
    void write(String mode) throws Exception {
        var json = new ObjectMapper();
        var calls = new CopyOnWriteArrayList<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/sysmanager/inner/sysUser/",exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestMethod()+" "+exchange.getRequestURI()+" "+new String(exchange.getRequestBody().readAllBytes(),UTF_8));
                var bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        try (var app = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--public"+mode+".enabled=true","--public"+mode+".token=reader",

                        "--public"+mode+".base=http://127.0.0.1:"+server.getAddress().getPort());
             var client = HttpClient.newHttpClient()) {
            String base = "http://127.0.0.1:"+app.getWebServer().getPort()+"/publicService/";
            String url = base+mode+"Password";
            boolean modify = mode.equals("modify");
            var query = "?userCode=demo&newPassword=new%26pass&isHashed=true&oldPassword=old";
            assertEquals(401,post(client,url+query,"wrong").statusCode());
            assertEquals(400,post(client,url,"reader").statusCode());
            assertEquals(400,post(client,url+query.replace("true","invalid"),"reader").statusCode());
            reply = "{\"StatusCode\":\"200\",\"OpCode\":0}";
            assertTrue(json.readTree(post(client,url+query,"reader").body()).required("data").booleanValue());
            var expected = json.createObjectNode().put("UserCode","demo").put("Password","new&pass").put("IsHashed","true");
            if (modify) expected.put("OldPassword","old");
            assertEquals(List.of("POST /sysmanager/inner/sysUser/"+mode+"Password "+expected),calls);
            reply = "{\"StatusCode\":200,\"OpCode\":2,\"OpDesc\":\"new&pass\"}";
            var failed = post(client,url+query,"reader");
            assertFalse(failed.body().contains("new&pass"));
            assertEquals("false",json.readTree(failed.body()).required("data").toString());
            reply = "invalid";
            assertEquals(502,post(client,url+query,"reader").statusCode());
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
