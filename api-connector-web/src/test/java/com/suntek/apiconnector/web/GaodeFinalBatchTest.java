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
class GaodeFinalBatchTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private volatile int status = 200;
    private volatile String method;
    private volatile String captured;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestURI());
                method = exchange.getRequestMethod();
                captured = new String(exchange.getRequestBody().readAllBytes(), UTF_8);
                if (exchange.getRequestHeaders().containsKey("Authorization")) {
                    exchange.sendResponseHeaders(400,-1);
                    return;
                }
                byte[] bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(status,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false",
                     "--gaodegrid.enabled=true","--gaodegrid.token=grid-reader",
                     "--gaodegrid.client-key=grid+key","--gaodegrid.app-secret=grid-secret",
                     "--gaodegrid.base=http://127.0.0.1:" + server.getAddress().getPort(),
                     "--gaodecreate.enabled=true","--gaodecreate.token=area-writer",
                     "--gaodecreate.client-key=area+key","--gaodecreate.app-secret=area-secret",
                     "--gaodecreate.base=http://127.0.0.1:" + server.getAddress().getPort());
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

    @Test
    void onlyBodyAliasCanShareTheClientKey() throws Exception {
        try (var stream = getClass().getResourceAsStream("/auth-profiles.json")) {
            var config = json.readTree(stream).path("sorted-query-body-key");
            var profile = json.treeToValue(config,AuthProfile.class);
            var env = new org.springframework.core.env.StandardEnvironment();
            var props = new HashMap<String,Object>();
            props.put("test.client-key","same");
            props.put("test.app-secret","other");
            env.getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource("test",props));
            assertThrows(IllegalArgumentException.class, () -> new AuthBinding(profile,env,"test.","same"));
            props.put("test.app-secret","same");
            assertThrows(IllegalArgumentException.class, () -> new AuthBinding(profile,env,"test.","caller"));
            ((com.fasterxml.jackson.databind.node.ObjectNode)config.at("/credentials/bodyKey")).put("property","app-secret");
            assertThrows(com.fasterxml.jackson.core.JsonProcessingException.class, () -> json.treeToValue(config,AuthProfile.class));
        }
    }

    @TestFactory
    List<DynamicTest> operations() {
        return List.of("customAreaCreate","peopleflowGridWktCalc").stream().map(path -> DynamicTest.dynamicTest(path, () -> {
            calls.clear();
            boolean create = path.equals("customAreaCreate");
            String token = create ? "area-writer" : "grid-reader";
            String other = create ? "grid-reader" : "area-writer";
            String prefix = create ? "area" : "grid";
            String payload = create ? "{\"name\":\"a\\\"b\",\"adcode\":\"12\",\"geo\":\"area\",\"userKey\":\"fake\",\"extra\":\"bad\"}"
                    : "{\"wkt\":\"x,y\",\"customAreaId\":\"123\",\"userKey\":\"fake\",\"clientKey\":\"fake\"}";
            assertEquals(401,post(path,payload,other).statusCode());
            assertTrue(calls.isEmpty());
            reply = create ? "{\"code\":0,\"data\":\"new-area\"}" : "{\"code\":0,\"data\":{\"flow\":12,\"extra\":0}}";
            var result = post(path,payload,token);
            assertEquals(200,result.statusCode(),result.body());
            assertEquals(1,calls.size());
            assertEquals("POST",method);
            URI uri = calls.getFirst();
            assertEquals("/support/survey/out/"+(create ? "custom/edit/area/create" : "peopleflow/grid/wkt/calc"),uri.getPath());
            var body = json.readTree(captured);
            assertEquals(prefix+"+key",body.path("userKey").asText());
            assertFalse(captured.contains("fake") || captured.contains("bad") || captured.contains("-secret"));
            assertEquals(create ? "a\"b" : "x,y",body.path(create ? "name" : "wkt").asText());
            var query = new TreeMap<String,String>();
            for (String part : uri.getRawQuery().split("&")) {
                String[] kv = part.split("=",2);
                assertNull(query.put(kv[0],URLDecoder.decode(kv[1],UTF_8)));
            }
            String digest = query.remove("digest");
            assertEquals(Set.of("clientKey","timestamp"),query.keySet());
            assertEquals(prefix+"+key",query.get("clientKey"));
            var mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec((prefix+"-secret").getBytes(UTF_8),"HmacSHA256"));
            assertEquals(HexFormat.of().formatHex(mac.doFinal(String.join("",query.values()).getBytes(UTF_8))),digest);
            var data = json.readTree(result.body()).path("data");
            if (create) assertEquals("new-area",data.asText());
            else assertEquals(12,data.path("flow").intValue());
            reply = "{\"code\":1,\"errmsg\":\"denied\"}";
            assertEquals("400",json.readTree(post(path,payload,token).body()).path("code").asText());
            assertEquals(2,calls.size());
            try {
                status = 503;
                assertEquals(502,post(path,payload,token).statusCode());
                assertEquals(3,calls.size());
            } finally {
                status = 200;
            }
        })).toList();
    }
}
