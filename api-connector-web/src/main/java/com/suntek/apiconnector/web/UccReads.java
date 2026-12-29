package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Map;

final class UccReads {
    private static final Map<String,String> PATHS = Map.of(
            "/gz/ucc/validateUserToken","/token-server/sapi/validateusertoken",
            "/gz/ucc/validateAppToken","/token-server/sapi/validateapptoken",
            "/gz/ucc/queryOrgV2","/uac/openAPI/queryorg/v2",
            "/gz/ucc/queryPersonV2","/uac/openAPI/queryPerson/v2?size=1&ids={execution.ids}");

    static boolean valid(OperationRegistry.Operation op, JsonNode root) {
        var request = root.at("/requests/schedule");
        return PATHS.containsKey(op.path()) && root.path("requests").size()==1
                && "POST".equals(request.path("method").asText())
                && ("{execution.baseUrl}"+PATHS.get(op.path())).equals(request.path("url").asText())
                && request.at("/replay/maxAttempts").asInt()==1
                && !request.at("/replay/allowAutomaticReplay").asBoolean(true);
    }

    static void bind(OperationRegistry.Operation op, RequestInputs inputs) {
        if ("GET".equals(op.method())) {
            String value = inputs.values().remove("subject");
            if (value==null || value.isBlank()) throw new IllegalArgumentException();
            String field = op.parameters().getFirst().name();
            inputs.values().put("wire",field+"="+OperationExecutor.encode(value));
            inputs.raw().add("wire");
            return;
        }
        if (!(inputs.objects().remove("payload").path("data") instanceof ObjectNode data))
            throw new IllegalArgumentException();
        if (op.path().endsWith("/queryPersonV2")) {
            String ids = data.path("ids").asText("");
            if (ids.isBlank()) throw new IllegalArgumentException();
            inputs.values().put("ids",ids);
            inputs.values().put("wire","");
        } else {
            if (!data.has("start")) data.put("start",0);
            if (!data.has("size")) data.put("size",1000);
            inputs.objects().put("payload",data);
        }
    }

    static JsonNode page(ObjectMapper json,OperationRegistry.Operation op,JsonNode data) {
        if (!data.path("rows").isArray() || !data.path("start").isIntegralNumber()
                || !data.path("size").isIntegralNumber()) throw new IllegalArgumentException();
        var page = json.createObjectNode().put("pages",0);
        page.set("current",data.get("start"));
        page.set("size",data.get("size"));
        page.set("total",data.has("total") ? data.get("total") : json.getNodeFactory().numberNode(0));
        page.set("records",data.get("rows"));
        return OperationRegistry.project(json,page,op.projection(),true);
    }
}
