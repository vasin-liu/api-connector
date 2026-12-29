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
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

import static com.suntek.apiconnector.web.OperationRegistry.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class SessionWebTest {
    static final String PATH = "/jiushi/getTrackList";
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final AtomicInteger logins = new AtomicInteger();
    private final AtomicInteger queries = new AtomicInteger();
    private final AtomicInteger status = new AtomicInteger(200);
    private final AtomicInteger ttl = new AtomicInteger(60);
    private final List<String> failures = new CopyOnWriteArrayList<>();
    private volatile String base;

    static class Sites {
        @Bean @Primary
        Catalog sites(ObjectMapper json) throws Exception {
            var original = new WebApplication().catalog(json);
            var op = original.operations().stream().filter(o -> o.path().equals(PATH)).findFirst().orElseThrow();
            return new Catalog(Map.of(op.instance(),original.instances().get(op.instance()),
                    "other",new Instance("other",original.instances().get(op.instance()).profile())),List.of(op,
                    new Operation("/other","other",op.id(),op.protocol(),op.parameters(),
                            op.projection(),op.method(),op.response())));
        }
    }

    private HttpResponse<String> call(String path, String bearer) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base + path))
                .timeout(Duration.ofSeconds(20)).header("Authorization","Bearer " + bearer)
                .header("Cookie","sid=forged").header("token","forged")
                .header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString("""
                        {"imei":"vehicle","beginTime":"from","endTime":"to","appKey":"bad"}
                        """)).build(),HttpResponse.BodyHandlers.ofString());
    }

    private void simulate(com.sun.net.httpserver.HttpExchange e) throws java.io.IOException {
        try (e) {
            var headers = e.getRequestHeaders();
            var body = json.readTree(e.getRequestBody());
            String path = e.getRequestURI().getPath();
            String site = path.startsWith("/a/") ? "a" : "b";
            if (headers.containsKey("Authorization") || headers.containsKey("X-Internal-Call")) failures.add("private headers");
            int code = 200;
            String response;
            if (path.endsWith("/login")) {
                int generation = logins.incrementAndGet();
                if (headers.containsKey("Cookie") || headers.containsKey("token") || body.size()!=2
                        || !body.path("appId").asText().equals(site) || !body.path("appKey").asText().equals("key-"+site))
                    failures.add("login input");
                String value = site + "-" + generation;
                e.getResponseHeaders().add("Set-Cookie","sid=" + value + "; Path=/" + site + "/; HttpOnly");
                response = """
                        {"success":true,"data":{"token":"token-%s","expiresAfter":%d}}
                        """.formatted(value,ttl.get());
            } else {
                queries.incrementAndGet();
                String token = headers.getFirst("token");
                String cookie = headers.getFirst("Cookie");
                if (token == null || !token.startsWith("token-"+site+"-") || cookie == null
                        || !cookie.contains("sid=" + token.substring(6))) failures.add("session mismatch");
                if (!body.equals(json.readTree("""
                        {"imei":"vehicle","startTime":"from","endTime":"to"}
                        """))) failures.add("query body");
                code = status.get();
                if (code == 418) {
                    status.set(200);
                    code = 401;
                }
                response = code == 202 ? "{\"success\":false,\"message\":\"private\"}" : """
                        {"success":true,"data":[{"imei":"vehicle","lat":1,"ignored":1}]}
                        """;
                if (code == 202) code = 200;
            }
            byte[] bytes = response.getBytes(UTF_8);
            e.getResponseHeaders().set("Content-Type","application/json");
            e.sendResponseHeaders(code,bytes.length);
            e.getResponseBody().write(bytes);
        }
    }

    @Test
    void lifecycle() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",this::simulate);
        server.start();
        var url = "http://127.0.0.1:" + server.getAddress().getPort();
        try (client; var pool = Executors.newVirtualThreadPerTaskExecutor();
             var ctx = new SpringApplicationBuilder(WebApplication.class,Sites.class)
                .run("--server.port=0","--jiushi.enabled=true","--jiushi.base="+url,"--jiushi.timeout-ms=10000",
                     "--jiushi.token=first","--jiushi.app-id=a","--jiushi.app-key=key-a",
                     "--jiushi.login-path=/a/login","--jiushi.track-path=/a/query",
                     "--other.base="+url,"--other.timeout-ms=10000","--other.token=second",
                     "--other.app-id=b","--other.app-key=key-b","--other.login-path=/b/login","--other.track-path=/b/query")) {
            base = "http://127.0.0.1:" + ((ServletWebServerApplicationContext)ctx).getWebServer().getPort();
            assertEquals(401,call(PATH,"second").statusCode());
            assertEquals(0,logins.get());
            List<Future<HttpResponse<String>>> callers = new ArrayList<>();
            for (int i=0;i<5;i++) callers.add(pool.submit(() -> call(PATH,"first")));
            for (var caller : callers) {
                var response = caller.get();
                assertEquals(200,response.statusCode(),"logins="+logins+" queries="+queries+" errors="+failures);
                assertEquals(json.readTree("[{\"imei\":\"vehicle\",\"lat\":1}]"),json.readTree(response.body()).get("data"));
            }
            assertEquals(1,logins.get());
            assertEquals(5,queries.get());
            ttl.set(1);
            assertEquals(200,call("/other","second").statusCode());
            assertEquals(2,logins.get());
            Thread.sleep(1150);
            ttl.set(60);
            assertEquals(200,call("/other","second").statusCode());
            assertEquals(3,logins.get());
            status.set(418);
            assertEquals(200,call(PATH,"first").statusCode());
            assertEquals(4,logins.get());
            assertEquals(9,queries.get());
            status.set(202);
            var error = json.readTree(call(PATH,"first").body());
            assertEquals("500",error.path("code").asText());
            assertEquals("服务错误",error.path("message").asText());
            assertFalse(error.has("data"));
            status.set(503);
            assertEquals(502,call(PATH,"first").statusCode());
            assertEquals(11,queries.get());
            status.set(401);
            assertEquals(502,call(PATH,"first").statusCode());
            assertEquals(13,queries.get());
            assertEquals(5,logins.get());
            status.set(200);
            ttl.set(0);
            assertEquals(502,call(PATH,"first").statusCode());
            assertEquals(502,call(PATH,"first").statusCode());
            assertEquals(6,logins.get(), "invalid lifetime must trigger login cooldown");
            assertEquals(13,queries.get());
            assertEquals(List.of(),failures);
        } finally {
            server.stop(0);
        }
    }
}
