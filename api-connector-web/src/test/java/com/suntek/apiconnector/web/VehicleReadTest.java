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
class VehicleReadTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
    private volatile com.sun.net.httpserver.Headers captured;
    private volatile String method, payload;
    private HttpServer stub;
    private ServletWebServerApplicationContext app;
    private String url;

    private final List<String> logins = new CopyOnWriteArrayList<>();
    private volatile boolean unsupported;
    private volatile boolean leaked;
    @BeforeAll void start() throws Exception {
        stub = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        stub.createContext("/", exchange -> {
            try (exchange) {
                if (exchange.getRequestURI().getPath().equals("/videoService/accounts/authorize")) {
                    leaked |= exchange.getRequestHeaders().containsKey("X-Subject-Token");
                    String login = new String(exchange.getRequestBody().readAllBytes(),UTF_8);
                    logins.add(login);
                    boolean signed = json.readTree(login).has("signature");
                    String challenge = "{\"realm\":\"test-realm\",\"randomKey\":\"test-random-key\",\"encryptType\":\"MD5\""
                            + (unsupported ? ",\"method\":\"other\"}" : "}");
                    byte[] bytes = (signed ? "{\"token\":\"test-token\",\"duration\":86400}" : challenge).getBytes(UTF_8);
                    exchange.sendResponseHeaders(signed ? 200 : 401,bytes.length);
                    exchange.getResponseBody().write(bytes);
                    return;
                }
                calls.add(exchange.getRequestURI());
                captured = exchange.getRequestHeaders();
                method = exchange.getRequestMethod();
                payload = new String(exchange.getRequestBody().readAllBytes(),UTF_8);
                byte[] bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        stub.start();
        app = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
            .run("--server.port=0","--pilot.enabled=false","--vehicles.enabled=true","--vehicles.token=reader",
                 "--vehicles.username=test-user","--vehicles.password=test-pass","--vehicles.base=http://127.0.0.1:"+stub.getAddress().getPort());
        url = "http://127.0.0.1:"+app.getWebServer().getPort()+"/trafficDaHua/";
    }

    @AfterAll void stop() {
        if (app != null) app.close();
        if (stub != null) stub.stop(0);
        client.close();
    }

    private HttpResponse<String> post(String name, String token, String body) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(url+name))
            .timeout(Duration.ofSeconds(15)).header("Content-Type","application/json")
            .header("Authorization","Bearer "+token).POST(HttpRequest.BodyPublishers.ofString(body)).build(),
            HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> request(String path, String token, String body) throws Exception {
        if (body != null) return post(path,token,body);
        return client.send(HttpRequest.newBuilder(URI.create(url+path)).timeout(Duration.ofSeconds(15))
                .header("Authorization","Bearer "+token).GET().build(),HttpResponse.BodyHandlers.ofString());
    }

    @TestFactory List<DynamicTest> devices() {
        String routes = """
                videoService/devicesManager/deviceTree
                videoService/devicesManager/searchDevices
                videoService/devicesManager/deviceAllOrg
                videoService/devicesManager/roles/userOrgTypes
                videoService/devicesManager/devicesInfo
                gretrieval/vehicle/carSeries
                jg/vehicleStatistic/carStatistic/vehicleStatistic
                """;
        return routes.lines().map(path -> DynamicTest.dynamicTest(path,() -> {
            calls.clear();
            logins.clear();
            String suffix = path.substring(path.lastIndexOf('/')+1);
            String query = switch (suffix) {
                case "deviceTree","searchDevices" -> "?keyWord=a%2Bb&page=3";
                case "deviceAllOrg" -> "?needXpathName=true";
                default -> "";
            };
            String body = switch (suffix) {
                case "devicesInfo" -> "{\"deviceCodes\":[\"d\"]}";
                case "carSeries" -> "{\"manufacturerCode\":\"c\",\"modelCode\":\"m\"}";
                case "vehicleStatistic" -> "{\"top\":5}";
                default -> null;
            };
            reply = switch (suffix) {
                case "devicesInfo" -> "{\"devices\":[{\"name\":\"device\",\"password\":\"sensitive\",\"units\":[{\"unitType\":1}]}]}";
                case "userOrgTypes" -> "{\"orgs\":[{\"orgName\":\"org\"}]}";
                case "vehicleStatistic" -> "{\"cltj09-1\":3,\"results\":[{\"statisticTime\":\"t\"}]}";
                case "deviceTree" -> "{\"results\":[{\"name\":\"a\",\"children\":[{\"name\":\"b\",\"extra\":1}]}]}";
                case "searchDevices" -> "{\"currentPage\":3,\"results\":[{\"deviceName\":\"a\"}]}";
                case "deviceAllOrg" -> "{\"results\":[{\"orgCode\":\"a\"}]}";
                default -> "{\"results\":[{\"manufacturerName\":\"a\"}]}";
            };
            assertEquals(401,request(path+query,"wrong",body).statusCode());
            assertTrue(logins.isEmpty());
            assertTrue(calls.isEmpty());
            var response = request(path+query,"reader",body);
            assertEquals(200,response.statusCode(),response.body());
            assertEquals(2,logins.size());
            assertEquals(1,calls.size());
            assertEquals("/"+path,calls.getFirst().getPath());
            assertEquals("test-token",captured.getFirst("X-Subject-Token"));
            if (body == null || suffix.equals("carSeries")) {
                assertEquals("GET",method);
                if (suffix.equals("carSeries")) query = "?manufacturerCode=c&modelCode=m";
                if (query.isEmpty()) assertNull(calls.getFirst().getQuery());
                else assertEquals(Set.of(query.substring(1).split("&")),Set.of(calls.getFirst().getRawQuery().split("&")));
            } else {
                assertEquals("POST",method);
                assertEquals(json.readTree(body),json.readTree(payload));
            }
            var data = json.readTree(response.body()).path("data");
            assertFalse(response.body().contains("sensitive") || response.body().contains("extra"));
            switch (suffix) {
                case "devicesInfo" -> assertEquals(1,data.at("/devices/0/units/0/unitType").asInt());
                case "userOrgTypes" -> assertEquals("org",data.at("/orgs/0/orgName").asText());
                case "vehicleStatistic" -> assertEquals(3,data.path("cltj09-1").asInt());
                case "deviceTree" -> assertEquals("b",data.at("/results/0/children/0/name").asText());
                case "searchDevices" -> assertEquals(3,data.path("currentPage").asInt());
                case "deviceAllOrg" -> assertEquals("a",data.at("/results/0/orgCode").asText());
                default -> assertEquals("a",data.at("/results/0/manufacturerName").asText());
            }
            reply = "{\"code\":47,\"message\":\"denied\"}";
            assertEquals("47",json.readTree(request(path,"reader",body).body()).path("code").asText());
            assertEquals(2,calls.size());
        })).toList();
    }

    @TestFactory List<DynamicTest> pages() {
        String names = """
                jg/trafficVehicle/illegal/queryList recordId
                jg/trafficVehicle/nonMotorIllegal/queryList recordId
                jg/trafficVehicle/illegal/speed/records id
                jg/trafficVehicle/multiIllegal carNumType
                jg/trafficVehicle/illegalLib recordId
                jg/eventdetect/v1/trafficevent/trafficeventpagelist recordId
                """;
        return names.lines().map(line -> DynamicTest.dynamicTest(line,() -> {
            var fields = line.split(" ");
            String path = fields[0];
            boolean event = path.endsWith("pagelist");
            boolean query = !event && !path.endsWith("records");
            boolean motor = path.endsWith("/illegal/queryList") || path.endsWith("illegalLib");
            calls.clear();
            logins.clear();
            String body = event ? "{\"pageNum\":6,\"pageSize\":7}" : "{\"page\":99,\"pageSize\":99}";
            assertEquals(401,post(path,"bad",body).statusCode());
            if (!event) assertEquals(400,post(path+"?page=x","reader",body).statusCode());
            assertTrue(calls.isEmpty());
            assertTrue(logins.isEmpty());
            var row = json.createObjectNode().put(fields[1],"value").put("extra",1);
            if (motor) row.put("imageList","[{\"imgType\":2,\"hidden\":1}]");
            reply = "{\"totalCount\":1,\"results\":["+row+"]}";
            var response = post(path,"reader",body);
            assertEquals(200,response.statusCode(),response.body());
            assertEquals(2,logins.size());
            assertEquals(1,calls.size());
            assertEquals("/"+path,calls.getFirst().getPath());
            assertEquals("test-token",captured.getFirst("X-Subject-Token"));
            var data = json.readTree(response.body()).at("/data/results/0");
            assertEquals("value",data.path(fields[1]).asText());
            assertFalse(data.has("extra"));
            if (motor) {
                assertEquals(2,data.at("/imageList/0/imgType").asInt());
                assertFalse(data.at("/imageList/0").has("hidden"));
            }
            assertEquals(event ? 6 : 1,json.readTree(payload).path(event?"pageNum":"page").asInt());
            assertEquals(event ? 7 : 20,json.readTree(payload).path("pageSize").asInt());
            if (query) assertEquals(Set.of("page=1","pageSize=20"),Set.of(calls.getFirst().getQuery().split("&")));
            else assertNull(calls.getFirst().getQuery());
            reply = "{\"code\":45,\"message\":\"bad\"}";
            var failure = post(path+"?page=3&pageSize=5","reader",body);
            assertEquals("45",json.readTree(failure.body()).path("code").asText());
            if (!event) assertEquals(3,json.readTree(payload).path("page").asInt());
            if (query) assertEquals(Set.of("page=3","pageSize=5"),Set.of(calls.getLast().getQuery().split("&")));
            assertEquals(2,calls.size());
        })).toList();
    }

    @TestFactory List<DynamicTest> vehicleReads() {
        String names = """
                jg/trafficVehicle/illegal/count
                jg/trafficVehicle/nonMotorIllegal/count
                gretrieval/vehicle/count
                gretrieval/nonMotoVehicle/count
                gretrieval/vehicle/query
                gretrieval/nonMotoVehicle/query
                """;
        return names.lines().map(name -> DynamicTest.dynamicTest(name,() -> {
            calls.clear();
            logins.clear();
            boolean query = name.endsWith("query");
            boolean wrapped = name.startsWith("gretrieval");
            String body = wrapped ? "{\"condition\":{\"channelCodes\":[\"c\"],\"secret\":1}}"
                    : "{\"channelCodes\":[\"c\"],\"secret\":1}";
            assertEquals(401,post(name,"wrong",body).statusCode());
            if (wrapped) assertEquals(400,post(name,"reader","{}").statusCode());
            assertTrue(logins.isEmpty());
            assertTrue(calls.isEmpty());
            if (name.equals("jg/trafficVehicle/illegal/count")) {
                unsupported = true;
                assertEquals(502,post(name,"reader",body).statusCode());
                unsupported = false;
                assertEquals(1,logins.size());
                assertTrue(calls.isEmpty());
                logins.clear();
                Thread.sleep(Duration.ofMillis(5100));
            }
            reply = query ? "{\"code\":\"0\",\"totalCount\":1,\"results\":[{\"recordId\":\"r\",\"extra\":1}]}"
                    : "{\"totalCount\":8}";
            var result = post(name,"reader",body);
            assertEquals(200,result.statusCode(),result.body());
            assertEquals(2,logins.size());
            assertFalse(leaked);
            assertEquals(json.readTree("{\"userName\":\"test-user\",\"clientType\":\"web\"}"),json.readTree(logins.getFirst()));
            var signed = json.readTree(logins.getLast());
            assertEquals(6,signed.size());
            assertEquals("c11f8ffa3cd99605a9f23331c512b8b2",signed.path("signature").asText());
            assertEquals(86400,signed.path("expiredTime").asInt());
            assertEquals(1,calls.size());
            assertEquals("/"+name,calls.getFirst().toString());
            assertEquals("test-token",captured.getFirst("X-Subject-Token"));
            assertEquals("V1.0",captured.getFirst("X-Api-Version"));
            assertEquals("application/json;charset=UTF-8",captured.getFirst("Content-Type"));
            assertFalse(payload.contains("secret") || payload.contains("test-pass"));
            var sent = json.readTree(payload);
            assertEquals("c",sent.at(wrapped ? "/condition/channelCodes/0":"/channelCodes/0").asText());
            if (wrapped) {
                assertEquals(1,sent.path("page").asInt());
                assertEquals(1000,sent.path("pageSize").asInt());
            }
            var data = json.readTree(result.body()).path("data");
            if (query) assertEquals("r",data.at("/results/0/recordId").asText());
            else assertEquals(8,data.path("totalCount").asInt());
            assertFalse(result.body().contains("extra"));
            reply = "{\"code\":42,\"message\":\"denied\"}";
            assertEquals("42",json.readTree(post(name,"reader",body).body()).path("code").asText());
            reply = "{\"code\":42,\"message\":\"test-token\"}";
            assertEquals(502,post(name,"reader",body).statusCode());
            assertEquals(2,logins.size());
            assertEquals(3,calls.size());
        })).toList();
    }
}
