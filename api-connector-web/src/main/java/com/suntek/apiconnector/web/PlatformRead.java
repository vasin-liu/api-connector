package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.URI;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

import static com.suntek.apiconnector.web.OperationRegistry.*;
import static java.nio.charset.StandardCharsets.UTF_8;

final class PlatformRead {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String LOGIN = "/device-viid/viid/login";
    private static final String CATALOG = "/mdiap-app/DataAsset/Traffic/";
    private static final String ROOT = "/resourcePlatform/";
    private static final String SHARE = "getSysPlatformShareList";
    private static final String SIGNAL = "semforoInfoPage";
    private static final String SIGNAL_PATH = "/traffic-data-serv/tSignalDevicePhaseStatus/semaforoInfoPage";
    private static final Set<String> SIGNAL_KEYS = Set.of("deviceIds","deviceName","maxlat","maxlng","minlat",
            "minlng","pageNum","pageSize","xzqhs");
    private static final Map<String, String> TRAFFIC = Map.of(
            "getTrafficFlowByKkbh", "/traffic-data-serv/tTrafficFlowInput/getTrafficFlowByKkbh",
            "searchTrendTop", "/traffic-data-serv/rank/searchHotRank",
            "realTimePersonCountTop", "/traffic-data-serv/rank/rtPassengerFlowRank",
            SHARE, "/traffic-data-serv/sysPlatformShare/getSysPlatformShareList",
            "populationHeatmap", "/traffic-data-serv/rank/populationHeatmap");
    private static final Set<String> TABLES = Set.of("getCatalogTree", "getResTableByCatalog", "getResTableDetail",
            "getResTableFields", "getResTableQueryApi", "getResTableDownloadInfo", "downloadResTableData", "query");

    static boolean applies(Operation op) {
        return "RES_PLATFORM".equals(op.instance()) || "RES_TRAFFIC".equals(op.instance());
    }

    static boolean authenticated(AuthProfile profile) {
        return profile.credentials().containsKey("platformDigest");
    }

    // This legacy login consumes a lowercase MD5 value, never the original password.
    static String digest(String secret) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(secret.getBytes(UTF_8)));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("Missing platform login algorithm", unavailable);
        }
    }

    private static String upper(String value) {
        return Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }

    static boolean valid(Operation op, AuthProfile profile, JsonNode root) {
        if (!applies(op) || !op.path().startsWith(ROOT)) return false;
        String name = op.path().substring(ROOT.length());
        boolean devices = name.equals("listDevice");
        boolean signal = devices || name.equals(SIGNAL);
        boolean post = signal || name.equals(SHARE);
        boolean login = TABLES.contains(name) || signal;
        boolean query = name.equals("query") || name.equals(SHARE);
        if (!(post ? "POST" : "GET").equals(op.method())) return false;
        if (post && (op.parameters().size() != 1 || op.parameters().getFirst().source() != Source.BODY
                || !"payload".equals(op.parameters().getFirst().variable()) || op.inputProjection() == null)) return false;
        if (login != op.instance().equals("RES_PLATFORM") || login != authenticated(profile)
                || (!login && !TRAFFIC.containsKey(name)) || profile.signature() != null || profile.session() != null
                || profile.signedQuery() != null || root.path("requests").size() != (login ? 2 : 1)) return false;
        var request = root.at("/requests/read");
        var business = root.at("/flows/business/steps");
        String path = devices ? "/device-viid/viid/device/{execution.deviceAlias}" : signal ? SIGNAL_PATH : login ? CATALOG + upper(name) : TRAFFIC.get(name);
        String tokenHeader = signal ? "token" : "x_auth_token";
        if (!("{execution.baseUrl}"+path).equals(request.path("url").asText())
                || !(query ? "POST" : "GET").equals(request.path("method").asText())
                || !"{execution.callId}".equals(request.at("/headers/X-Internal-Call").asText())
                || request.path("headers").size() != (login ? 2 : 1) + (query ? 1 : 0)
                || business.size() != 1 || !"read".equals(business.at("/0/request").asText())
                || request.at("/replay/maxAttempts").asInt() != (login ? 2 : 1)
                || request.at("/replay/allowAutomaticReplay").asBoolean() != login) return false;
        if (query) {
            if (request.has("query") || !"jsonBody".equals(request.at("/body/pipeline").asText())
                    || !"{execution.payload}".equals(business.at("/0/input/object").asText())
                    || !"application/json".equals(request.at("/headers/Content-Type").asText())) return false;
        } else if (signal) {
            var keys = devices ? PlatformDevices.KEYS : SIGNAL_KEYS;
            if (request.has("body") || request.path("query").size() != keys.size()
                    || op.inputProjection().size() != keys.size()) return false;
            for (String key : keys) {
                if (!op.inputProjection().has(key)
                        || !("{execution."+key+"}").equals(request.path("query").path(key).path("template").asText()))
                    return false;
            }
        } else {
            if (request.has("body") || request.path("query").size() != op.parameters().size()) return false;
            for (var p : op.parameters()) {
                if (p.source() != Source.QUERY || !p.variable().equals(p.name())
                        || !("{execution."+p.name()+"}").equals(request.path("query").path(p.name()).path("template").asText()))
                    return false;
            }
        }
        if (!login) return profile.credentials().isEmpty() && !root.has("session") && !root.path("flows").has("authentication");
        var grant = root.at("/requests/login");
        var steps = root.at("/flows/authentication/steps");
        return profile.credentials().keySet().equals(Set.of("platformUser","platformDigest"))
                && profile.credentials().get("platformUser").queryEncoded()
                && !profile.credentials().get("platformDigest").queryEncoded()
                && profile.headers().size() == 3 && profile.headers().containsAll(Set.of("x_auth_token","Content-Type","token"))
                && ("{execution.baseUrl}"+LOGIN).equals(grant.path("url").asText())
                && "POST".equals(grant.path("method").asText()) && grant.path("headers").size() == 2
                && "application/json".equals(grant.at("/headers/Content-Type").asText())
                && "{execution.callId}".equals(grant.at("/headers/X-Internal-Call").asText())
                && grant.path("query").size() == 2 && grant.at("/replay/maxAttempts").asInt() == 1
                && !grant.at("/replay/allowAutomaticReplay").asBoolean(true)
                && "execution.platformDigest".equals(grant.at("/query/password/secretVar").asText())
                && "execution.platformUser".equals(grant.at("/query/userId/secretVar").asText())
                && "QUERY".equals(grant.at("/query/password/sink").asText())
                && "QUERY".equals(grant.at("/query/userId/sink").asText())
                && "nullBody".equals(grant.at("/body/pipeline").asText())
                && "null".equals(root.at("/variables/loginJson/value").textValue())
                && "global.loginJson".equals(root.at("/pipelines/nullBody/nodes/0/config/parts/0/var").asText())
                && "session.token".equals(request.at("/headers/"+tokenHeader+"/secretVar").asText())
                && "HEADER".equals(request.at("/headers/"+tokenHeader+"/sink").asText())
                && root.at("/session/loginBeforeBusiness").asBoolean() && "24h".equals(root.at("/session/ttl").asText())
                && steps.size() == 4 && "login".equals(steps.at("/2/request").asText())
                && "platformUser.value".equals(steps.at("/0/assign/execution.platformUser/credential").asText())
                && "platformDigest.value".equals(steps.at("/1/assign/execution.platformDigest/credential").asText())
                && "secret".equals(steps.at("/3/extract/from/as").asText())
                && "session.token".equals(steps.at("/3/extract/to").asText())
                && business.at("/0/transitions/0/when/status").asInt() == 401
                && "REPLAY_REQUEST".equals(business.at("/0/transitions/0/then").asText());
    }

    static void bind(Operation op, RequestInputs inputs, ObjectMapper json) {
        var values = inputs.values();
        if (op.path().equals(ROOT+"listDevice")) {
            PlatformDevices.bind(inputs);
            return;
        }
        if (op.path().equals(ROOT+SHARE)) {
            var input = inputs.objects().get("payload");
            long current = input.path("current").asLong();
            long size = input.path("size").asLong();
            var payload = json.createObjectNode().put("pageNum",current > 0 ? current : 1)
                    .put("pageSize",size > 0 ? size : 10);
            if (input.hasNonNull("keyword")) payload.set("keyword",input.get("keyword"));
            inputs.objects().put("payload",payload);
            return;
        }
        if (op.path().equals(ROOT+SIGNAL)) {
            var input = inputs.objects().remove("payload");
            for (String key : SIGNAL_KEYS) {
                var field = input.path(key);
                String value = field.asText("");
                if (field.isArray()) {
                    var ids = new StringJoiner(",");
                    for (var id : field) {
                        if (!id.isTextual()) throw new IllegalArgumentException("Invalid ID list");
                        ids.add(id.textValue());
                    }
                    value = ids.toString();
                } else if (field.isNumber() && (key.endsWith("lat") || key.endsWith("lng"))) {
                    if (!Double.isFinite(field.doubleValue())) throw new IllegalArgumentException("Invalid coordinate");
                    value = Double.toString(field.doubleValue());
                } else if (key.startsWith("page") && !field.isMissingNode() && !field.canConvertToInt()) {
                    throw new IllegalArgumentException("Invalid integer");
                }
                values.put(key,value);
            }
            return;
        }
        if (op.path().equals(ROOT+"query")) {
            ObjectNode payload = json.createObjectNode();
            for (String key : List.of("id","pageNum","pageSize")) payload.put(upper(key),values.remove(key));
            inputs.objects().put("payload",payload);
            return;
        }
        for (var p : op.parameters()) {
            String key = p.variable();
            String value = values.getOrDefault(key,"");
            if (key.equals("latitude") || key.equals("longitude")) {
                if (!value.isBlank()) {
                    double coordinate = Double.parseDouble(value);
                    if (!Double.isFinite(coordinate)) throw new IllegalArgumentException("Invalid coordinate");
                    value = Double.toString(coordinate);
                } else value = "";
            }
            if ((key.equals("beginTime") || key.equals("endTime")) && value.isBlank()) value = "";
            values.put(key,value);
        }
    }

    private static JsonNode field(JsonNode source, String name) {
        return source.has(name) ? source.path(name) : source.path(upper(name));
    }

    private static boolean success(JsonNode body) {
        JsonNode status = field(body,"statusCode");
        if (!status.isTextual() && !status.isIntegralNumber()) throw new IllegalArgumentException("Missing status");
        return "200".equals(status.asText());
    }

    static byte[] check(URI target, Map<String,List<String>> headers, byte[] bytes, AuthBinding auth) {
        if (!LOGIN.equals(target.getRawPath())) {
            headers.forEach((name, values) -> {
                if (name.equalsIgnoreCase("x_auth_token") || name.equalsIgnoreCase("token"))
                    for (var token : values) DirectoryGrant.rejectTokenEcho(bytes, token);
            });
            return bytes;
        }
        try {
            JsonNode body = JSON.readTree(bytes);
            if (body == null || !success(body)) return "{\"ok\":false}".getBytes(UTF_8);
            var token = field(body,"data");
            if (!token.isTextual() || !token.textValue().matches("[!-~]+") || auth.echoed(token))
                throw new IllegalArgumentException("Invalid resource platform grant");
            return JSON.createObjectNode().put("ok",true).set("token",token).toString().getBytes(UTF_8);
        } catch (IOException failure) {
            throw new IllegalArgumentException("Invalid login response");
        }
    }

    private static void normalize(JsonNode value, JsonNode schema, boolean tree, int depth) {
        if (depth > 64) throw new IllegalArgumentException("Invalid directory depth");
        if (schema.isArray() && value.isArray()) {
            for (JsonNode item : value) normalize(item, schema.get(0), tree, depth + 1);
        } else if (schema.isObject() && value instanceof ObjectNode object) {
            schema.fieldNames().forEachRemaining(key -> {
                JsonNode v = field(object,key);
                if (v.isMissingNode()) return;
                if (tree && key.equals("subCatalogs") && !v.isNull()) {
                    if (!v.isArray()) throw new IllegalArgumentException("Invalid child catalogs");
                    var children = JSON.createArrayNode();
                    for (var child : v) {
                        normalize(child,schema,true,depth+1);
                        children.add(OperationRegistry.project(JSON,child,schema,true));
                    }
                    object.set(key,children);
                } else {
                    normalize(v,schema.path(key),tree,depth+1);
                    object.set(key,v);
                }
            });
        }
    }

    static JsonNode response(ObjectMapper json, Operation op, JsonNode body) {
        if (body == null || !body.isObject()) throw new IllegalArgumentException("Invalid platform response");
        var result = json.createObjectNode().put("ok",success(body));
        if (!result.path("ok").asBoolean()) {
            return result.put("message",field(body,"opDesc").asText("请求失败"));
        }
        JsonNode data = field(body,"data");
        if (!data.isContainerNode()) throw new IllegalArgumentException("Missing platform data");
        if (op.path().equals(ROOT+SHARE) || op.path().equals(ROOT+"getResTableByCatalog") || op.path().equals(ROOT+"query")) {
            var page = json.createObjectNode().put("pages",0);
            for (String key : List.of("pageNum","pageSize","total")) {
                var n = field(body,key);
                if (!n.isIntegralNumber() || n.asLong() < 0) throw new IllegalArgumentException("Invalid paging");
                page.set(switch (key) { case "pageNum" -> "current"; case "pageSize" -> "size"; default -> "total"; },n);
            }
            page.set("records",data);
            data = page;
        }
        normalize(data, op.projection(), op.path().equals(ROOT+"getCatalogTree"), 0);
        return result.set("data",data);
    }
}
