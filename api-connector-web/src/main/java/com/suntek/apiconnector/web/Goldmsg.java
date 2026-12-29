package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.Map;

final class Goldmsg {
    static final String LOGIN = "/api/auth/getToken";
    static final String FILES = "/api/file/list";
    private static final ObjectMapper JSON = new ObjectMapper();

    static void validate(JsonNode body) {
        if (!body.path("page").canConvertToInt() || body.path("page").intValue()<0
                || body.has("pageSize") && (!body.path("pageSize").canConvertToInt() || body.path("pageSize").intValue()<0)
                || !body.path("beginTime").canConvertToLong() || !body.path("endTime").canConvertToLong())
            throw new IllegalArgumentException();
    }

    static URI endpoint(URI target, Map<String,List<String>> headers) {
        if (target.getRawQuery()!=null) throw new IllegalArgumentException();
        if (LOGIN.equals(target.getRawPath())) return target;
        String token = SupportGps.header(headers,"X-File-Session");
        if (!FILES.equals(target.getRawPath()) || token.isBlank()) throw new IllegalArgumentException();
        return URI.create(target.toASCIIString()+"?_token="+OperationExecutor.encode(token));
    }

    static byte[] response(URI target, Map<String,List<String>> headers, byte[] bytes, AuthBinding auth) {
        try {
            var body = JSON.readTree(bytes);
            if (body == null || !body.path("code").isIntegralNumber()) throw new IllegalArgumentException();
            if (LOGIN.equals(target.getRawPath())) {
                var data = body.path("data");
                var token = data.path("token");
                long expiry = data.path("expiryTime").asLong();
                long now = System.currentTimeMillis();
                if (body.path("code").asLong()!=0 || !token.isTextual() || token.asText().isBlank()
                        || auth.echoed(token) || expiry<=now+1000) throw new IllegalArgumentException();
                var grant = JSON.createObjectNode().put("success",true);
                grant.putObject("data").put("token",token.asText()).put("expiresAfter",(expiry-now)/1000);
                return JSON.writeValueAsBytes(grant);
            }
            String token = SupportGps.header(headers,"X-File-Session");
            if (auth.echoed(body) || body.toString().contains(token)
                    || body.toString().contains(OperationExecutor.encode(token))) throw new IllegalArgumentException();
            return bytes;
        } catch (IOException invalid) {
            throw new IllegalArgumentException("Invalid file response");
        }
    }

    static void validatePage(JsonNode data) {
        if (!data.path("currentElements").isArray()) throw new IllegalArgumentException();
        for (var row : data.path("currentElements")) {
            if (!row.isObject()) throw new IllegalArgumentException();
            for (var name : List.of("startTime","endTime","importTime","insertTime")) {
                var time = row.path(name);
                if (row.hasNonNull(name) && !time.isIntegralNumber() && !time.isTextual())
                    throw new IllegalArgumentException();
            }
        }
    }
}
