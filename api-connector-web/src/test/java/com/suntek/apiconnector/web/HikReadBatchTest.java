package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.*;
import java.net.http.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class HikReadBatchTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private String base;
    private volatile String reply;
    private HttpServer server;
    private ServletWebServerApplicationContext context;

    record Call(String method, URI uri, Headers headers, byte[] body) {
        String verify(String path, String expected) throws Exception {
            assertEquals("POST",method);
            assertEquals(path,uri.toString());
            var json = new ObjectMapper();
            assertEquals(json.readTree(expected),json.readTree(body));
            String key = "local-key", secret = "local-secret";
            assertNull(headers.getFirst("Authorization"));
            assertNull(headers.getFirst("X-Internal-Call"));
            assertEquals(key,headers.getFirst("X-Ca-Key"));
            assertEquals("*/*",headers.getFirst("Accept"));
            assertEquals("application/json;charset=UTF-8",headers.getFirst("Content-Type"));
            String digest = Base64.getEncoder().encodeToString(MessageDigest.getInstance("MD5").digest(body));
            assertEquals(digest,headers.getFirst("Content-MD5"));
            String nonce = headers.getFirst("X-Ca-Nonce");
            String timestamp = headers.getFirst("X-Ca-Timestamp");
            assertFalse(nonce.isBlank());
            assertTrue(Long.parseLong(timestamp) > 0);
            assertEquals("X-Ca-Key,X-Ca-Nonce,X-Ca-Timestamp",headers.getFirst("X-Ca-Signature-Headers"));
            String canonical = "POST\n*/*\n" + digest + "\napplication/json;charset=UTF-8\nX-Ca-Key:" + key
                    + "\nX-Ca-Nonce:" + nonce + "\nX-Ca-Timestamp:" + timestamp + "\n" + path;
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(UTF_8),"HmacSHA256"));
            assertEquals(Base64.getEncoder().encodeToString(mac.doFinal(canonical.getBytes(UTF_8))),
                    headers.getFirst("X-Ca-Signature"));
            return nonce;
        }
    }

    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.add(new Call(exchange.getRequestMethod(),exchange.getRequestURI(),exchange.getRequestHeaders(),
                        exchange.getRequestBody().readAllBytes()));
                byte[] response = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,response.length);
                exchange.getResponseBody().write(response);
            }
        });
        server.start();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--hikread.enabled=true","--hikread.token=reader",
                     "--hikread.app-key=local-key","--hikread.app-secret=local-secret",
                     "--hikread.base=http://127.0.0.1:"+server.getAddress().getPort());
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

    @TestFactory
    List<DynamicTest> reads() {
        String cases = """
                resourcesPage irds/v2/deviceResource/resources cameraType {"resourceType":"camera","pageNo":2}
                resourcesPage irds/v2/deviceResource/resources ledType {"resourceType":"guideLed","pageNo":2}
                resourceDetail resource/v1/resource/indexCodes/search cameraType {"resourceType":"camera","resourceIndexCodes":["x"]}
                resourceDetail resource/v1/resource/indexCodes/search ledType {"resourceType":"guideLed","resourceIndexCodes":["y"]}
                monitoringPointSearch resource/v1/monitoringPoint/search name {"isSubRegion":true,"regionIndexCodes":["a"],"name":"注+意"}
                monitoringPointTimeRange resource/v1/monitoringPoint/timeRange name {"startTime":"2026-12-01","pageSize":10}
                getOnlineEncodeDevice nms/v1/online/encode_device/get online {"indexCodes":["e"],"status":"1"}
                publishTerminalDeviceList xpublish-web/v1/terminalService/terminals terminalName {"param":{"ids":["a"]}}
                eventService/eventSubscriptionView eventService/v1/eventSubscriptionView eventDest {}
                """;
        return cases.lines().map(line -> DynamicTest.dynamicTest(line, () -> {
            String[] c = line.split(" ");
            boolean view = c[2].equals("eventDest");
            boolean details = c[0].equals("resourceDetail");
            String expected = c[3];
            String body = view ? "" : expected.replaceFirst("\\{","{\"appSecret\":\"ignored\",");
            if (c[0].equals("publishTerminalDeviceList"))
                expected = "{\"pageNo\":1,\"pageSize\":500,\"param\":{\"ids\":[\"a\"]}}";
            calls.clear();
            assertEquals(401,post(c[0],"wrong",body).statusCode());
            assertTrue(calls.isEmpty());
            if (c[0].startsWith("resource")) {
                var denied = post(c[0],"reader","{\"resourceType\":\"other\"}");
                assertEquals("400",json.readTree(denied.body()).path("code").asText());
                assertTrue(calls.isEmpty());
            }
            reply = view ? """
                    {"code":"0","msg":"ok","data":{"detail":[{"eventTypes":[2],"eventDest":"dest","unknown":1}]}}
                    """ : """
                    {"code":0,"data":{"total":21,"pageSize":10,"pageNo":2,"list":[
                      {"cameraType":5,"ledType":3,"name":"point","online":1,"terminalName":"t",
                       "unknown":"x","createTime":"2026-01-02T03:04:05Z"}]}}
                    """;
            var response = post(c[0],"reader",body);
            assertEquals(200,response.statusCode(),response.body());
            assertEquals(1,calls.size());
            String uri = "/artemis/api/"+c[1];
            String nonce = calls.getFirst().verify(uri,expected);
            var data = json.readTree(response.body()).path("data");
            var row = data.at(view ? "/detail/0" : details ? "/0" : "/records/0");
            assertTrue(row.has(c[2]),response.body());
            assertFalse(row.has("unknown"));
            if (c[0].startsWith("resource")) {
                assertFalse(row.has(c[2].equals("cameraType") ? "ledType" : "cameraType"));
                assertEquals("2026-01-02 11:04:05",row.path("createTime").asText());
            }
            if (!view && !details) {
                assertEquals(21,data.path("total").asInt());
                assertEquals(2,data.path("current").asInt());
                assertEquals(10,data.path("size").asInt());
                assertEquals(3,data.path("pages").asInt());
            }
            reply = "{\"code\":\"-1\",\"msg\":\"denied\",\"data\":{\"unknown\":\"ignored\"}}";
            var failure = post(c[0],"reader",body);
            assertEquals("400",json.readTree(failure.body()).path("code").asText());
            assertFalse(failure.body().contains("ignored"));
            assertEquals(2,calls.size());
            assertNotEquals(nonce,calls.getLast().verify(uri,expected));
            reply = "{\"code\":\"1\",\"msg\":\"local-secret\"}";
            var leak = post(c[0],"reader",body);
            assertEquals(502,leak.statusCode());
            assertFalse(leak.body().contains("local-secret"));
            assertEquals(3,calls.size());
        })).toList();
    }

    @Test
    void incompletePageMetadata() throws Exception {
        calls.clear();
        reply = "{\"code\":\"0\",\"data\":{\"list\":[]}}";
        assertEquals(502,post("getOnlineEncodeDevice","reader","{}").statusCode());
        var data = json.readTree(post("monitoringPointSearch","reader","{}").body()).path("data");
        assertEquals(1,data.path("current").intValue());
        assertEquals(10,data.path("size").intValue());
        assertEquals(0,data.path("pages").intValue());
        assertEquals(2,calls.size());
    }
}
