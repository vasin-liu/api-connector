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
class IdpsBatchTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    private volatile com.sun.net.httpserver.Headers captured;
    private volatile String method;
    private volatile String nextPage;
    private final List<String> signatures = new CopyOnWriteArrayList<>();

    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestURI());
                captured = exchange.getRequestHeaders();
                method = exchange.getRequestMethod();
                signatures.add(captured.getFirst("X-Auth-Signature"));
                byte[] bytes = (nextPage != null && calls.size() == 2 ? nextPage : reply).getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--idps.enabled=true","--idps.token=reader","--idps.access-key=access-a","--idps.secret-key=secret-b",
                        "--idps.base=http://127.0.0.1:" + server.getAddress().getPort());
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/idps/api/v2/";
    }

    @AfterAll
    void stop() {
        if (context != null) context.close();
        if (server != null) server.stop(0);
        client.close();
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base + path))
                .header("Authorization","Bearer "+token).timeout(Duration.ofSeconds(10)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void suggestions() throws Exception {
        String path = "biz-empower/traffic-situation/congestion-reasons-suggestions?district=a&date_type=b&from_time=c&to_time=d";
        calls.clear();
        assertEquals(401,get(path,"wrong").statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"success\":true,\"obj\":{\"totalCount\":2,\"pageContent\":[{\"crossid\":\"first\",\"unknown\":1}]}}";
        for (String suffix : List.of("&page=3&page_size=1","&page=3","&page_size=1")) {
            calls.clear();
            var result = get(path+suffix,"reader");
            assertEquals(200,result.statusCode(),result.body());
            assertEquals(2,json.readTree(result.body()).at("/data/totalCount").asInt());
            assertEquals(1,calls.size());
            assertEquals(suffix.contains("&page="),calls.getFirst().getQuery().contains("page="));
            assertEquals(suffix.contains("&page_size="),calls.getFirst().getQuery().contains("page_size="));
        }
        try {
            calls.clear();
            signatures.clear();
            nextPage = reply.replace("first","second");
            var result = get(path,"reader");
            assertEquals(200,result.statusCode());
            var data = json.readTree(result.body()).path("data");
            assertEquals("first",data.at("/0/crossid").asText());
            assertEquals("second",data.at("/1/crossid").asText());
            assertFalse(data.get(0).has("unknown"));
            assertEquals(2,calls.size());
            assertTrue(calls.getFirst().getQuery().contains("page=1"));
            assertTrue(calls.getLast().getQuery().contains("page=2"));
            assertTrue(calls.getLast().getQuery().contains("page_size=200"));
            assertNotEquals(signatures.getFirst(),signatures.getLast());
            calls.clear();
            nextPage = "{\"success\":false,\"code\":451,\"msg\":\"denied\"}";
            var error = get(path,"reader");
            assertEquals("451",json.readTree(error.body()).path("code").asText());
            assertFalse(error.body().contains("first"));
            calls.clear();
            nextPage = "{\"success\":true,\"obj\":{\"totalCount\":2,\"pageContent\":[]}}";
            assertEquals(502,get(path,"reader").statusCode());
            assertEquals(2,calls.size());
        } finally {
            nextPage = null;
        }
    }

    @TestFactory
    List<DynamicTest> reads() {
        String cases = """
            traffic-aware/road-aware/domain-roads domain_code,domain_type,page,page_size page
            traffic-aware/road-aware/speeds roadclid,from_time,to_time time
            traffic-aware/road-aware/flows roadclid,from_time,to_time time
            traffic-aware/road-aware/congestion-indexes roadclid,from_time,to_time time
            traffic-aware/road-aware/congestion-miles roadclid,from_time,to_time time
            traffic-aware/macro-aware/road-speeds district,from_time,to_time time
            traffic-aware/macro-aware/congestion-miles domain_code,domain_type,from_time,to_time time
            traffic-aware/macro-aware/congestion-indexes district,from_time,to_time time
            traffic-aware/macro-aware/on-road-car-nums district,from_time,to_time wrapped
            biz-empower/traffic-situation/road-congestion-sort ana_date,domain_code,domain_type,topn,order_by metrics
            traffic-aware/macro-aware/congestion-roads-ranking date_type,date roadclid
            biz-empower/traffic-situation/subdomain-congestion-sort ana_date,domain_code,domain_type,topn,order_by metrics
            biz-empower/traffic-situation/frequently-road-congestions-his domain_code,domain_type,from_time,to_time,page,page_size page
            biz-empower/traffic-situation/congestion-reasons-suggestions-details crossid,date_type,to_time,from_time advice
            biz-empower/icv/travel-feature/high-fre-roads type roadName
            biz-empower/icv/travel-feature/average_daily_travel_time - hour
            ds/park/push-available-spaces - parkPeroid
            """;
        return cases.lines().map(line -> DynamicTest.dynamicTest(line, () -> {
            calls.clear();
            String[] c = line.split(" ");
            var parts = new TreeSet<String>();
            if (!c[1].equals("-")) {
                for (String key : c[1].split(",")) parts.add(key+"="+
                        (Set.of("page","page_size","topn").contains(key) ? "2" : "a%20%2B%2A~"));
            }
            String path = c[0]+"?ignored=x&"+String.join("&",parts);
            if (c[0].endsWith("roads-ranking")) {
                parts.add("order_type=DESC");
                parts.add("order_field=jam_index");
            }
            String payload = switch (c[2]) {
                case "page" -> "{\"pageContent\":[{\"roadclid\":\"v\"}]}";
                case "wrapped" -> "{\"dataList\":[{\"nums\":\"v\"}]}";
                case "metrics" -> "[{\"congestionMiles\":\"1234.5\"}]";
                default -> "[{\""+c[2]+"\":\"v\"}]";
            };
            reply = "{\"success\":true,\"obj\":"+payload+"}";
            assertEquals(401,get(path,"wrong").statusCode());
            assertTrue(calls.isEmpty());
            var response = get(path,"reader");
            assertEquals(200,response.statusCode(),response.body());
            assertEquals(1,calls.size());
            var data = json.readTree(response.body()).path("data");
            switch (c[2]) {
                case "page" -> assertEquals("v",data.at("/pageContent/0/roadclid").asText());
                case "wrapped" -> assertEquals("v",data.at("/0/nums").asText());
                case "metrics" -> assertEquals("1.235",data.at("/0/congestionMilesKm").asText());
                default -> assertEquals("v",data.get(0).path(c[2]).asText());
            }
            assertEquals("GET",method);
            assertNull(captured.getFirst("Authorization"));
            assertEquals("access-a",captured.getFirst("X-Auth-Key"));
            assertEquals("aksk_hmac_sha256",captured.getFirst("X-Auth-Algorithm"));
            String stamp = captured.getFirst("X-Auth-Timestamp");
            assertEquals(0,java.time.OffsetDateTime.parse(stamp).getNano());
            String id = captured.getFirst("X-Auth-SnowflakeID");
            assertTrue(id.matches("[0-9]+"));
            var uri = calls.get(0);
            assertEquals("/api/v2/"+c[0],uri.getPath());
            if (parts.isEmpty()) assertNull(uri.getRawQuery());
            else assertEquals(parts,Set.of(uri.getRawQuery().split("&")));
            String canonical = String.join("\n","aksk_hmac_sha256","access-a",stamp,"GET",uri.getPath(),String.join("&",parts),id);
            var mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec("secret-b".getBytes(UTF_8),"HmacSHA256"));
            assertEquals(HexFormat.of().formatHex(mac.doFinal(canonical.getBytes(UTF_8))),captured.getFirst("X-Auth-Signature"));
            reply = "{\"success\":false,\"code\":451,\"msg\":\"denied\"}";
            assertEquals(c[2].equals("advice") ? "451" : "400",json.readTree(get(path,"reader").body()).path("code").asText());
            assertEquals(2,calls.size());
            if (c[2].equals("advice")) {
                reply = "{\"success\":false,\"msg\":\"denied\"}";
                assertEquals(502,get(path,"reader").statusCode());
                assertEquals(3,calls.size());
            }
        })).toList();
    }
}
