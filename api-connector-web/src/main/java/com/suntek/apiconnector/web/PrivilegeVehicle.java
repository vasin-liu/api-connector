package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.util.*;

final class PrivilegeVehicle {
    static final String LOGIN = "/kstp/oauth2/password";
    private static final String ROOT = "/jt-illegal/illegal/privilegevehicles/";
    private static final Map<String,String> METHODS = Map.of("addFromOut","POST","editFromOut","PUT",
            "deleteFromOut","DELETE","queryFromOut","POST");

    static boolean allows(URI target,String name) {
        if (target.getRawQuery() != null) throw new IllegalArgumentException();
        String path = target.getRawPath();
        if (LOGIN.equals(path)) return name.equalsIgnoreCase("Content-Type");
        if (!path.startsWith(ROOT) || !METHODS.containsKey(path.substring(ROOT.length())))
            throw new IllegalArgumentException();
        return name.equalsIgnoreCase("Content-Type") || name.equalsIgnoreCase("jwt-token");
    }

    static boolean valid(OperationRegistry.Operation op,JsonNode root) {
        String name = op.path().substring(op.path().lastIndexOf('/')+1);
        var request = root.at("/requests/track");
        var login = root.at("/requests/login");
        return METHODS.containsKey(name) && op.path().equals("/keda/privilegevehicles/"+name)
                && op.instance().equals("KEDA"+name.replace("FromOut","").toUpperCase(Locale.ROOT))
                && "POST".equals(op.method()) && op.inputProjection() != null
                && root.at("/session/loginBeforeBusiness").asBoolean() && root.path("requests").size()==2
                && "POST".equals(login.path("method").asText()) && !login.has("query")
                && "{execution.baseUrl}{execution.loginPath}".equals(login.path("url").asText())
                && "{execution.loginBody}".equals(root.at("/flows/authentication/steps/0/input/object").asText())
                && "$.result.jwt_token".equals(root.at("/flows/authentication/steps/1/extract/from/jsonpath").asText())
                && METHODS.get(name).equals(request.path("method").asText()) && !request.has("query")
                && ("{execution.baseUrl}"+ROOT+name).equals(request.path("url").asText())
                && "session.token".equals(request.at("/headers/jwt-token/secretVar").asText())
                && "{execution.payload}".equals(root.at("/flows/business/steps/0/input/object").asText())
                && !request.at("/replay/allowAutomaticReplay").asBoolean(true)
                && request.at("/replay/maxAttempts").asInt()==1;
    }

    static void validate(String path,JsonNode body) {
        if (body == null || !body.isObject()) throw new IllegalArgumentException();
        if (path.endsWith("/queryFromOut")) {
            if (!body.path("pageNo").canConvertToInt() || body.path("pageNo").asInt()<1
                    || !body.path("pageSize").canConvertToInt() || body.path("pageSize").asInt()<1
                    || body.path("pageSize").asInt()>1000) throw new IllegalArgumentException();
            return;
        }
        if (path.endsWith("/addFromOut")) {
            require(body,"plateNo");
            require(body,"plateColor");
        } else require(body,"id");
        if (path.endsWith("/deleteFromOut")) return;
        require(body,"beginTime");
        require(body,"endTime");
        if (body.path("deviceIdList").isEmpty()) throw new IllegalArgumentException();
        for (JsonNode item : body.path("deviceIdList"))
            if (!item.isTextual() || item.asText().isBlank()) throw new IllegalArgumentException();
    }

    private static void require(JsonNode body,String name) {
        if (body.path(name).asText("").isBlank()) throw new IllegalArgumentException();
    }
}
