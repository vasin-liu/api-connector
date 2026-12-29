package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.core.env.Environment;
import java.io.IOException;
import java.net.URI;
import java.time.*;
import java.util.*;

final class OmofRead {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String ROOT = "/VIID/External/";
    static final String LOGIN = ROOT+"Login";
    private static final Map<String,String> INSTANCES = Map.of("/omof/camera/list","OMOFCAMERA",
            "/omof/camera/listRaw","OMOFRAW","/omof/device/listDeviceShareRaw","OMOFSHARE");
    private final boolean share,raw;
    private final Set<String> fields,types;

    static boolean enabled(AuthProfile profile) {
        return profile.session()!=null && LOGIN.equals(profile.session().loginPath())
                && "SecurityToken".equals(profile.session().tokenHeader());
    }

    OmofRead(Environment env,String prefix) {
        share = prefix.equals("omofshare.");
        raw = share || prefix.equals("omofraw.");
        types = share ? allowed(env.getRequiredProperty(prefix+"types")) : Set.of("Cameras");
        fields = raw ? allowed(env.getRequiredProperty(prefix+"fields")) : Set.of();
    }

    private static Set<String> allowed(String text) {
        var result = new HashSet<String>();
        for (var entry : text.split(",",-1)) {
            String key = entry.trim();
            String lower = key.toLowerCase(Locale.ROOT).replace("_","");
            if (!key.matches("[A-Za-z][A-Za-z0-9_]{0,63}") || lower.matches(".*(password|passwd|token|secret|credential|authorization|apikey|privatekey|sbkl|sbyhm|pwd|login).*"))
                throw new IllegalArgumentException("Invalid device allowlist");
            result.add(key);
        }
        return Set.copyOf(result);
    }

    static boolean valid(OperationRegistry.Operation op,JsonNode root) {
        var login = root.at("/requests/login");
        var read = root.at("/requests/track");
        return op.instance().equals(INSTANCES.get(op.path())) && "POST".equals(op.method())
                && op.inputProjection()!=null && root.at("/session/loginBeforeBusiness").asBoolean()
                && root.path("requests").size()==2 && "POST".equals(login.path("method").asText())
                && !login.has("query") && "{execution.baseUrl}{execution.loginPath}".equals(login.path("url").asText())
                && "{execution.loginBody}".equals(root.at("/flows/authentication/steps/0/input/object").asText())
                && "$.SecurityToken".equals(root.at("/flows/authentication/steps/1/extract/from/jsonpath").asText())
                && "POST".equals(read.path("method").asText()) && !read.has("query")
                && "{execution.baseUrl}{execution.businessPath}".equals(read.path("url").asText())
                && "session.token".equals(read.at("/headers/SecurityToken/secretVar").asText())
                && "HEADER".equals(read.at("/headers/SecurityToken/sink").asText())
                && "{execution.payload}".equals(root.at("/flows/business/steps/0/input/object").asText())
                && !read.at("/replay/allowAutomaticReplay").asBoolean(true) && read.at("/replay/maxAttempts").asInt()==1;
    }

    boolean allows(URI target,String name) {
        String path = target.getRawPath();
        if (target.getRawQuery()!=null) throw new IllegalArgumentException();
        if (LOGIN.equals(path)) return name.equalsIgnoreCase("Content-Type");
        if (!path.startsWith(ROOT) || !types.contains(path.substring(ROOT.length()))) throw new IllegalArgumentException();
        return name.equalsIgnoreCase("Content-Type") || name.equalsIgnoreCase("SecurityToken");
    }

    static void checkLogin(byte[] bytes,AuthBinding auth) {
        try {
            var login = JSON.readTree(bytes);
            var token = login.path("SecurityToken");
            if (!Set.of("0","200").contains(login.path("StatusCode").asText())
                    || !token.isTextual() || !token.asText().matches("[!-~]+") || auth.echoed(token))
                throw new IllegalArgumentException("Invalid device grant");
        } catch (IOException invalid) { throw new IllegalArgumentException("Invalid device grant"); }
    }

    void bind(RequestInputs inputs) {
        var in = inputs.objects().get("payload");
        String type = share ? in.path("typeAlias").asText("") : "Cameras";
        if (!types.contains(type)) throw new IllegalArgumentException();
        inputs.values().put("businessPath",ROOT+type);
        inputs.raw().add("businessPath");
        long current = in.path("current").asLong(1), size = in.path("size").asLong(10);
        if (current<1 || size<1 || current-1>Long.MAX_VALUE/size) throw new IllegalArgumentException();
        var body = JSON.createObjectNode().put("current",current).put("limit",size).put("offset",(current-1)*size);
        Map.of("districtCode","XZQY","keyword","KEYWORD","searchType","searchType","sbbms","SBBMS")
                .forEach((key,wire) -> { if (in.has(key)) body.set(wire,in.get(key)); });
        Map.of("updateTimeRange1","st","updateTimeRange2","et").forEach((key,wire) -> {
            if (in.has(key)) {
                try { body.put(wire,LocalDate.parse(in.get(key).asText())+" 00:00:00"); }
                catch (DateTimeException invalid) { throw new IllegalArgumentException("Invalid device date"); }
            }
        });
        inputs.objects().put("payload",body);
    }

    JsonNode page(ObjectMapper json,OperationRegistry.Operation op,RequestInputs inputs,JsonNode response) {
        var data = response.path(share?"DataList":"CameraList");
        var total = response.path("TotalCount");
        if (!data.isArray() || !total.isIntegralNumber() || !total.canConvertToLong() || total.longValue()<data.size())
            throw new IllegalArgumentException();
        var body = inputs.objects().get("payload");
        var page = json.createObjectNode().put("current",body.path("current").longValue())
                .put("size",body.path("limit").longValue()).put("total",total.longValue()).put("pages",0);
        var records = page.putArray("records");
        for (var row : data) {
            if (!(row instanceof ObjectNode object)) throw new IllegalArgumentException();
            if (raw) {
                var record = records.addObject();
                for (var field : fields) {
                    if (row.path(field).isContainerNode()) throw new IllegalArgumentException();
                    if (row.has(field)) record.set(field,row.get(field));
                }
            } else {
                op.response().rowAliases().forEach((wire,key) -> {
                    if (row.has(wire)) object.set(key,row.get(wire));
                });
                records.add(OperationRegistry.project(json,object,op.projection().get(0),true));
            }
        }
        return page;
    }
}
