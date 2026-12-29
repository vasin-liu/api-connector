package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;

import java.net.*;
import java.net.http.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class HikMoreBatchTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<HikReadBatchTest.Call> calls = new CopyOnWriteArrayList<>();
    private String base;
    private volatile String reply;
    private HttpServer server;
    private ServletWebServerApplicationContext context;

    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.add(new HikReadBatchTest.Call(exchange.getRequestMethod(),exchange.getRequestURI(),exchange.getRequestHeaders(),
                        exchange.getRequestBody().readAllBytes()));
                byte[] response = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,response.length);
                exchange.getResponseBody().write(response);
            }
        });
        server.start();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--hikmore.enabled=true","--hikmore.token=reader",
                     "--hikmore.app-key=local-key","--hikmore.app-secret=local-secret",
                     "--hikmore.base=http://127.0.0.1:"+server.getAddress().getPort());
        base = "http://127.0.0.1:"+context.getWebServer().getPort()+"/hikvision/";
    }

    @AfterAll
    void stop() {
        if (context != null) context.close();
        if (server != null) server.stop(0);
        client.close();
    }

    private HttpResponse<String> post(String path,String token,String body) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create(base+path))
                .timeout(java.time.Duration.ofSeconds(15)).header("Authorization","Bearer "+token)
                .header("X-Ca-Key","caller").header("X-Ca-Signature","caller");
        if (body.isEmpty()) builder.POST(HttpRequest.BodyPublishers.noBody());
        else builder.header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(body));
        return client.send(builder.build(),HttpResponse.BodyHandlers.ofString());
    }

    private static final String PATH = "publishTerminalScreenshot";
    private static final String URI_PATH = "/artemis/api/xpublish-web/v1/operationService/screenshot";
    private static final String BODY = """
            {"type":"idType","value":"screen-1","requestIp":"127.0.0.1"}
            """;

    private static String proxy(String location) {
        return "/ngx/proxy?i="+Base64.getEncoder().encodeToString(location.getBytes(UTF_8));
    }

    private void respond(String proxy) throws Exception {
        reply = json.writeValueAsString(Map.of("code","0","data",proxy));
    }

    @Test
    void signsOnceAndReturnsOnlyDecodedLocation() throws Exception {
        calls.clear();
        String location = "https://screen.invalid/photo?t=sample&v=a%2Bb";
        respond(proxy(location));
        assertEquals(401,post(PATH,"wrong",BODY).statusCode());
        assertEquals(400,post(PATH,"reader","{}").statusCode());
        assertTrue(calls.isEmpty());
        String injected = BODY.replace("{","{\"appSecret\":\"ignored\",");
        var result = post(PATH,"reader",injected);
        assertEquals(200,result.statusCode());
        assertEquals(location,json.readTree(result.body()).path("data").asText());
        assertEquals(1,calls.size());
        calls.getFirst().verify(URI_PATH,BODY);
    }

    @Test
    void failuresDoNotExposePartialDataOrRetry() throws Exception {
        calls.clear();
        reply = "{\"code\":\"1\",\"msg\":\"denied\",\"data\":\"private\"}";
        var failure = post(PATH,"reader",BODY);
        assertEquals("400",json.readTree(failure.body()).path("code").asText());
        assertFalse(failure.body().contains("private"));
        assertEquals(1,calls.size());
        for (String invalid : List.of("", "/ngx/proxy?i=!!!", "/ngx/proxy?i=eA==&i=eQ==",
                proxy("file:///sample"), proxy("https://user@screen.invalid/"),
                proxy("https://screen.invalid/local-secret"))) {
            calls.clear();
            respond(invalid);
            var result = post(PATH,"reader",BODY);
            assertEquals(502,result.statusCode());
            assertFalse(result.body().contains("local-secret"));
            assertEquals(1,calls.size());
        }
    }
}
