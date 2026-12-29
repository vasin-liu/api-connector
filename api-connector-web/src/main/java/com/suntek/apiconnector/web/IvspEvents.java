package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.*;
import java.net.URI;
import java.util.*;

final class IvspEvents {
    static final String LOGIN = "/mxap-sysmanager/account/plat/login";
    private static final String API = "/mxap-iap-ext/Event-info/";
    private static final String ROOT = "/ivsp/eventInfo/";
    private static final Map<String,String> INSTANCES = Map.of("list","IVSPREAD","getCount","IVSPREAD",
            "regSubscribe","IVSPSUBSCRIBE","delSubscribe","IVSPCANCEL");

    static boolean enabled(AuthProfile profile) {
        return profile.session()!=null && profile.session().videoGrant() && LOGIN.equals(profile.session().loginPath());
    }

    static boolean allows(URI target,String name) {
        String path = target.getRawPath();
        if (target.getRawQuery()!=null) throw new IllegalArgumentException();
        if (LOGIN.equals(path)) return "Content-Type".equalsIgnoreCase(name);
        if (!path.startsWith(API) || !Set.of("EventList","getCount","regSubscribe","delSubscribe")
                .contains(path.substring(API.length()))) throw new IllegalArgumentException();
        return "Content-Type".equalsIgnoreCase(name) || "x_auth_token".equalsIgnoreCase(name);
    }

    static boolean valid(OperationRegistry.Operation op,JsonNode root) {
        if (!op.path().startsWith(ROOT)) return false;
        var key = op.path().substring(ROOT.length());
        var login = root.at("/requests/login");
        var call = root.at("/requests/track");
        return op.instance().equals(INSTANCES.get(key)) && op.method().equals("POST")
                && root.at("/session/loginBeforeBusiness").asBoolean() && root.path("requests").size()==2
                && "POST".equals(login.path("method").asText()) && !login.has("query")
                && "{execution.baseUrl}{execution.loginPath}".equals(login.path("url").asText())
                && "{execution.loginBody}".equals(root.at("/flows/authentication/steps/0/input/object").asText())
                && "$.data.token".equals(root.at("/flows/authentication/steps/1/extract/from/jsonpath").asText())
                && "POST".equals(call.path("method").asText()) && !call.has("query")
                && ("{execution.baseUrl}"+API+(key.equals("list")?"EventList":key)).equals(call.path("url").asText())
                && "session.token".equals(call.at("/headers/x_auth_token/secretVar").asText())
                && "HEADER".equals(call.at("/headers/x_auth_token/sink").asText())
                && (key.equals("delSubscribe") ? "null".equals(root.at("/variables/literalNull/value").asText())
                        && "nullBody".equals(call.at("/body/pipeline").asText())
                    : op.inputProjection()!=null && "{execution.payload}".equals(root.at("/flows/business/steps/0/input/object").asText()))
                && !call.at("/replay/allowAutomaticReplay").asBoolean(true) && call.at("/replay/maxAttempts").asInt()==1;
    }

    static void prepare(OperationRegistry.Operation op,RequestInputs inputs,Map<String,String> callbacks) {
        if (op.path().endsWith("/delSubscribe")) {
            inputs.objects().remove("payload");
            return;
        }
        var data = inputs.objects().get("payload").path("data");
        if (!data.isObject()) throw new IllegalArgumentException();
        for (var type : data.path("eventType"))
            if (!type.canConvertToInt()) throw new IllegalArgumentException();
        for (var key : List.of("pageNum","pageSize"))
            if (data.has(key) && !data.get(key).canConvertToInt()) throw new IllegalArgumentException();
        if (op.path().endsWith("/regSubscribe")) {
            String master = data.path("httpAddressMaster").asText("");
            if (master.isBlank() || !master.equals(callbacks.get("httpAddressMaster"))
                    || !data.path("httpAddressStandby").asText("").equals(callbacks.get("httpAddressStandby")))
                throw new IllegalArgumentException();
        }
        inputs.objects().put("payload",data);
    }

    static JsonNode data(ObjectMapper json,OperationRegistry.Operation op,JsonNode reply) {
        if (!reply.hasNonNull("data")) throw new IllegalArgumentException();
        var result = OperationRegistry.project(json,reply.path("data"),op.projection(),true);
        if (!op.path().endsWith("/list")) return result;
        for (var key : List.of("pageNum","pageSize","total")) {
            var value = reply.path(key);
            if (!value.isIntegralNumber() || !value.canConvertToLong() || value.longValue()<0)
                throw new IllegalArgumentException();
        }
        return json.createObjectNode().put("current",reply.path("pageNum").longValue())
                .put("size",reply.path("pageSize").longValue()).put("total",reply.path("total").longValue())
                .put("pages",0).set("records",result);
    }
}
