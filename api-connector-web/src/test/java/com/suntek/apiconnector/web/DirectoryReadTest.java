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
class DirectoryReadTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private volatile com.sun.net.httpserver.Headers captured;
    private volatile String method, payload;
    private HttpServer stub;
    private ServletWebServerApplicationContext app;
    private String url;

    private volatile int grants;
    private volatile boolean reject;
    private volatile String loginHeader, loginBody, contentType;
    @BeforeAll void start() throws Exception {
        stub = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        stub.createContext("/", exchange -> {
            try (exchange) {
                if (exchange.getRequestURI().getPath().equals("/sso")) {
                    grants++;
                    loginHeader = exchange.getRequestHeaders().getFirst("Authorization");
                    contentType = exchange.getRequestHeaders().getFirst("Content-Type");
                    loginBody = new String(exchange.getRequestBody().readAllBytes(),UTF_8);
                    byte[] token = (reject ? "{\"error\":\"demo-secret\"}" :
                            "{\"access_token\":\"local-session\",\"expires_in\":1800}").getBytes(UTF_8);
                    exchange.sendResponseHeaders(200,token.length);
                    exchange.getResponseBody().write(token);
                    return;
                }
                calls.add(exchange.getRequestURI());
                captured = exchange.getRequestHeaders();
                method = exchange.getRequestMethod();
                payload = new String(exchange.getRequestBody().readAllBytes(),UTF_8);
                byte[] bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        stub.start();
        app = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
            .run("--server.port=0","--pilot.enabled=false","--directory.enabled=true","--directory.token=reader",
                 "--directory.client-id=sample","--directory.client-secret=demo-secret","--directory.login-path=/sso","--directory.data-path=/directory","--directory.base=http://127.0.0.1:"+stub.getAddress().getPort());
        url = "http://127.0.0.1:"+app.getWebServer().getPort()+"/gz/unifyUSser/";
    }

    @AfterAll void stop() {
        if (app != null) app.close();
        if (stub != null) stub.stop(0);
        client.close();
    }

    private HttpResponse<String> post(String name, String token, String body) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(url+name))
            .timeout(Duration.ofSeconds(15)).header("Content-Type","application/json")
            .header("Authorization","Bearer "+token).POST(HttpRequest.BodyPublishers.ofString(body)).build(),
            HttpResponse.BodyHandlers.ofString());
    }

    @TestFactory List<DynamicTest> queries() {
        return List.of("getDeptList organizationInfo org_id","getDeptIncList updatedOrganization org_id",
                "getUserList userInfo user_id","getIncUserList updatedUser user_id").stream().map(line ->
            DynamicTest.dynamicTest(line,() -> {
                var parts = line.split(" ");
                var name = parts[0];
                int previous = grants;
                calls.clear();
                assertEquals(401,post(name,"bad","{}").statusCode());
                assertEquals(previous,grants);
                assertTrue(calls.isEmpty());
                if (previous == 0) {
                    reject = true;
                    var denied = post(name,"reader","{}");
                    assertEquals(502,denied.statusCode());
                    assertFalse(denied.body().contains("demo-secret"));
                    assertTrue(calls.isEmpty());
                    reject = false;
                    Thread.sleep(Duration.ofMillis(5100));
                }
                String input = switch(name) {
                    case "getDeptList" -> "{\"updated_seq\":{\"gt\":9,\"drop\":1}}";
                    case "getUserList" -> "{\"org\":{\"is_all\":true,\"drop\":1}}";
                    default -> "{\"after\":9,\"limit\":40,\"drop\":1}";
                };
                reply = "{\"success\":true,\"payload\":{\"data\":[{\""+parts[2]+"\":\"a\",\"unknown\":1}],\"meta\":{\"total\":12}}}";
                var response = post(name,"reader",input);
                assertEquals(200,response.statusCode(),response.body());
                assertEquals(1,calls.size());
                assertEquals("/directory/query/3-umt-mysql/3rdp."+parts[1],calls.getFirst().toString());
                assertEquals("POST",method);
                assertEquals("Basic "+Base64.getEncoder().encodeToString("sample:demo-secret".getBytes(UTF_8)),loginHeader);
                assertEquals("",loginBody);
                assertEquals("application/x-www-form-urlencoded",contentType);
                assertEquals("Bearer local-session",captured.getFirst("Authorization"));
                assertEquals(json.readTree(input.replace(",\"drop\":1","")),json.readTree(payload));
                var data = json.readTree(response.body()).path("data");
                assertEquals(12,data.path("total").intValue());
                assertEquals("a",data.at("/list/0").path(parts[2]).asText());
                assertFalse(response.body().contains("unknown"));
                int before = grants;
                reply = "{\"success\":false,\"code\":\"E11\",\"message\":\"denied\"}";
                assertEquals("E11",json.readTree(post(name,"reader","{}").body()).path("code").asText());
                assertEquals(before,grants);
                assertEquals(2,calls.size());
                reply = "{\"success\":false,\"code\":\"E12\",\"message\":\"local-session\"}";
                var echoed = post(name,"reader","{}");
                assertEquals(502,echoed.statusCode());
                assertFalse(echoed.body().contains("local-session"));
                assertEquals(3,calls.size());
            })).toList();
    }
}
