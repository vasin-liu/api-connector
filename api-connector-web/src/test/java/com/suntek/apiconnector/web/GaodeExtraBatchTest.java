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
class GaodeExtraBatchTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile byte[] reply;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestURI());
                if (!exchange.getRequestMethod().equals("GET") || exchange.getRequestHeaders().containsKey("Authorization")) {
                    exchange.sendResponseHeaders(400,-1);
                    return;
                }
                byte[] bytes = reply;
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--gaode.enabled=true",
                     "--gaode.base=http://127.0.0.1:" + server.getAddress().getPort(),
                     "--gaodeopen.enabled=true","--gaodeopen.token=open-reader","--gaodeopen.ak=open+key",
                     "--gaodeopen.base=http://127.0.0.1:" + server.getAddress().getPort(),
                     "--gaode.token=reader","--gaode.client-key=server+key","--gaode.app-secret=local-secret","--gaode.timeout-ms=10000");
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/gaode/traffic";
    }

    @AfterAll
    void stop() {
        if (context != null) context.close();
        if (server != null) server.stop(0);
        client.close();
    }

    private HttpResponse<String> post(String path, String body, String token) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base).resolve(path.startsWith("/") ? path : "/gaode/traffic/" + path))
                .header("Authorization", "Bearer " + token).header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(15)).POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> rectangle(String token) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base + "/getRectangleTrafficInfo?rectangle=a%2Cb&key=fake"))
                .header("Authorization","Bearer "+token).timeout(Duration.ofSeconds(15)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private Map<String,String> query(String endpoint) {
        assertEquals(1,calls.size());
        assertEquals(endpoint,calls.getFirst().getPath());
        var params = new TreeMap<String,String>();
        for (String part : calls.getFirst().getRawQuery().split("&")) {
            var pair = part.split("=",2);
            assertNull(params.put(pair[0],URLDecoder.decode(pair[1],UTF_8)));
        }
        return params;
    }

    private void signature(String endpoint, boolean area) throws Exception {
        var params = query(endpoint);
        String digest = params.remove("digest");
        var expected = new TreeMap<>(Map.of("adcode","12","clientKey","server+key","timestamp",params.get("timestamp")));
        if (area) expected.put("pubname","server+key");
        else expected.put("eventType","101");
        assertEquals(expected,params);
        var mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec("local-secret".getBytes(UTF_8),"HmacSHA256"));
        assertEquals(HexFormat.of().formatHex(mac.doFinal(String.join("",expected.values()).getBytes(UTF_8))),digest);
    }

    @Test
    void trafficRectangle() throws Exception {
        calls.clear();
        assertEquals(401,rectangle("reader").statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"status\":\"1\",\"info\":\"ok\",\"trafficinfo\":{\"roads\":[{\"name\":\"test\"}]}}".getBytes(UTF_8);
        var body = json.readTree(rectangle("open-reader").body());
        assertEquals("test",body.at("/data/trafficinfo/roads/0/name").asText());
        assertTrue(body.at("/data/success").asBoolean());
        assertEquals(Map.of("key","open+key","level","6","rectangle","a,b","extensions","all","output","json"),
                query("/v3/traffic/status/rectangle"));
        reply = "{\"status\":\"0\",\"info\":\"denied\"}".getBytes(UTF_8);
        assertEquals("400",json.readTree(rectangle("open-reader").body()).path("code").asText());
        assertEquals(2,calls.size());
    }

    @Test
    void around() throws Exception {
        calls.clear();
        String path = "/gaode/placeAroundSearch";
        String args = "{\"data\":{\"cityLimit\":false,\"page\":3,\"pageSize\":10,\"location\":\"1,2\",\"key\":\"fake\",\"radius\":0}}";
        assertEquals(401,post(path,args,"reader").statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"status\":\"1\",\"info\":\"ok\",\"pois\":[{\"business\":{\"business_area\":\"a\"}}]}".getBytes(UTF_8);
        var result = post(path,args,"open-reader");
        assertEquals(200,result.statusCode());
        assertEquals("a",json.readTree(result.body()).at("/data/0/business/businessArea").asText());
        assertEquals(Map.of("key","open+key","page_num","3","page_size","10","city_limit","false","location","1,2"),
                query("/v5/place/around"));
        reply = "{\"status\":\"0\",\"info\":\"denied\"}".getBytes(UTF_8);
        assertEquals("400",json.readTree(post(path,args,"open-reader").body()).path("code").asText());
        assertEquals(2,calls.size());
    }

    @Test
    void eventLabels() throws Exception {
        calls.clear();
        String path = "event/queryByAdcode";
        String args = "{\"data\":{\"adcode\":\"12\",\"eventType\":\"101\"}}";
        assertEquals(401,post(path,args,"wrong").statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"code\":0,\"msg\":\"ok\",\"data\":[{\"eventType\":101},{\"eventType\":9999,\"eventTypeView\":\"bad\"}]}".getBytes(UTF_8);
        var body = json.readTree(post(path,args,"reader").body());
        assertEquals("一般交通事故",body.at("/data/0/eventTypeView").asText());
        assertFalse(body.at("/data/1").has("eventTypeView"));
        signature("/event/queryByAdcode",false);
        reply = "{\"code\":1,\"msg\":\"denied\"}".getBytes(UTF_8);
        assertEquals("400",json.readTree(post(path,args,"reader").body()).path("code").asText());
        assertEquals(2,calls.size());
    }

    private static byte[] gzip(String data) throws Exception {
        var buffer = new java.io.ByteArrayOutputStream();
        try (var out = new java.util.zip.GZIPOutputStream(buffer)) {
            out.write(data.getBytes(UTF_8));
        }
        return buffer.toByteArray();
    }

    @TestFactory
    List<DynamicTest> areaData() {
        return List.of("areaJSONPub","areaLinkPub").stream().map(name -> DynamicTest.dynamicTest(name, () -> {
            calls.clear();
            String path = "state/"+name;
            String args = "{\"data\":{\"adcode\":\"12\",\"pubname\":\"fake\"}}";
            assertEquals(401,post(path,args,"wrong").statusCode());
            assertTrue(calls.isEmpty());
            String list = name.equals("areaJSONPub") ? "linkStates" : "linkCoordList";
            reply = gzip("{\""+list+"\":[{\"linkId\":\"abc\",\"unknown\":1}]}");
            var result = post(path,args,"reader");
            assertEquals(200,result.statusCode());
            var row = json.readTree(result.body()).at("/data/"+list+"/0");
            assertEquals("abc",row.path("linkId").asText());
            assertFalse(row.has("unknown"));
            signature("/"+path,true);
            reply = "{\"message\":\"denied\"}".getBytes(UTF_8);
            assertEquals(502,post(path,args,"reader").statusCode());
            reply = gzip("{\""+list+"\":[{\"linkId\":\"server+key\"}]}");
            assertEquals(502,post(path,args,"reader").statusCode());
            reply = gzip("{\"error\":\"missing\"}");
            assertEquals(502,post(path,args,"reader").statusCode());
            assertEquals(4,calls.size());
        })).toList();
    }
}
