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
class ParkingAccessTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private HttpServer server;
    private ServletWebServerApplicationContext context;
    private String base;

    private volatile com.sun.net.httpserver.Headers captured;
    private volatile String method;
    private volatile int expire = 3600;
    private final List<com.sun.net.httpserver.Headers> history = new CopyOnWriteArrayList<>();

    @BeforeAll
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestURI());
                captured = exchange.getRequestHeaders();
                method = exchange.getRequestMethod();
                history.add(captured);
                byte[] bytes = (exchange.getRequestURI().getPath().equals("/api/token") ?
                        "{\"state\":10000,\"value\":{\"expire\":"+expire+",\"token\":\"session+demo\"}}" : reply).getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--pyzhbc.enabled=true","--pyzhbc.token=reader","--pyzhbc.app-id=app-demo","--pyzhbc.app-secret=secret-demo","--pyzhbc.version=1.0",
                        "--pyzhbc.base=http://127.0.0.1:" + server.getAddress().getPort());
        base = "http://127.0.0.1:" + context.getWebServer().getPort() + "/pyzhbc/";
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

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "jdParkList,park/list,parkCode","jdBerthList,berth/list,berthCode",
        "jdEquOrderList,equOrder/list,orderCode","jdPublicServiceInformation,public/service/information,parkingCnt"
    })
    void read(String route,String tail,String key) throws Exception {
        boolean page = route.endsWith("List");
        int before = calls.size();
        assertEquals(401,get(route,"wrong").statusCode());
        assertEquals(400,get(route+"?startTime=bad","reader").statusCode());
        assertEquals(before,calls.size());
        String data = "{\""+key+"\":3,\"unknown\":\"hidden\"}";
        if (page) data = "{\"pageNum\":1,\"pageSize\":5,\"total\":1,\"list\":["+data+"]}";
        reply = "{\"state\":10000,\"desc\":\"ok\",\"value\":"+data+"}";
        String path = route+"?startTime=2026-01-02%2003%3A04%3A05&token=spoof&sign=spoof&timestamp=0&page=1&size=5";
        var response = get(path,"reader");
        assertEquals(200,response.statusCode(),response.body());
        assertEquals(3,json.readTree(response.body()).at((page?"/data/list/0/":"/data/")+key).asInt(),response.body());
        assertFalse(response.body().contains("hidden"));
        assertEquals("GET",method);
        assertEquals("/api/token",calls.getFirst().getPath());
        assertEquals("/api/third/jd/"+tail,calls.getLast().getPath());
        verify(0,true,false);
        verify(calls.size()-1,false,page);
        before = calls.size();
        reply = "{\"state\":500,\"desc\":\"failed\"}";
        assertEquals("400",json.readTree(get(route,"reader").body()).path("code").asText());
        reply = "{\"state\":500,\"desc\":\"session+demo\"}";
        assertEquals(502,get(route,"reader").statusCode());
        assertEquals(before+2,calls.size());
    }

    private void verify(int index,boolean login,boolean page) throws Exception {
        var headers = history.get(index);
        assertEquals("zhht",headers.getFirst("Ourclient"));
        assertNull(headers.getFirst("Authorization"));
        assertNull(headers.getFirst("X-Parking-Session"));
        assertEquals("{\"app_id\":\"app-demo\",\"version\":\"1.0\"}",headers.getFirst("Inner-Access-Authorization"));
        var args = new HashMap<String,String>();
        for (var pair : calls.get(index).getRawQuery().split("&")) {
            var fields = pair.split("=",2);
            assertNull(args.put(fields[0],URLDecoder.decode(fields[1],UTF_8)));
        }
        String stamp = args.remove("timestamp");
        assertTrue(stamp.matches("[0-9]{13}"));
        String signature = args.remove("sign");
        var expected = new HashMap<String,String>();
        if (page) { expected.put("page","1"); expected.put("size","5"); }
        if (!login) {
            expected.put("token","session+demo");
            expected.put("startTime","2026-01-02 03:04:05");
        }
        assertEquals(expected,args);
        String canonical = "app_id=app-demo&"+(page?"page=1&size=5&":"")+(login?"":"startTime=2026-01-02 03:04:05&")
                +"timestamp="+stamp+(login?"":"&token=session+demo")+"&version=1.0secret-demo";
        assertEquals(HexFormat.of().withUpperCase().formatHex(java.security.MessageDigest.getInstance("SHA-1")
                .digest(canonical.getBytes(UTF_8))),signature);
    }

    @Test void shortGrant() throws Exception {
        context.close();
        server.stop(0);
        expire = 120;
        start();
        int count = calls.size();
        try {
            assertEquals(502,get("jdParkList","reader").statusCode());
            assertEquals(count+1,calls.size());
            assertEquals("/api/token",calls.getLast().getPath());
        } finally {
            context.close();
            server.stop(0);
            calls.clear();
            history.clear();
            expire = 3600;
            start();
        }
    }
}
