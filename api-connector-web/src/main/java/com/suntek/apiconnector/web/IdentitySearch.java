package com.suntek.apiconnector.web;

import cn.hutool.core.util.IdcardUtil;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import java.io.IOException;
import java.net.URI;
import java.util.*;
import java.util.concurrent.TimeoutException;
import org.springframework.core.env.Environment;

final class IdentitySearch {
    static final String PATH = "/search/viia/web/identity/faceSearch";
    private static final ObjectMapper JSON = new ObjectMapper();
    private final URI origin;
    private final ObjectNode template = JSON.createObjectNode();
    private final String operator;

    IdentitySearch(Environment env) {
        String prefix = "identitysearch.";
        origin = URI.create(env.getRequiredProperty(prefix+"image-origin"));
        if (origin.getHost()==null || !Set.of("http","https").contains(origin.getScheme())
                || origin.getUserInfo()!=null
                || origin.getRawQuery()!=null || origin.getRawFragment()!=null || !Set.of("","/").contains(origin.getPath()))
            throw new IllegalArgumentException("Invalid image origin");
        operator = env.getRequiredProperty(prefix+"user-id-number");
        template.putObject("header").put("clientIp",env.getRequiredProperty(prefix+"client-ip"))
                .put("userIdNumber",operator);
        var params = template.putObject("params").put("idCard",operator)
                .put("userName",env.getRequiredProperty(prefix+"user-name"));
        for (String key : List.of("topNumber","threshold","algorithmId","repositoryId")) {
            String value = env.getProperty(prefix+key.replace("Id","-id").replace("Number","-number"));
            if (value==null || value.isBlank()) continue;
            if (key.endsWith("Id")) {
                var ids = params.putArray(key);
                for (String id : value.split(",")) ids.add(id.trim());
            } else params.put(key,value);
        }
    }

    private boolean allowed(String url) {
        try {
            URI uri = URI.create(url);
            return uri.getRawUserInfo()==null && uri.getFragment()==null
                    && origin.resolve("/").equals(uri.resolve("/")) && uri.isAbsolute();
        } catch (IllegalArgumentException malformed) {
            return false;
        }
    }

    JsonNode run(ObjectMapper json, OperationRegistry.Operation op, RequestInputs input,
                 OperationExecutor executor, AuthBinding auth) throws IOException, InterruptedException, TimeoutException {
        boolean direct = op.id().equals("identitysearch.search");
        boolean single = op.id().equals("identitysearch.single");
        var body = input.objects().remove("payload");
        if (direct) {
            String url = input.values().remove("payload");
            if (!allowed(url)) throw new IOException();
            return lookup(op,input,executor,auth,url,null);
        }
        var items = body.path("faceImageList");
        var results = json.createArrayNode();
        if (single) {
            var first = items.path(0);
            String url = first.path("faceImageUrl").asText("");
            if (!allowed(url)) return summary(1,"参数无效错误",results);
            try {
                var response = lookup(op,input,executor,auth,url,null);
                var rows = response.at("/data/recommendResultList");
                if (rows.isMissingNode() || rows.isNull() || rows.isEmpty()) return summary(3,"身份置信失败",results);
                for (var row : rows) {
                    var out = results.addObject().put("faceImageUrl",url);
                    out.set("personId",first.path("personId"));
                    out.set("personName",row.path("name"));
                    out.set("idNumber",row.path("personId"));
                    out.put("idType",card(row) ? "111" : "999");
                    out.set("photoUrl",row.path("url"));
                }
                return summary(0,"身份置信成功",results);
            } catch (IOException | TimeoutException | IllegalArgumentException failure) {
                return summary(4,"其他错误",json.createArrayNode());
            }
        }
        var condition = body.path("condition");
        if (!items.isArray() || !condition.isObject()) throw new IOException();
        for (var item : items) {
            String url = item.path("imageUrl").asText("");
            var out = results.addObject();
            out.set("retrievalId",item.path("retrievalId"));
            try {
                if (!allowed(url)) throw new IOException();
                var response = lookup(op,input,executor,auth,url,condition);
                if (response.path("code").asInt()!=1) out.put("code",response.path("code").asText());
                out.set("message",response.path("msg"));
                if (response.hasNonNull("states")) out.set("totalCount",response.at("/states/total"));
                if (!response.hasNonNull("data")) continue;
                var faces = out.putArray("similarFaces");
                for (var row : response.at("/data/recommendResultList")) {
                    var face = faces.addObject();
                    String gender = row.path("gender").asText();
                    if (gender.matches("[0-9]+")) face.put("gender",Integer.parseInt(gender));
                    face.set("faceImgUrl",row.path("url"));
                    face.set("similarity",row.path("similarity"));
                    face.set("repositoryId",row.path("repositoryId"));
                    face.set("name",row.path("name"));
                    face.set("identificationId",row.path("personId"));
                    face.put("identificationIdType",card(row) ? "111" : "0");
                }
            } catch (IOException | TimeoutException | IllegalArgumentException failure) {
                out.removeAll().put("code","400").put("message","其它错误").set("retrievalId",item.path("retrievalId"));
            }
        }
        return json.createObjectNode().set("results",results);
    }

    private static boolean card(JsonNode row) {
        return IdcardUtil.isValidCard(row.path("personId").asText(""));
    }

    private static JsonNode summary(int status,String message,ArrayNode rows) {
        return JSON.createObjectNode().put("StatusCode","200").put("OpCode",status).put("OpDesc",message).set("Data",rows);
    }

    private JsonNode lookup(OperationRegistry.Operation op, RequestInputs input, OperationExecutor executor,
                            AuthBinding auth,String url, JsonNode condition)
            throws IOException, InterruptedException, TimeoutException {
        var request = template.deepCopy();
        var params = request.withObject("/params").put("imgUrl",url);
        if (condition!=null) {
            if (condition.hasNonNull("topN")) params.put("topNumber",condition.path("topN").asText());
            if (condition.hasNonNull("threshold"))
                params.put("threshold",Integer.toString((int)(condition.path("threshold").asDouble()*100)));
        }
        input.objects().put("payload",request);
        var reply = JSON.readTree(executor.execute(op.id(),input.values(),input.raw(),input.objects()));
        if (!(reply instanceof ObjectNode response) || !response.path("code").isIntegralNumber()
                || auth.echoed(response) || response.toString().contains(operator)) throw new IOException();
        response.retain("code","msg","version","states","data");
        for (String key : List.of("msg","version")) if (response.hasNonNull(key) && !response.get(key).isTextual())
            throw new IOException();
        if (response.hasNonNull("states")) {
            if (!(response.get("states") instanceof ObjectNode states)) throw new IOException();
            states.retain("total","cost","rows","percent");
            for (var field : states) if (!field.isNull() && !field.isIntegralNumber()) throw new IOException();
        }
        if (response.hasNonNull("data")) {
            if (!(response.get("data") instanceof ObjectNode data)) throw new IOException();
            data.retain("recommendResultList","data");
            if (data.hasNonNull("recommendResultList")) filter(data.get("recommendResultList"));
            if (data.hasNonNull("data")) {
                if (!data.get("data").isObject()) throw new IOException();
                for (var rows : data.get("data")) filter(rows);
            }
        }
        return response;
    }

    private static void filter(JsonNode rows) throws IOException {
        if (!rows.isArray()) throw new IOException();
        for (var item : rows) {
            if (!(item instanceof ObjectNode row)) throw new IOException();
            row.retain("age","gender","name","nativePlace","nativePlaceAddr","personId","picOriginName",
                    "repositoryId","repositoryName","similarity","url","tagAry");
            for (var entry : row.properties()) {
                var value = entry.getValue();
                if (value.isNull()) continue;
                if (entry.getKey().equals("tagAry")) {
                    if (!value.isArray()) throw new IOException();
                    for (var tag : value) if (!tag.isTextual()) throw new IOException();
                } else if (value.isContainerNode()) throw new IOException();
            }
        }
    }
}
