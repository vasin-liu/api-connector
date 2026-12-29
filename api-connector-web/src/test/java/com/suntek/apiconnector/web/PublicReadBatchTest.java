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
class PublicReadBatchTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    private volatile String captured;
    private volatile String method;
    private volatile String cookie;

    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestURI());
                captured = exchange.getRequestHeaders().getFirst("Authorization");
                method = exchange.getRequestMethod();
                cookie = exchange.getRequestHeaders().getFirst("Cookie");
                byte[] bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--publicreads.enabled=true","--publicreads.token=reader",
                        "--publicreads.base=http://127.0.0.1:" + server.getAddress().getPort());
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/publicService/";
    }

    @AfterAll
    void stop() {
        if (context != null) context.close();
        if (server != null) server.stop(0);
        client.close();
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base + path))
                .header("Cookie","ignored=1").header("Authorization","Bearer "+token).timeout(Duration.ofSeconds(10)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @BeforeEach
    void clearCalls() {
        calls.clear();
    }

    @Test
    void existenceQueryKeepsDynamicBooleanKeys() throws Exception {
        verifyRead("isExistUser", "userCodes=a%2Bb", "codes=a%2Bb",
                "{\"a+b\":true,\"other\":false}", "{\"a+b\":true,\"other\":false}",
                "{\"a+b\":\"unexpected\"}");
    }

    @Test
    void identityQueryProjectsOnlyUserFields() throws Exception {
        verifyRead("getUserInfoByIdCard", "idCard=sample", "idCard=sample",
                """
                [{"UserCode":"a","UserName":"b","DeptCode":"c","DeptName":"d","Telephone":"e","IdCard":"f","Unknown":"private"}]
                """,
                """
                [{"userCode":"a","userName":"b","deptCode":"c","deptName":"d","telephone":"e","idCard":"f"}]
                """,
                "[{\"UserCode\":{\"nested\":\"private\"}}]");
    }

    private void verifyRead(String path, String input, String query, String data,
                            String expected, String invalid) throws Exception {
        String uri = path+"?"+input+"&ignored=true";
        reply = "{\"OpCode\":0,\"Data\":"+data+"}";
        assertEquals(401,get(uri,"wrong").statusCode());
        assertEquals(400,get(path,"reader").statusCode());
        assertTrue(calls.isEmpty());

        var result = get(uri,"reader");
        assertEquals(200,result.statusCode());
        assertEquals(1,calls.size());
        assertEquals("/sysmanager/inner/sysUser/"+path,calls.getFirst().getPath());
        assertEquals(query,calls.getFirst().getRawQuery());
        assertEquals("GET",method);
        assertNull(captured);
        assertNull(cookie);
        var success = json.readTree(result.body());
        assertEquals("200",success.path("code").asText());
        assertEquals(json.readTree(expected),success.path("data"));

        reply = "{\"OpCode\":9,\"OpDesc\":\"denied\",\"Data\":"+data+"}";
        var error = json.readTree(get(uri,"reader").body());
        assertEquals("400",error.path("code").asText());
        assertEquals("denied",error.path("message").asText());
        assertFalse(error.has("data"));
        assertEquals(2,calls.size());

        reply = "{\"OpCode\":0,\"Data\":"+invalid+"}";
        assertEquals(502,get(uri,"reader").statusCode());
        assertEquals(3,calls.size());
        reply = "{}";
        assertEquals(502,get(uri,"reader").statusCode());
        assertEquals(4,calls.size());
    }
}
