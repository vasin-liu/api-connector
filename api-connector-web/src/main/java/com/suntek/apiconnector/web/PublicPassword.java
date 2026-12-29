package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.*;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.util.Locale;

final class PublicPassword {
    static void bind(ObjectMapper json, RequestInputs inputs, String path) {
        var values = inputs.values();
        if (path.startsWith("/sysmanager/api/sysUser/")) {
            var input = inputs.objects().remove("payload");
            if (input.path("userCode").asText("").isBlank()) throw new IllegalArgumentException();
            var payload = json.createObjectNode().put("UserLevel",99).put("IsHashed",false);
            input.fields().forEachRemaining(entry -> {
                String name = entry.getKey();
                var value = entry.getValue();
                if (value.isNull()) return;
                if ("updateTime".equals(name)) {
                    try {
                        var format = java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
                                .withResolverStyle(java.time.format.ResolverStyle.STRICT);
                        var date = value.isIntegralNumber()
                                ? java.time.Instant.ofEpochMilli(value.longValue()).atZone(java.time.ZoneId.of("Asia/Shanghai")).toLocalDateTime()
                                : java.time.LocalDateTime.parse(value.asText(),format);
                        payload.put("UpdateTime",format.format(date));
                    } catch (java.time.DateTimeException invalid) {
                        throw new IllegalArgumentException();
                    }
                } else {
                    String alias = switch (name) {
                        case "orgCodeList","deviceList","menuCodeList" -> name;
                        default -> Character.toUpperCase(name.charAt(0))+name.substring(1);
                    };
                    payload.set(alias,value);
                }
            });
            values.put("privateBody",payload.toString());
            return;
        }
        if (values.values().stream().anyMatch(String::isBlank)) throw new IllegalArgumentException();
        String hashed = switch (values.get("isHashed").trim().toLowerCase(Locale.ROOT)) {
            case "true","1","yes","on" -> "true";
            case "false","0","no","off" -> "false";
            default -> throw new IllegalArgumentException();
        };
        var data = json.createObjectNode().put("UserCode",values.get("userCode"))
                .put("Password",values.get("newPassword")).put("IsHashed",hashed);
        if (path.endsWith("/modifyPassword")) data.put("OldPassword",values.get("oldPassword"));
        values.clear();
        values.put("privateBody",data.toString());
    }

    static HttpRequest request(HttpRequest.Builder builder, URI target, String path, String body) {
        if (!path.equals(target.getRawPath()) || target.getRawQuery()!=null || body==null)
            throw new IllegalArgumentException();
        return builder.POST(HttpRequest.BodyPublishers.ofString(body)).build();
    }

    static JsonNode response(ObjectMapper json, JsonNode body) throws IOException {
        if (body==null) throw new IOException();
        var code = body.path("StatusCode");
        var status = body.path("OpCode");
        if (!(code.isTextual() || code.isIntegralNumber()) || code.asText().isBlank()
                || !status.asText().matches("-?[0-9]+")) throw new IOException();
        return json.getNodeFactory().booleanNode("200".equals(code.asText()) && "0".equals(status.asText()));
    }
}
