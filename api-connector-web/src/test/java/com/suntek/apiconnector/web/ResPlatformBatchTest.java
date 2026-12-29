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
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ResPlatformBatchTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private record Call(String method, URI uri, String token, String bearer, String cookie, String body) {}
    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private final List<Call> logins = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private volatile boolean expire;
    private volatile boolean rejectLogin;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;
    private static final String CATALOG = "/mdiap-app/DataAsset/Traffic/";
    private static final String RANK = "/traffic-data-serv/rank/";

    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                var headers = exchange.getRequestHeaders();
                var call = new Call(exchange.getRequestMethod(),exchange.getRequestURI(),headers.getFirst(exchange.getRequestURI().getPath().startsWith("/device-viid/viid/device/") ? "token" : "x_auth_token"),
                        headers.getFirst("Authorization"),headers.getFirst("Cookie"),
                        new String(exchange.getRequestBody().readAllBytes(),UTF_8));
                String result;
                if (call.uri().getPath().equals("/device-viid/viid/login")) {
                    logins.add(call);
                    result = rejectLogin ? "{\"statusCode\":\"403\",\"data\":\"invalid-grant\"}"
                            : "{\"statusCode\":\"200\",\"data\":\"sample-grant\"}";
                } else {
                    calls.add(call);
                    if (expire) {
                        expire = false;
                        exchange.sendResponseHeaders(401,-1);
                        return;
                    }
                    if (call.uri().getPath().equals(CATALOG+"DownloadResTableData")) {
                        exchange.getResponseHeaders().set("Content-Type","application/octet-stream");
                        if (!reply.equals("missing"))
                            exchange.getResponseHeaders().set("Content-Disposition","attachment;filename=table.csv");
                    }
                    result = reply;
                }
                byte[] bytes = result.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        String origin = "http://127.0.0.1:" + server.getAddress().getPort();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--resplatform.enabled=true","--resplatform.token=reader",
                     "--resplatform.base="+origin,"--resplatform.user-id=fixture+user","--resplatform.app-secret=fixture-password",
                     "--restraffic.enabled=true","--restraffic.token=traffic","--restraffic.base="+origin);
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/resourcePlatform/";
    }

    @AfterAll
    void stop() {
        if (context != null) context.close();
        if (server != null) server.stop(0);
        client.close();
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base+path))
                .header("Cookie","ignored=1").header("Authorization","Bearer "+token).header("x_auth_token","ignored")
                .timeout(Duration.ofSeconds(15)).build(),HttpResponse.BodyHandlers.ofString());
    }

    @TestFactory @Order(1)
    List<DynamicTest> platformReads() {
        record Case(String path,String target,String query,String data,String pointer) {}
        return List.of(
            new Case("getCatalogTree",CATALOG+"GetCatalogTree","","[{\"SubCatalogs\":[{\"CatName\":\"v\",\"private\":1}]}]","/0/subCatalogs/0/catName"),
            new Case("getResTableByCatalog?keyword=a%2Bb",CATALOG+"GetResTableByCatalog","keyword=a%2Bb&pageNum=1&pageSize=10","[{\"dictTableName\":\"v\"}]","/records/0/dictTableName"),
            new Case("getResTableDetail?id=a",CATALOG+"GetResTableDetail","id=a","{\"fieldList\":[{\"FieldName\":\"v\"}]}","/fieldList/0/fieldName"),
            new Case("getResTableFields?id=a",CATALOG+"GetResTableFields","id=a","[{\"FieldName\":\"v\"}]","/0/fieldName"),
            new Case("getResTableQueryApi?id=a",CATALOG+"GetResTableQueryApi","id=a","{\"ApiParams\":[{\"DataType\":\"v\"}]}","/apiParams/0/dataType"),
            new Case("getResTableDownloadInfo?id=a",CATALOG+"GetResTableDownloadInfo","id=a","[{\"FileName\":\"v\"}]","/0/fileName"),
            new Case("query?id=a",CATALOG+"Query","","[{\"CustomField\":\"v\"}]","/records/0/CustomField"),
            new Case("getTrafficFlowByKkbh?kkbh=a","/traffic-data-serv/tTrafficFlowInput/getTrafficFlowByKkbh","kkbh=a","{\"kkmc\":\"v\"}","/kkmc"),
            new Case("searchTrendTop?latitude=1&pageNo=2",RANK+"searchHotRank","latitude=1.0&pageNo=2","[{\"name\":\"v\"}]","/0/name"),
            new Case("realTimePersonCountTop?placeType=3",RANK+"rtPassengerFlowRank","placeType=3","[{\"address\":\"v\"}]","/0/address"),
            new Case("populationHeatmap?mapSize=2",RANK+"populationHeatmap","mapSize=2","[[{\"count\":9}]]","/0/0/count")
        ).stream().map(c -> DynamicTest.dynamicTest(c.path(), () -> {
            boolean auth = c.target().startsWith(CATALOG);
            String reader = auth ? "reader" : "traffic";
            String path = c.path()+(c.path().contains("?")?"&":"?")+"ignored=1";
            calls.clear();
            int before = logins.size();
            assertEquals(401,get(path,auth?"traffic":"reader").statusCode());
            assertTrue(calls.isEmpty());
            assertEquals(before,logins.size());
            reply = "{\"StatusCode\":200,\"PageNum\":1,\"PageSize\":10,\"Total\":42,\"Data\":"+c.data()+"}";
            var response = get(path,reader);
            assertEquals(200,response.statusCode());
            var data = json.readTree(response.body()).path("data");
            assertEquals(c.path().startsWith("population")?"9":"v",data.at(c.pointer()).asText());
            assertFalse(response.body().contains("private"));
            if (c.pointer().startsWith("/records")) {
                assertEquals(42,data.path("total").asInt());
                assertEquals(10,data.path("size").asInt());
                assertEquals(1,data.path("current").asInt());
            }
            assertEquals(1,calls.size());
            var call = calls.getFirst();
            assertEquals(c.target(),call.uri().getPath());
            if (c.query().isEmpty()) assertNull(call.uri().getRawQuery());
            else assertEquals(Set.of(c.query().split("&")),Set.of(call.uri().getRawQuery().split("&")));
            if (c.path().startsWith("query?")) {
                assertEquals("POST",call.method());
                assertEquals(json.readTree("{\"Id\":\"a\",\"PageNum\":\"1\",\"PageSize\":\"10\"}"),json.readTree(call.body()));
            } else {
                assertEquals("GET",call.method());
                assertTrue(call.body().isEmpty());
            }
            assertNull(call.cookie());
            assertNull(call.bearer());
            assertEquals(auth ? "sample-grant" : null,call.token());
            if (auth) {
                var login = logins.getLast();
                assertEquals("POST",login.method());
                assertNull(login.token());
                assertNull(login.bearer());
                assertNull(login.cookie());
                assertEquals("null",login.body());
                var digest = java.security.MessageDigest.getInstance("MD5").digest("fixture-password".getBytes(UTF_8));
                assertEquals(Set.of("userId=fixture%2Buser","password="+HexFormat.of().formatHex(digest)),
                        Set.of(login.uri().getRawQuery().split("&")));
            } else assertEquals(before,logins.size());
            before = logins.size();
            reply = "{\"statusCode\":\"403\",\"OpDesc\":\"denied\",\"data\":\"hidden\"}";
            var error = get(path,reader);
            assertEquals("400",json.readTree(error.body()).path("code").asText());
            assertFalse(error.body().contains("hidden"));
            assertEquals(before,logins.size());
            assertEquals(2,calls.size());
        })).toList();
    }

    @Test @Order(2)
    void refreshesOnlyOnUnauthorizedAndBlocksEcho() throws Exception {
        calls.clear();
        assertEquals(400,get("getResTableDetail","reader").statusCode());
        assertEquals(400,get("searchTrendTop?longitude=bad","traffic").statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"statusCode\":200,\"data\":{\"dictTableName\":\"v\"}}";
        expire = true;
        assertEquals(200,get("getResTableDetail?id=1","reader").statusCode());
        assertEquals(2,calls.size());
        reply = "{\"statusCode\":200,\"data\":{\"dictTableName\":\"sample-grant\"}}";
        var response = get("getResTableDetail?id=1","reader");
        assertEquals(502,response.statusCode());
        assertFalse(response.body().contains("sample-grant"));
        assertEquals(3,calls.size());
    }

    @Test @Order(3)
    void failedRefreshStopsBeforeReplay() throws Exception {
        calls.clear();
        int before = logins.size();
        rejectLogin = true;
        expire = true;
        try {
            var response = get("getResTableDetail?id=1","reader");
            assertEquals(502,response.statusCode());
            assertFalse(response.body().contains("invalid-grant"));
            assertFalse(response.body().contains("fixture-password"));
            assertEquals(before+1,logins.size());
            assertEquals(1,calls.size());
        } finally {
            rejectLogin = false;
            expire = false;
        }
    }

    @Test @Order(2)
    void download() throws Exception {
        calls.clear();
        String path = "downloadResTableData?id=a%26b";
        assertEquals(401,get(path,"traffic").statusCode());
        assertEquals(400,get("downloadResTableData","reader").statusCode());
        assertTrue(calls.isEmpty());
        reply = "a".repeat(4096)+"尾";
        var file = get(path,"reader");
        assertEquals(200,file.statusCode());
        assertEquals(reply,file.body());
        assertEquals("attachment;fileName=\"table.csv\"",file.headers().firstValue("Content-Disposition").orElseThrow());
        assertEquals("application/octet-stream",file.headers().firstValue("Content-Type").orElseThrow());
        assertEquals("GET",calls.getFirst().method());
        assertEquals(CATALOG+"DownloadResTableData?id=a%26b",calls.getFirst().uri().toString());
        assertEquals("sample-grant",calls.getFirst().token());
        for (String invalid : List.of("missing","binary-sample-grant")) {
            reply = invalid;
            assertEquals(502,get(path,"reader").statusCode());
        }
        assertEquals(3,calls.size());
    }

    private HttpResponse<String> devices(String alias,String reader) throws Exception {
        var body = json.createObjectNode().put("deviceAlias",alias).put("ts","20250101000000").put("pageNum",2);
        return client.send(HttpRequest.newBuilder(URI.create(base+"listDevice"))
                .header("Authorization","Bearer "+reader).header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build(),HttpResponse.BodyHandlers.ofString());
    }

    @Test @Order(2)
    void devicesByAlias() throws Exception {
        calls.clear();
        assertEquals(401,devices("camera","traffic").statusCode());
        assertEquals(400,devices("../login","reader").statusCode());
        assertTrue(calls.isEmpty());
        for (String fixture : List.of("camera:SBBM:9","kakou:KKBH:2","semaforo:DEVICE_ID:5","semaforogp:UUID:6",
                "rfid:SBBM:7","edgeBox:SBBM:8","rayVision:SBBM:9")) {
            String[] f = fixture.split(":");
            reply = "{\"statusCode\":200,\"data\":[{\""+f[1]+"\":\"a\",\"SXJLX\":\"9\",\"IS_ONLINE\":1,"
                    +"\"password\":\"hidden\"},{\"IS_ONLINE\":0},{}]}";
            var result = devices(f[0],"reader");
            assertEquals(200,result.statusCode());
            var rows = json.readTree(result.body()).required("data");
            assertEquals("a",rows.at("/0/code").asText());
            assertEquals(f[2],rows.at("/0/type").asText());
            assertEquals("S0A",rows.at("/0/status").asText());
            assertEquals("S0X",rows.at("/1/status").asText());
            assertEquals("S0W",rows.at("/2/status").asText());
            assertFalse(result.body().contains("hidden"));
            var call = calls.getLast();
            assertEquals("GET",call.method());
            assertEquals("sample-grant",call.token());
            assertEquals("/device-viid/viid/device/"+f[0],call.uri().getPath());
            assertEquals(Set.of("deviceAlias="+f[0],"ts=20250101000000","pageNum=2"),
                    Set.of(call.uri().getRawQuery().split("&")));
        }
        reply = "{\"statusCode\":200,\"data\":{}}";
        assertEquals(502,devices("camera","reader").statusCode());
        assertEquals(8,calls.size());
    }
}
