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
class HikWriteBatchTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<HikReadBatchTest.Call> calls = new CopyOnWriteArrayList<>();
    private String base;
    private volatile String reply;
    private volatile boolean delay;
    private final java.util.concurrent.ExecutorService workers = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor();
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
                if (delay) {
                    try { Thread.sleep(3000); }
                    catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); return; }
                }
                exchange.sendResponseHeaders(200,response.length);
                exchange.getResponseBody().write(response);
            }
        });
        server.setExecutor(workers);
        server.start();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--hiksubscribe.enabled=true","--hiksubscribe.token=subscribe",
                     "--hiksubscribe.app-key=local-key","--hiksubscribe.app-secret=local-secret",
                     "--hiksubscribe.event-dest=https://receiver.invalid/events","--hiksubscribe.timeout-ms=1800",
                     "--hiksubscribe.base=http://127.0.0.1:"+server.getAddress().getPort(),
                     "--hikunsubscribe.enabled=true","--hikunsubscribe.token=cancel","--hikunsubscribe.timeout-ms=1800",
                     "--hikunsubscribe.app-key=local-key","--hikunsubscribe.app-secret=local-secret",
                     "--hikunsubscribe.base=http://127.0.0.1:"+server.getAddress().getPort());
        base = "http://127.0.0.1:"+context.getWebServer().getPort()+"/hikvision/eventService/";
    }

    @AfterAll
    void stop() {
        if (context != null) context.close();
        if (server != null) server.stop(0);
        workers.shutdownNow();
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

    @TestFactory
    List<DynamicTest> writes() {
        return List.of("eventSubscriptionByEventTypes","eventUnSubscriptionByEventTypes").stream()
                .map(path -> DynamicTest.dynamicTest(path,() -> {
                    boolean add = path.equals("eventSubscriptionByEventTypes");
                    String token = add ? "subscribe" : "cancel";
                    String raw = """
                            {"eventTypes":[7,11],"eventDest":"https://receiver.invalid/events","eventLvl":[1,2],"appSecret":"ignored"}
                            """;
                    String expected = add ? """
                            {"eventTypes":[7,11],"eventDest":"https://receiver.invalid/events","eventLvl":[1,2],"subType":0}
                            """ : "{\"eventTypes\":[7,11]}";
                    calls.clear();
                    reply = "{\"code\":\"0\",\"data\":false}";
                    assertEquals(401,post(path,add ? "cancel" : "subscribe",raw).statusCode());
                    assertEquals(400,post(path,token,raw.replace("[7,11]","[]")).statusCode());
                    assertEquals(400,post(path,token,raw.replace("[7,11]","[{}]")).statusCode());
                    if (add) {
                        assertEquals(400,post(path,token,raw.replace("receiver.","different.")).statusCode());
                        assertEquals(400,post(path,token,raw.replace("[1,2]","[4]")).statusCode());
                    }
                    assertTrue(calls.isEmpty());
                    var success = post(path,token,raw);
                    assertEquals(200,success.statusCode(),success.body());
                    var result = json.readTree(success.body());
                    assertEquals("200",result.path("code").asText());
                    assertEquals(json.getNodeFactory().booleanNode(true),result.path("data"));
                    assertEquals(1,calls.size());
                    String uri = "/artemis/api/eventService/v1/"+path;
                    String nonce = calls.getFirst().verify(uri,expected);
                    reply = "{\"code\":1,\"msg\":\"private\",\"data\":true}";
                    var failure = post(path,token,raw);
                    result = json.readTree(failure.body());
                    assertEquals("500",result.path("code").asText());
                    assertEquals("服务错误",result.path("message").asText());
                    assertEquals(json.getNodeFactory().booleanNode(false),result.path("data"));
                    assertFalse(failure.body().contains("private"));
                    assertEquals(2,calls.size());
                    assertNotEquals(nonce,calls.getLast().verify(uri,expected));
                    reply = "{\"code\":0,\"msg\":\"local-secret\"}";
                    var echo = post(path,token,raw);
                    assertEquals(502,echo.statusCode());
                    assertFalse(echo.body().contains("local-secret"));
                    assertEquals(3,calls.size());
                    reply = "{\"code\":0}";
                    try {
                        delay = true;
                        assertEquals(504,post(path,token,raw).statusCode());
                        assertEquals(4,calls.size());
                    } finally {
                        delay = false;
                    }
                })).toList();
    }

    @Test
    void rejectsUnsafeDestinations() {
        for (String destination : List.of("", "file:///tmp", "https://user@receiver.invalid", "https://receiver.invalid/#frag"))
            assertThrows(IllegalArgumentException.class, () -> SubscriptionWrite.validateDestination(destination));
        assertThrows(IllegalArgumentException.class, () -> SubscriptionWrite.validateDestination(null));
    }
}
