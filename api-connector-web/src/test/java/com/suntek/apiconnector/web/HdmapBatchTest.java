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
class HdmapBatchTest {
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
    private String origin;
    private static final String ROOT = "/iserver/services/data-HDJTLH/rest/data/datasources/";
    private static final String ITEM = ROOT+"roads/datasets/main/features/12.json";
    private static final String LIST = "getFeatures?bigType=roads&smallType=main&fromIndex=0&toIndex=7";
    private static final String FEATURE = """
            {"ID":12,"fieldNames":["label"],"fieldValues":["sample"],"unknown":1,
             "geometry":{"id":3,"points":[{"x":1.5,"y":2,"extra":0}],"type":"POINT","extra":0}}
            """;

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
        origin = "http://127.0.0.1:"+server.getAddress().getPort();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--hdmap.enabled=true","--hdmap.token=reader",
                        "--hdmap.vendor-token=sample+key=", "--hdmap.base="+origin);
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/huaduhdmap/";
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

    private static String detail(String path) {
        return "getFeatureInfo?url="+URLEncoder.encode(path, UTF_8);
    }

    private String list(String url) {
        return "{\"startIndex\":0,\"featureCount\":1,\"childUriList\":[\""+url+"\"],\"geometryType\":\"POINT\",\"extra\":1}";
    }

    @Test
    void listReadsOnlyTheRequestedRange() throws Exception {
        reply = list(origin+ITEM);
        String path = "getFeatures?bigType=%E9%81%93%E8%B7%AF&smallType=a%20b&fromIndex=0&toIndex=7";
        assertEquals(401,get(path,"wrong").statusCode());
        assertEquals(400,get("getFeatures","reader").statusCode());
        assertEquals(400,get(LIST.replace("fromIndex=0","fromIndex=8"),"reader").statusCode());
        assertEquals(400,get(LIST.replace("roads",".."),"reader").statusCode());
        assertTrue(calls.isEmpty());
        var response = get(path+"&token=ignored","reader");
        assertEquals(200,response.statusCode());
        var result = json.readTree(response.body());
        assertEquals("200",result.path("code").asText());
        assertEquals(origin+ITEM,result.at("/data/childUriList/0").asText());
        assertEquals(1,result.at("/data/featureCount").asInt());
        assertFalse(result.path("data").has("extra"));
        assertEquals(1,calls.size());
        var call = calls.getFirst();
        assertEquals(ROOT+"%E9%81%93%E8%B7%AF/datasets/a%20b/features.json",call.getRawPath());
        assertEquals(Set.of("fromIndex=0","toIndex=7","token=sample%2Bkey%3D"),Set.of(call.getRawQuery().split("&")));
        assertEquals("GET",method);
        assertNull(captured);
        assertNull(cookie);
    }

    @Test
    void sameOriginDetailAcceptsAbsoluteOrRelativePath() throws Exception {
        reply = FEATURE;
        assertEquals(401,get(detail(ITEM),"wrong").statusCode());
        assertTrue(calls.isEmpty());
        for (String path : List.of(origin+ITEM,ITEM)) {
            var response = get(detail(path)+"&token=ignored","reader");
            assertEquals(200,response.statusCode());
            var data = json.readTree(response.body()).path("data");
            assertEquals(12,data.path("id").intValue());
            assertEquals("sample",data.at("/fieldValues/0").asText());
            assertEquals(1.5,data.at("/geometry/points/0/x").doubleValue());
            assertFalse(data.has("unknown"));
            assertFalse(data.path("geometry").has("extra"));
            assertFalse(data.at("/geometry/points/0").has("extra"));
            assertEquals(ITEM,calls.getLast().getPath());
            assertEquals("token=sample%2Bkey%3D",calls.getLast().getRawQuery());
            assertEquals("GET",method);
            assertNull(captured);
            assertNull(cookie);
        }
        assertEquals(2,calls.size());
    }

    @Test
    void rejectsUntrustedDestinationsBeforeDispatch() throws Exception {
        for (String path : List.of("http://127.0.0.1:1"+ITEM,"//127.0.0.1:1"+ITEM,
                origin.replace("://","://user@")+ITEM,ITEM+"?token=override",ITEM+"#ignored",
                ITEM.replace("roads",".."),ITEM.replace("roads","a%2Fb"),ITEM.replace("roads","%252e%252e"),
                "/outside",ITEM.replace("12.json","abc"))) {
            assertEquals(400,get(detail(path),"reader").statusCode());
        }
        assertTrue(calls.isEmpty());
    }

    @Test
    void failsClosedOnVendorErrorsAndEchoes() throws Exception {
        for (String path : List.of(LIST,detail(ITEM))) {
            reply = "{\"error\":{\"code\":500}}";
            assertEquals(502,get(path,"reader").statusCode());
            reply = path.equals(LIST) ? list("http://127.0.0.1:1"+ITEM) : FEATURE.replace("sample","sample+key=");
            var response = get(path,"reader");
            assertEquals(502,response.statusCode());
            assertFalse(response.body().contains("sample+key="));
        }
        assertEquals(4,calls.size());
        reply = FEATURE.replace("sample","sample%2Bkey%3D");
        var encoded = get(detail(ITEM),"reader");
        assertEquals(502,encoded.statusCode());
        assertFalse(encoded.body().contains("sample%2Bkey%3D"));
        assertEquals(5,calls.size());
    }
}
