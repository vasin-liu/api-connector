package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.*;
import org.springframework.web.servlet.function.ServerRequest;
import java.io.IOException;
import java.net.URI;
import java.util.*;

final class CheckpointRead {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String LOGIN = "/trafficSystem/checkKey/keyCheck";
    private static final String API = "/trafficBusinessApi/buizzq/";

    static boolean valid(OperationRegistry.Operation op,JsonNode root) {
        boolean list = op.path().equals("/traffic/meiya/kakouList");
        var login = root.at("/requests/login");
        var read = root.at("/requests/read");
        return "TRAFFIC_MEIYA".equals(op.instance()) && (list || op.path().equals("/traffic/meiya/kakouFlow"))
                && "POST".equals(op.method()) && root.path("requests").size()==2
                && root.at("/session/loginBeforeBusiness").asBoolean() && "GET".equals(login.path("method").asText())
                && ("{execution.baseUrl}"+LOGIN).equals(login.path("url").asText())
                && login.path("headers").size()==1 && login.path("query").size()==1
                && "execution.trafficApp".equals(login.at("/query/keyWords/secretVar").asText())
                && "QUERY".equals(login.at("/query/keyWords/sink").asText())
                && "session.token".equals(read.at("/headers/KEY-USERTOKEN/secretVar").asText())
                && "HEADER".equals(read.at("/headers/KEY-USERTOKEN/sink").asText())
                && ("{execution.baseUrl}"+API+(list?"getResources":"getKklls")).equals(read.path("url").asText())
                && (list?"GET":"POST").equals(read.path("method").asText())
                && (list ? read.path("query").size()==1 && "{execution.zylx}".equals(read.at("/query/zylx/template").asText())
                    : !read.has("query") && "{execution.payload}".equals(root.at("/flows/business/steps/0/input/object").asText()))
                && !read.at("/replay/allowAutomaticReplay").asBoolean(true) && read.at("/replay/maxAttempts").asInt()==1;
    }

    static void bind(ServerRequest request,OperationRegistry.Operation op,RequestInputs inputs,ObjectMapper json) {
        var servlet = request.servletRequest();
        if (op.path().endsWith("/kakouList")) {
            String type = servlet.getParameter("zylx");
            inputs.values().put("zylx",type==null || type.isBlank() ? "bayonet" : type);
        } else {
            String millis = servlet.getParameter("timeMillis");
            if (millis==null) throw new IllegalArgumentException();
            var body = json.createObjectNode().put("timeMillis",Long.parseLong(millis.trim()));
            String key = servlet.getParameter("queryKey");
            if (key!=null) body.put("queryKey",key);
            inputs.objects().put("payload",body);
        }
    }

    static byte[] check(URI target,Map<String,List<String>> headers,byte[] bytes,AuthBinding auth) {
        try {
            var value = JSON.readTree(bytes);
            if (value==null || auth.echoed(value)) throw new IllegalArgumentException();
            if (LOGIN.equals(target.getRawPath())) {
                var token = value.path("data");
                if (!"200".equals(value.path("code").asText()) || !token.isTextual() || !token.asText().matches("[!-~]+"))
                    throw new IllegalArgumentException("Invalid checkpoint login");
                return JSON.writeValueAsBytes(JSON.createObjectNode().put("ok",true).put("token",token.asText()));
            }
            headers.forEach((name,values) -> {
                if (name.equalsIgnoreCase("KEY-USERTOKEN"))
                    values.forEach(token -> DirectoryGrant.rejectTokenEcho(bytes,token));
            });
            return bytes;
        } catch (IOException failure) {
            throw new IllegalArgumentException("Invalid checkpoint response");
        }
    }
}
