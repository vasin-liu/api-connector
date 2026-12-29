package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.net.*;
import java.net.http.*;
import java.util.*;
import java.util.concurrent.atomic.*;

import static com.suntek.apiconnector.web.OperationRegistry.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class PostMappingTest {
    static class Fixtures {
        @Bean @Primary
        Catalog extended(ObjectMapper mapper) throws Exception {
            var base = new WebApplication().catalog(mapper);
            var ops = new ArrayList<>(base.operations());
            ops.add(mapper.readValue("""
                {"method":"POST","path":"/test/{key}","id":"test.mixed","protocol":"/mixed.yaml",
                 "instance":"UNIFY_SIGNAL_SERVICE","parameters":[
                   {"source":"PATH","name":"key","variable":"segment"},
                   {"source":"QUERY","name":"q","variable":"search"},
                   {"source":"HEADER","name":"X-Input","variable":"trace"},
                   {"source":"BODY","name":"/nested","variable":"payload"}],
                 "response":{"status":"/meta/code","success":[true],"message":"/meta/msg","data":"/list"},
                 "projection":true}
                """, Operation.class));
            return new Catalog(base.instances(), ops);
        }
    }

    private final ObjectMapper json = new ObjectMapper();
    private String base;
    private final HttpClient client = HttpClient.newHttpClient();

    private HttpResponse<String> post(String path, String body, String token) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base + path))
                .header("Authorization","Bearer " + token).header("Content-Type","application/json")
                .header("X-Input","a+b").POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void mappings() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        record Call(String method, URI target, com.sun.net.httpserver.Headers headers, String body) {}
        var calls = new java.util.concurrent.CopyOnWriteArrayList<Call>();
        var reply = new AtomicReference<String>();
        server.createContext("/", e -> {
            try (e) {
                calls.add(new Call(e.getRequestMethod(), e.getRequestURI(), e.getRequestHeaders(),
                        new String(e.getRequestBody().readAllBytes(), UTF_8)));
                byte[] bytes = reply.get().getBytes(UTF_8);
                e.sendResponseHeaders(200, bytes.length);
                e.getResponseBody().write(bytes);
            }
        });
        server.start();
        try (client; var ctx = new SpringApplicationBuilder(WebApplication.class, Fixtures.class)
                .run("--server.port=0","--pilot.enabled=false","--fangwei.enabled=true",
                     "--fangwei.token=signal","--fangwei.base=http://127.0.0.1:" + server.getAddress().getPort())) {
            base = "http://127.0.0.1:" + ((ServletWebServerApplicationContext)ctx).getWebServer().getPort();
            String path = "/unify/signal/scheduleList";
            String input = """
                    {"siteCode":"测试","ak":"ignored","dayTime":"12"}
                    """;
            assertEquals(401, post(path,input,"other").statusCode());
            for (String bad : List.of("{","{}","[]","{}{}","{\"siteCode\":1}")) {
                assertEquals(400,post(path,bad,"signal").statusCode());
            }
            assertTrue(calls.isEmpty());
            reply.set("""
                    {"code":"200","obj":[{"siteCode":"wrong","scheduleName":"A","extra":1}]}
                    """);
            var response = post(path,input,"signal");
            assertEquals(200,response.statusCode());
            var data = json.readTree(response.body());
            assertEquals("处理成功",data.path("message").asText());
            assertEquals("测试",data.at("/data/0/siteCode").asText());
            assertFalse(data.at("/data/0").has("extra"));
            var first = calls.getFirst();
            assertEquals("POST",first.method());
            assertEquals("/utcs/basscheduleinfo/getschedulelist",first.target().toString());
            assertEquals(json.readTree("{\"siteCode\":\"测试\",\"dayTime\":\"12\"}"),json.readTree(first.body()));
            assertNull(first.headers().getFirst("Authorization"));
            assertNull(first.headers().getFirst("X-Internal-Call"));
            assertTrue(first.headers().getFirst("Content-Type").startsWith("application/json"));
            reply.set("""
                    {"code":401,"msg":"拒绝","data":[{"siteCode":"original"}]}
                    """);
            var error = json.readTree(post(path,input,"signal").body());
            assertEquals("400",error.path("code").asText());
            assertEquals("拒绝",error.path("message").asText());
            assertEquals("original",error.at("/data/0/siteCode").asText());
            reply.set("""
                    {"meta":{"code":true,"msg":"ok"},"list":[1]}
                    """);
            String payload = "{\"items\":[1,true,{\"name\":\"中文\"}]}";
            var mixed = post("/test/a%20b?q=%2B", "{\"nested\":" + payload + "}", "signal");
            assertEquals(200,mixed.statusCode());
            assertEquals(1,json.readTree(mixed.body()).at("/data/0").asInt());
            assertEquals(3,calls.size());
            assertEquals("/items/a%20b?q=%2B",calls.getLast().target().toString());
            assertEquals("a+b",calls.getLast().headers().getFirst("X-Trace"));
            assertEquals(json.readTree(payload),json.readTree(calls.getLast().body()));
        } finally {
            server.stop(0);
        }
    }
}
