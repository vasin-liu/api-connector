package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.util.*;
import java.io.IOException;

final class VehicleChallenge {
    private static final String INSERT = "/jg/trafficVehicle/illegalLib/insert";
    private static final String DELETE = "/jg/eventdetect/v1/trafficevent/deletetrafficevent";
    private static final Map<String,String> WRITES = Map.of(INSERT,"VEHICLE_INSERT",DELETE,"VEHICLE_DELETE");
    private static final String LOGIN = "/videoService/accounts/authorize";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String DIRECTORY = "/videoService/devicesManager/";
    private static final String SERIES = "/gretrieval/vehicle/carSeries";
    private static final String STATISTICS = "/jg/vehicleStatistic/carStatistic/vehicleStatistic";
    private static final Set<String> GET = Set.of(DIRECTORY+"deviceTree",DIRECTORY+"searchDevices",
            DIRECTORY+"roles/userOrgTypes",DIRECTORY+"deviceAllOrg",SERIES);
    private static final Set<String> PAGED = Set.of("/jg/trafficVehicle/illegal/queryList",
            "/jg/trafficVehicle/nonMotorIllegal/queryList","/jg/trafficVehicle/multiIllegal",
            "/jg/trafficVehicle/illegalLib","/jg/trafficVehicle/illegal/speed/records");
    private static final Set<String> ROUTES = Set.of(DIRECTORY+"devicesInfo",STATISTICS,"/jg/eventdetect/v1/trafficevent/trafficeventpagelist","/jg/trafficVehicle/illegal/count",
            "/jg/trafficVehicle/nonMotorIllegal/count","/gretrieval/vehicle/count",
            "/gretrieval/nonMotoVehicle/count","/gretrieval/vehicle/query","/gretrieval/nonMotoVehicle/query");

    static boolean valid(OperationRegistry.Operation op,JsonNode root) {
        if (!op.path().startsWith("/trafficDaHua/")) return false;
        String route = op.path().substring("/trafficDaHua".length());
        boolean get = GET.contains(route);
        boolean write = WRITES.containsKey(route);
        if (!WRITES.getOrDefault(route,"VEHICLES").equals(op.instance())) return false;
        if ((!write && !ROUTES.contains(route) && !PAGED.contains(route) && !get)
                || !(get && !route.equals(SERIES) ? "GET" : "POST").equals(op.method())
                || (op.method().equals("POST") && op.inputProjection() == null) || !root.at("/session/loginBeforeBusiness").asBoolean()
                || root.path("requests").size() != 3) return false;
        for (String login : List.of("challengeAuthorize","tokenAuthorize")) {
            var request = root.path("requests").path(login);
            if (!("{execution.baseUrl}"+LOGIN).equals(request.path("url").asText())
                    || request.path("headers").has("X-Subject-Token")
                    || request.at("/replay/maxAttempts").asInt() != 1) return false;
        }
        var auth = root.at("/flows/authentication/steps");
        if (!JSON.valueToTree(List.of("userName","clientType")).equals(auth.at("/1/input/fields"))
                || !JSON.valueToTree(List.of("userName","clientType","signature","randomKey","encryptType","expiredTime"))
                        .equals(auth.at("/11/input/fields"))) return false;
        var request = root.at(write ? "/requests/vehicleWrite" : "/requests/vehicleRead");
        if (write) {
            var steps = root.at("/flows/business/steps");
            var transitions = steps.at("/0/transitions");
            if (steps.size() != 1 || !"vehicleWrite".equals(steps.at("/0/request").asText())
                    || request.at("/replay/maxAttempts").asInt() != 1
                    || request.at("/replay/allowAutomaticReplay").asBoolean(true)
                    || !"UNSAFE".equals(request.at("/replay/replayability").asText())
                    || !"FAIL".equals(root.at("/policy/onUnknownOutcome").asText())
                    || transitions.size() != 1 || transitions.at("/0/when/status").asInt() != 200
                    || !"SUCCESS".equals(transitions.at("/0/action").asText())) return false;
        }
        if (get) {
            var args = request.path("query");
            Set<String> names = new HashSet<>();
            if (route.equals(SERIES)) names.addAll(Set.of("manufacturerCode","modelCode"));
            else op.parameters().forEach(p -> names.add(p.variable()));
            return ("{execution.baseUrl}"+route).equals(request.path("url").asText())
                    && "GET".equals(request.path("method").asText()) && !request.has("body")
                    && "session.token".equals(request.at("/headers/X-Subject-Token/secretVar").asText())
                    && args.size() == names.size() && names.stream().allMatch(k ->
                        ("{execution."+k+"}").equals(args.path(k).path("template").asText()));
        }
        boolean query = PAGED.contains(route) && !route.endsWith("/records");
        if (query && (!"{execution.page}".equals(request.at("/query/page").asText())
                || !"{execution.pageSize}".equals(request.at("/query/pageSize").asText()))) return false;
        if (!query && request.has("query")) return false;
        return ("{execution.baseUrl}"+route).equals(request.path("url").asText())
                && "POST".equals(request.path("method").asText())
                && "session.token".equals(request.at("/headers/X-Subject-Token/secretVar").asText())
                && "{execution.payload}".equals(root.at("/flows/business/steps/0/input/object").asText());
    }

    static void page(OperationRegistry.Operation op,RequestInputs inputs,
                     org.springframework.web.servlet.function.ServerRequest request) {
        if (!PAGED.contains(op.path().substring("/trafficDaHua".length()))) return;
        var body = (ObjectNode)inputs.objects().get("payload");
        for (String key : List.of("page","pageSize")) {
            String value = request.servletRequest().getParameter(key);
            int number = value == null || value.isEmpty() ? (key.equals("page") ? 1 : 20) : Integer.parseInt(value.trim());
            body.put(key,number);
            if (!op.path().endsWith("/records")) inputs.values().put(key,Integer.toString(number));
        }
    }

    static void prepare(OperationRegistry.Operation op,RequestInputs inputs) {
        if (op.path().endsWith(DELETE)) {
            var ids = inputs.objects().get("payload").path("recordId");
            if (!ids.isArray() || ids.isEmpty()) throw new IllegalArgumentException("Missing records");
            for (var id : ids) if (!id.isTextual() || id.asText().isBlank()) throw new IllegalArgumentException("Invalid record");
        }
        if (op.path().endsWith(SERIES)) {
            var filter = inputs.objects().remove("payload");
            for (String key : List.of("manufacturerCode","modelCode"))
                inputs.values().put(key,filter.path(key).asText(""));
            return;
        }
        if (op.method().equals("GET")) {
            for (var parameter : op.parameters()) inputs.values().putIfAbsent(parameter.variable(),"");
            String xpath = inputs.values().get("needXpathName");
            if (xpath != null && !xpath.isEmpty()) {
                if (!Set.of("true","false").contains(xpath.toLowerCase(Locale.ROOT))) throw new IllegalArgumentException();
                inputs.values().put("needXpathName",xpath.toLowerCase(Locale.ROOT));
            }
            return;
        }
        if (!op.path().contains("/gretrieval/")) return;
        var body = (ObjectNode)inputs.objects().get("payload");
        if (!body.path("condition").isObject()) throw new IllegalArgumentException("Missing condition");
        if (!body.hasNonNull("page")) body.put("page",1);
        if (!body.hasNonNull("pageSize")) body.put("pageSize",1000);
    }

    static void check(URI uri, Map<String,List<String>> headers,int status,byte[] bytes) {
        if (LOGIN.equals(uri.getRawPath())) {
            try {
                var response = JSON.readTree(bytes);
                if (status == 401 && (response.has("method") || response.path("randomKey").asText("").isBlank()
                        || response.path("realm").asText("").isBlank()))
                    throw new IllegalArgumentException("Unsupported challenge");
                if (status == 200 && response.path("token").asText("").isBlank())
                    throw new IllegalArgumentException("Invalid login");
            } catch (IOException invalid) {
                throw new IllegalArgumentException("Invalid authorization response");
            }
        } else {
            headers.forEach((name,values) -> {
                if (name.equalsIgnoreCase("X-Subject-Token"))
                    values.forEach(token -> DirectoryGrant.rejectTokenEcho(bytes,token));
            });
        }
    }

    static JsonNode read(ObjectMapper json,OperationRegistry.Operation op,JsonNode source) {
        if (op.path().endsWith(DELETE) && (source.isMissingNode() || source.isBoolean() && source.asBoolean()))
            return json.createObjectNode().put("code","200").put("message","处理成功").put("data",true);
        if (!(source instanceof ObjectNode body)) throw new IllegalArgumentException("Invalid response");
        var result = json.createObjectNode();
        if (body.hasNonNull("code")) {
            int code = Integer.parseInt(body.get("code").asText());
            if (code != 0) return result.put("code",Integer.toString(code)).put("message",body.path("message").asText(""));
            body.put("code",code);
        }
        if (op.path().endsWith(DELETE) || op.path().endsWith(INSERT)) {
            if (body.has("success") && !body.path("success").asBoolean())
                return result.put("code","400").put("message",body.path("message").asText("处理失败"));
            if (!body.hasNonNull("code") && !(op.path().endsWith(DELETE) && body.path("success").asBoolean()))
                throw new IllegalArgumentException("Missing write acknowledgement");
            result.put("code","200").put("message","处理成功");
            if (op.path().endsWith(DELETE)) return result.put("data",true);
            var data = (ObjectNode)OperationRegistry.project(json,body,op.projection(),true);
            data.put("success",true);
            result.set("data",data);
            return result;
        }
        if (op.path().endsWith("/devicesInfo") || op.path().endsWith("/userOrgTypes") || op.path().endsWith(STATISTICS)) {
            String field = op.path().endsWith("/devicesInfo") ? "devices" : op.path().endsWith("/userOrgTypes") ? "orgs" : "results";
            if (!body.path(field).isArray()) throw new IllegalArgumentException("Missing records");
            result.put("code","200").put("message","处理成功").set("data",OperationRegistry.project(json,body,op.projection(),true));
            return result;
        }
        boolean count = op.path().endsWith("/count");
        if (count ? !body.path("totalCount").isIntegralNumber() : !body.path("results").isArray())
            throw new IllegalArgumentException("Missing vehicle data");
        if (op.path().endsWith("/illegal/queryList") || op.path().endsWith("/illegalLib")) {
            for (var row : body.path("results")) {
                if (!(row instanceof ObjectNode record)) throw new IllegalArgumentException("Invalid record");
                var images = row.path("imageList");
                if (images.isTextual() && !images.asText().isBlank()) {
                    try {
                        record.set("imageList",json.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                                .readTree(images.asText()));
                    } catch (IOException invalid) {
                        throw new IllegalArgumentException("Invalid image list");
                    }
                } else if (!images.isArray()) record.remove("imageList");
            }
        }
        var projected = (ObjectNode)OperationRegistry.project(json,body,op.projection(),true);
        if (op.path().endsWith("/deviceTree"))
            projected.set("results",tree(json,body.path("results"),op.projection().path("results"),0));
        projected.put("success",true);
        result.put("code","200").put("message","处理成功").set("data",projected);
        return result;
    }

    private static JsonNode tree(ObjectMapper json,JsonNode nodes,JsonNode schema,int depth) {
        if (depth > 64 || !nodes.isArray()) throw new IllegalArgumentException("Invalid device tree");
        var filtered = OperationRegistry.project(json,nodes,schema,true);
        for (int i=0; i<nodes.size(); i++) {
            if (!nodes.get(i).isObject()) throw new IllegalArgumentException("Invalid device");
            if (nodes.get(i).hasNonNull("children"))
                ((ObjectNode)filtered.get(i)).set("children",tree(json,nodes.get(i).get("children"),schema,depth+1));
        }
        return filtered;
    }
}
