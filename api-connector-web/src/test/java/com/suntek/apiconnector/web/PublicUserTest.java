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

class PublicUserTest {
    private volatile String reply;

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"insert","update"})
    void write(String mode) throws Exception {
        var json = new ObjectMapper();
        var calls = new CopyOnWriteArrayList<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/sysmanager/api/sysUser/",exchange -> {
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
            String url = base+(mode.equals("insert") ? "addNewSysManageUser" : "updateSysManageUserInfo");
            var input = json.createObjectNode().put("userCode","fixture").put("password","local-value")
                    .put("updateTime",0).put("unmapped","hidden");
            input.putArray("orgCodeList").add("demo");
            var request = HttpRequest.newBuilder(URI.create(url)).header("Content-Type","application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(input.toString()));
            var handler = HttpResponse.BodyHandlers.ofString();
            assertEquals(401,client.send(request.build(),handler).statusCode());
            var valid = request.header("Authorization","Bearer reader").build();
            assertTrue(calls.isEmpty());
            reply = "{\"StatusCode\":\"200\",\"OpCode\":0}";
            assertTrue(json.readTree(client.send(valid,handler).body()).required("data").booleanValue());
            String prefix = "POST /sysmanager/api/sysUser/"+mode+" ";
            assertTrue(calls.getFirst().startsWith(prefix));
            var payload = json.readTree(calls.getFirst().substring(prefix.length()));
            assertEquals(99,payload.required("UserLevel").intValue());
            assertEquals("false",payload.required("IsHashed").toString());
            assertEquals("fixture",payload.required("UserCode").asText());
            assertEquals("local-value",payload.required("Password").asText());
            assertEquals("1970-01-01 08:00:00",payload.required("UpdateTime").asText());
            assertEquals("demo",payload.at("/orgCodeList/0").asText());
            assertFalse(payload.has("Unmapped"));
            reply = "{\"StatusCode\":\"200\",\"OpCode\":1,\"OpDesc\":\"local-value\"}";
            var denied = client.send(valid,handler);
            assertEquals("false",json.readTree(denied.body()).required("data").toString());
            assertFalse(denied.body().contains("local-value"));
            reply = "invalid";
            assertEquals(502,client.send(valid,handler).statusCode());
            assertEquals(3,calls.size());
        } finally {
            server.stop(0);
        }
    }
}
