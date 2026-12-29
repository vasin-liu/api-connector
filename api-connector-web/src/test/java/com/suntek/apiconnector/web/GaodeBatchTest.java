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
class GaodeBatchTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private final List<URI> calls = new CopyOnWriteArrayList<>();
    private volatile String reply;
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
                byte[] bytes = reply.getBytes(UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        context = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--gaode.enabled=true",
                     "--gaode.base=http://127.0.0.1:" + server.getAddress().getPort(),
                     "--autonavi.enabled=true","--autonavi.token=other-reader",
                     "--autonavi.base=http://127.0.0.1:" + server.getAddress().getPort(),
                     "--autonavi.client-key=other+key","--autonavi.app-secret=other-secret",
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

    @Test
    void rejectsCallerControlledUserKey() throws Exception {
        var catalog = new WebApplication().catalog(json);
        var op = catalog.operations().stream().filter(o -> o.id().equals("gaode.peopleflowAreaQuery"))
                .findFirst().orElseThrow();
        try (var stream = getClass().getResourceAsStream(op.protocol())) {
            Object yaml = new org.yaml.snakeyaml.Yaml().load(stream);
            com.fasterxml.jackson.databind.JsonNode root = json.valueToTree(yaml);
            var instance = catalog.instances().get(op.instance());
            ProtocolCheck.check(op, instance, root);
            ((com.fasterxml.jackson.databind.node.ObjectNode) root.at("/requests/read/query/userKey"))
                    .put("secretVar","execution.secretKey");
            assertThrows(IllegalArgumentException.class, () -> ProtocolCheck.check(op, instance, root));
        }
    }

    @Test
    void customNamesChangeCanonicalOrder() throws Exception {
        var names = new AuthProfile.SignedQuery("zKey", "epoch", "mac", Set.of("aKey"));
        var mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec("secret".getBytes(UTF_8), "HmacSHA256"));
        String expected = HexFormat.of().formatHex(mac.doFinal("K42中 +K".getBytes(UTF_8)));
        assertEquals(expected, names.sign(Map.of("epoch","42","q","中 +"),"K","secret",Set.of("aKey")));
        assertThrows(IllegalArgumentException.class, () -> names.sign(Map.of("mac","x"),"K","s",Set.of()));
        assertThrows(IllegalArgumentException.class, () -> new AuthProfile.SignedQuery("k","k","sig",null));
    }

    @TestFactory
    List<DynamicTest> queries() {
        // Legacy entry, vendor path, VO fields (! integer, ? boolean), DTO shape and sample field.
        String cases = """
            customAreaFromOrToObjList /support/survey/out/routeflow/v2/customArea/fromOrToObj/list adcode,customAreaId,!fromOrTo,!type,!arriveTimeLevel,!pageNo,!pageSize page objName
            customAreaQueryCurrent /support/survey/out/custom/area/queryCurrent adcode,customAreaIds,!page,!size page name
            customAreaRouteflowList /support/survey/out/routeflow/v2/customArea/list adcode,!fromOrTo,customAreaIds,!arriveTimeLevel,!pageNo,!pageSize page name
            flowVehicleAreaRealtime /support/survey/out/flow/vehicle/area/realtime customAreaId object customAreaName
            index/districtRanking /index/districtRanking adcode,district,types,?withArea,ids,!size list name
            index/historyDistrictRanking /index/historyDistrictRanking adcode,type,dateRangeList,timePeriodList,dayType,timeGrading,customHour,?aggregate,ids,!size list name
            index/indexDistrictRanking /index/historyDistrictQuery adcode,ids,!type,dateRangeList,timePeriodList,dayType,timeGrading,customHour,?aggregate list name
            index/roadRanking /index/roadRanking adcode,!type,!roadLength,roadClass,district,ids,!size list name
            listInter /diagnosis/statics/listInter !adcode,ds,interIds list interName
            peopleflowAreaInsight /support/survey/out/peopleflow/area/insight customAreaId,profile list val
            peopleflowAreaQuery /support/survey/out/peopleflow/area/query customAreaId object time
            peopleflowGridQueryList /support/survey/out/peopleflow/grid/queryList customAreaId,!page,!size page gridName
            poiFromOrToObjLis /support/survey/out/routeflow/v2/poi/fromOrToObj/lis adcode,poiId,!fromOrTo,!type,!arriveTimeLevel,!pageNo,!pageSize page objName
            poiFromOrToObjRouteTypeDeList /support/survey/out/routeflow/v2/poi/fromOrToObj/routeTypeDe/list adcode,!fromOrTo,poiid,!type,!arriveTimeLevel,objIds,?isAggregate object objName
            predict/roadPredict /predict/roadPredict adcode,startPoint,extensions,!saturationFlag object roadName
            queryLinksShapeByIds /index/queryLinksShapeByIds adcode,!type,ids,?isRarefy,!rarefyMeter,!rarefyPointNum,?validTopology list name
            """;
        return cases.lines().map(line -> DynamicTest.dynamicTest(line.split(" ")[0],
                () -> check(line.split(" ")))).toList();
    }

    private void check(String[] c) throws Exception {
        calls.clear();
        var request = json.createObjectNode();
        boolean wrapped = c[0].startsWith("predict/") || c[0].startsWith("index/") && !c[0].equals("index/indexDistrictRanking");
        var input = wrapped ? request.putObject("data") : request;
        input.put("clientKey","fake").put("userKey","fake").put("timestamp","fake").put("digest","fake");
        var expected = new TreeMap<String,String>();
        for (String field : c[2].split(",")) {
            String name = field.replaceFirst("^[!?]", "");
            if (field.startsWith("!")) input.put(name, 12);
            else if (field.startsWith("?")) input.put(name, false);
            else input.put(name, "路 +&=" + name);
            expected.put(name, input.get(name).asText());
        }
        expected.put("clientKey","server+key");
        if (c[1].startsWith("/support/")) expected.put("userKey","server+key");
        var row = json.createObjectNode().put(c[4],"ok");
        com.fasterxml.jackson.databind.JsonNode data = switch (c[3]) {
            case "list" -> json.createArrayNode().add(row);
            case "page" -> json.createObjectNode().put("totalSize",1).set("list",json.createArrayNode().add(row));
            default -> row;
        };
        var clean = data.deepCopy();
        row.put("unexpected","drop");
        reply = json.createObjectNode().put("code",0).put("msg","ok").set("data",data).toString();
        assertEquals(401,post(c[0],request.toString(),"wrong").statusCode());
        assertTrue(calls.isEmpty());
        var response = post(c[0],request.toString(),"reader");
        assertEquals(200,response.statusCode());
        var result = json.readTree(response.body());
        assertEquals("200",result.path("code").textValue());
        assertEquals(clean,result.path("data"));
        assertEquals(1,calls.size());
        var uri = calls.get(0);
        assertEquals(c[1],uri.getPath());
        var actual = new TreeMap<String,String>();
        for (String kv : uri.getRawQuery().split("&")) {
            String[] parts = kv.split("=",2);
            assertNull(actual.put(parts[0],URLDecoder.decode(parts[1],UTF_8)));
        }
        String digest = actual.remove("digest");
        assertTrue(actual.get("timestamp").matches("[0-9]{13}"));
        expected.put("timestamp",actual.get("timestamp"));
        assertEquals(expected,actual);
        var mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec("local-secret".getBytes(UTF_8),"HmacSHA256"));
        assertEquals(HexFormat.of().formatHex(mac.doFinal(String.join("",expected.values()).getBytes(UTF_8))),digest);
        reply = "{\"code\":1,\"errmsg\":\"denied\"}";
        var error = json.readTree(post(c[0],request.toString(),"reader").body());
        assertEquals("400",error.path("code").asText());
        assertEquals("denied",error.path("message").asText());
        assertEquals(2,calls.size());
    }

    @Test
    void rejectsInvalidInputsAndCredentialEcho() throws Exception {
        calls.clear();
        assertEquals(400,post("listInter","{\"adcode\":\"bad\"}","reader").statusCode());
        assertEquals(400,post("index/roadRanking","{}","reader").statusCode());
        assertTrue(calls.isEmpty());
        reply = "{\"code\":0,\"msg\":\"local-secret\",\"data\":[]}";
        assertEquals(502,post("listInter","{}","reader").statusCode());
        assertEquals(1,calls.size());
    }

    @TestFactory
    List<DynamicTest> autoNavi() {
        String cases = """
            /diagnosis/od/topOdIndexHeatRank obj obj
            /diagnosis/od/topOdIndexRender odesc oDesc
            /diagnosis/rid/areaRidSaturationRank adcode adCode
            /diagnosis/rid/roadRidSaturationList rid rid
            /diagnosis/rid/customRidSaturationList rid rid
            /diagnosis/inter/areaInterIndexRankD fRid frid
            /diagnosis/inter/roadInterIndexListD interId interId
            /diagnosis/inter/dInterIndexDetailD fRid frid
            /diagnosis/inter/mInterIndexDetailD interId interId
            /diagnosis/rid/roadRidLinkSpeeds frid fRid
            /diagnosis/rid/odRidLinkSpeeds objId objId
            /diagnosis/od/areaHcIndex adcode adCode
            /diagnosis/od/areaCommuteIndexSelf adcode adCode
            /diagnosis/statics/listRid rid rid
            /diagnosis/statics/listInter interId interId
            /traffic-edt/congestMileRatio/history adcode adCode
            /traffic-edt/congestMileRatio/realtime name name
            """;
        return cases.lines().map(line -> DynamicTest.dynamicTest(line, () -> {
            calls.clear();
            String[] fields = line.split(" ");
            String path = "/autoNavi" + fields[0].substring(fields[0].lastIndexOf('/'));
            boolean page = path.endsWith("RankD") || path.endsWith("SaturationRank");
            boolean mile = fields[0].startsWith("/traffic-edt/");
            int size = path.endsWith("RankD") ? 23 : 10;
            String area = mile ? "adcodes" : "adcode";
            var input = json.createObjectNode().put(area,"中 +&").put("clientKey","fake")
                    .put("current",0).put("pageNum",42).put("digest","fake");
            if (page) input.put("size",size == 10 ? -1 : size);
            var rows = json.createArrayNode();
            rows.addObject().put(fields[1],"v").put("unexpected","x");
            var envelope = json.createObjectNode().put("code",0).put("msg","vendor");
            if (page) envelope.putObject("data").put("totalPage",9).put("currentPage",1).set("list",rows);
            else envelope.set("data",rows);
            reply = envelope.toString();
            assertEquals(401,post(path,input.toString(),"reader").statusCode());
            assertTrue(calls.isEmpty());
            var response = post(path,input.toString(),"other-reader");
            assertEquals(200,response.statusCode());
            var result = json.readTree(response.body());
            assertEquals("200",result.path("code").asText());
            assertEquals("处理成功",result.path("message").asText());
            var data = result.path("data");
            if (page) {
                assertEquals(size,data.path("size").asInt());
                assertEquals(9,data.path("total").asInt());
                assertEquals(1,data.path("current").asInt());
                assertEquals(0,data.path("pages").intValue());
                data = data.path("records");
            }
            assertEquals("v",data.get(0).path(fields[2]).asText());
            assertEquals(1,data.get(0).size());
            assertEquals(1,calls.size());
            assertEquals(fields[0],calls.get(0).getPath());
            var actual = new TreeMap<String,String>();
            for (String item : calls.get(0).getRawQuery().split("&")) {
                String[] kv = item.split("=",2);
                assertNull(actual.put(kv[0],URLDecoder.decode(kv[1],UTF_8)));
            }
            var expected = new TreeMap<>(Map.of(area,"中 +&","clientKey","other+key","timestamp",actual.get("timestamp")));
            if (page) {
                expected.put("pageNum","1");
                expected.put("pageSize",String.valueOf(size));
            }
            String digest = actual.remove("digest");
            assertEquals(expected,actual);
            var mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec("other-secret".getBytes(UTF_8),"HmacSHA256"));
            assertEquals(HexFormat.of().formatHex(mac.doFinal(String.join("",expected.values()).getBytes(UTF_8))),digest);
            reply = "{\"code\":3,\"msg\":\"denied\",\"data\":[]}";
            var error = json.readTree(post(path,input.toString(),"other-reader").body());
            assertEquals("400",error.path("code").asText());
            assertEquals("denied",error.path("message").asText());
            assertFalse(error.has("data"));
            assertEquals(2,calls.size());
        })).toList();
    }

    @TestFactory
    List<DynamicTest> typedQueries() {
        record Sample(String path, String uri, String input, Map<String,String> query, String data, String output) {}
        return List.of(
            new Sample("state/driving","/state/driving","{\"data\":{\"showFields\":\"road +\",\"originType\":2}}",
                Map.of("show_fields","road +","origin_type","2"),
                "{\"route\":{\"paths\":[{\"steps\":[{\"road_name\":\"路\",\"extra\":0}]}]}}",
                "{\"route\":{\"paths\":[{\"steps\":[{\"roadName\":\"路\"}]}]}}"),
            new Sample("getIndexByCoordinates","/index/tools/getIndexByCoordinates","{\"contains\":false}",
                Map.of("contains","false"),"[{}, {\"type\":3}]","[{\"type\":2},{\"type\":3}]"),
            new Sample("areaInterIndexRankD","/diagnosis/inter/areaInterIndexRankD","{\"ds\":\"20260101\",\"hh\":0}",
                Map.of("ds","20260101","hh","0"),"{\"list\":[{\"ds\":\"20260101\"}]}","{\"list\":[{\"ds\":\"20260101\"}]}"),
            new Sample("customAreaRouDistributeList","/support/survey/out/routeflow/v2/customArea/fromOrToObj/rouDistribute/list",
                "{\"objIds\":[\"x &\",\"y\"],\"userKey\":\"fake\"}",Map.of("objIds","[\"x &\",\"y\"]","userKey","server+key"),
                "{\"routeTypeRatios\":{\"type\":\"1\"}}","{\"routeTypeRatios\":{\"type\":\"1\"}}")
        ).stream().map(c -> DynamicTest.dynamicTest(c.path(), () -> {
            calls.clear();
            reply = "{\"code\":0,\"msg\":\"ok\",\"data\":"+c.data()+"}";
            assertEquals(401,post(c.path(),c.input(),"wrong").statusCode());
            assertTrue(calls.isEmpty());
            var response = post(c.path(),c.input(),"reader");
            assertEquals(200,response.statusCode());
            assertEquals(json.readTree(c.output()),json.readTree(response.body()).path("data"));
            assertEquals(1,calls.size());
            assertEquals(c.uri(),calls.get(0).getPath());
            var actual = new TreeMap<String,String>();
            for (String item : calls.get(0).getRawQuery().split("&")) {
                String[] kv = item.split("=",2);
                assertNull(actual.put(kv[0],URLDecoder.decode(kv[1],UTF_8)));
            }
            var expected = new TreeMap<>(c.query());
            expected.put("clientKey","server+key");
            expected.put("timestamp",actual.get("timestamp"));
            String digest = actual.remove("digest");
            assertEquals(expected,actual);
            var mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec("local-secret".getBytes(UTF_8),"HmacSHA256"));
            assertEquals(HexFormat.of().formatHex(mac.doFinal(String.join("",expected.values()).getBytes(UTF_8))),digest);
            reply = "{\"code\":5,\"errmsg\":\"denied\"}";
            assertEquals("400",json.readTree(post(c.path(),c.input(),"reader").body()).path("code").asText());
            assertEquals(2,calls.size());
        })).toList();
    }
}
