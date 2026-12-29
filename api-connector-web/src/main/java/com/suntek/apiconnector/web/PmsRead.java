package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static java.nio.charset.StandardCharsets.UTF_8;

final class PmsRead {
    private static final String IMAGE = "/hikvision/pms/getVehicleImage";
    private static final String V35 = "/hikvision/pms/getVehicleImageV35";
    private static final String INFO = "/hikvision/pms/getParkingInfo";
    private static final String PAGE = "/hikvision/pms/getVehicleInOutRecordPage";
    private static final String PASS = "/hikvision/pms/getPassVehicle";
    private static final Map<String,List<String>> ORDER = Map.of(
            IMAGE,List.of(), V35,List.of("uniqueNo","picType"),
            INFO,List.of(),
            PAGE,List.of("pageNo","pageSize","plateNo","cardNo","beginTime","endTime","direction","specialPass"),
            PASS,List.of("syncTime","direction"));
    private static final Set<String> INTEGER = Set.of("pageNo","pageSize","direction","specialPass","picType");

    private PmsRead() {}

    static boolean enabled(AuthProfile profile) {
        return profile.credentials().keySet().equals(Set.of("appkey","secretKey"));
    }

    static boolean valid(OperationRegistry.Operation op, AuthProfile profile, JsonNode root) {
        var request = root.at("/requests/pmsPost");
        var parts = root.at("/pipelines/wireBody/nodes/0/config/parts");
        var hash = root.at("/pipelines/tokenHash/nodes");
        boolean file = IMAGE.equals(op.path());
        String pathVar = file ? "execution.uriPath" : "global.uriPath";
        String fixed = V35.equals(op.path()) ? "/ImageServerV35" : op.path().substring("/hikvision/pms".length());
        return ORDER.containsKey(op.path()) && op.method().equals("POST") && op.parameters().size() == 1
                && op.parameters().getFirst().variable().equals("payload")
                && op.parameters().getFirst().source() == (op.path().equals(INFO)
                    ? OperationRegistry.Source.EMPTY_BODY : OperationRegistry.Source.BODY)
                && profile.headers().size() == 1 && profile.headers().contains("Content-Type")
                && profile.credentials().values().stream().noneMatch(AuthProfile.Credential::queryEncoded)
                && (file ? "EXECUTION".equals(root.at("/variables/uriPath/scope").asText())
                        : fixed.equals(root.at("/variables/uriPath/value").asText()))
                && root.path("requests").size() == 1 && (file ? "GET" : "POST").equals(request.path("method").asText())
                && ("{execution.baseUrl}{"+pathVar+"}").equals(request.path("url").asText())
                && request.path("query").size() == 1 && "{execution.token}".equals(request.at("/query/token").asText())
                && (file ? !request.has("body") : "sendBody".equals(request.at("/body/pipeline").asText()))
                && "execution.wireBody".equals(root.at("/pipelines/sendBody/nodes/0/config/parts/0/var").asText())
                && parts.size() == 4 && "appkey".equals(parts.at("/1/secretRef").asText())
                && "BODY".equals(parts.at("/1/sink").asText())
                && "execution.bodySuffix".equals(parts.at("/3/var").asText())
                && pathVar.equals(hash.at("/0/config/parts/0/var").asText())
                && "execution.wireBody".equals(hash.at("/0/config/parts/1/var").asText())
                && "secretKey".equals(hash.at("/0/config/parts/2/secretRef").asText())
                && "HASH".equals(hash.at("/0/config/parts/2/sink").asText())
                && "hasher.md5".equals(hash.at("/1/type").asText())
                && "hex-upper".equals(hash.at("/1/config/encoding").asText())
                && !request.at("/replay/allowAutomaticReplay").asBoolean(true)
                && request.at("/replay/maxAttempts").asInt() == 1;
    }

    static void bind(OperationRegistry.Operation op, RequestInputs inputs) {
        JsonNode input = inputs.objects().remove("payload");
        if (IMAGE.equals(op.path())) {
            String file = input.path("filePath").asText("");
            if (file.length()>1024 || !file.matches("[A-Za-z0-9_-][A-Za-z0-9_.-]*(/[A-Za-z0-9_-][A-Za-z0-9_.-]*)*"))
                throw new IllegalArgumentException();
            inputs.values().put("uriPath","/ImageServer/"+file);
            inputs.raw().add("uriPath");
        }
        if (V35.equals(op.path()) && (input.path("uniqueNo").asText("").isBlank() || !input.hasNonNull("picType")))
            throw new IllegalArgumentException();
        if (op.path().equals(PAGE) && (!input.hasNonNull("pageNo") || !input.hasNonNull("pageSize")))
            throw new IllegalArgumentException();
        if (op.path().equals(PASS) && input.path("syncTime").asText("").isBlank())
            throw new IllegalArgumentException();
        var ordered = com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode();
        for (String name : ORDER.get(op.path())) {
            if (!input.hasNonNull(name)) continue;
            var value = input.path(name);
            if (INTEGER.contains(name)) {
                if (!value.isIntegralNumber() || !value.canConvertToInt()) throw new IllegalArgumentException();
            } else if (!value.isTextual()) throw new IllegalArgumentException();
            ordered.set(name,value);
        }
        inputs.values().put("bodySuffix",ordered.isEmpty() ? "}" : "," + ordered.toString().substring(1));
        inputs.raw().add("bodySuffix");
    }

    static void rejectTokenEcho(URI target, byte[] body) {
        String query = target.getRawQuery();
        if (query == null || !query.matches("token=[0-9A-F]{32}") || new String(body,UTF_8).contains(query.substring(6)))
            throw new IllegalArgumentException("Invalid PMS response");
    }

    static JsonNode response(ObjectMapper json, OperationRegistry.Operation op, JsonNode upstream) {
        if (!(upstream instanceof ObjectNode data)) throw new IllegalArgumentException();
        int code = Integer.parseInt(data.path("code").asText());
        data.put("code",code);
        if (op.path().equals(PAGE) && !data.has("VehicleInOutRecords") && data.has("vehicleInOutRecords"))
            data.set("VehicleInOutRecords",data.get("vehicleInOutRecords"));
        return OperationRegistry.project(json,data,op.projection(),true);
    }
}
