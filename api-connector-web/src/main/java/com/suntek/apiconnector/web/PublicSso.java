package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.*;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;

final class PublicSso {
    private static final ObjectMapper JSON = new ObjectMapper();

    static HttpRequest request(HttpRequest.Builder builder, URI target, String ticket) {
        if (ticket==null || target.getRawQuery()!=null) throw new IllegalArgumentException();
        return switch (target.getRawPath()) {
            case "/brain-auth/check/getUserInfo" -> builder.uri(URI.create(target+"?token="+OperationExecutor.encode(ticket)))
                    .POST(HttpRequest.BodyPublishers.ofString("null")).build();
            case "/jg/AuthPlatform/token/keepalive" -> builder.setHeader("X-Subject-Token",ticket)
                    .PUT(HttpRequest.BodyPublishers.ofString(JSON.createObjectNode().put("token",ticket).toString())).build();
            case "/sso/validateToken" -> builder.POST(HttpRequest.BodyPublishers.ofString(
                    JSON.createObjectNode().put("token",ticket).toString())).build();
            case "/sso/getUserInfo" -> builder.uri(URI.create(target+"?x_auth_token="+OperationExecutor.encode(ticket)))
                    .GET().build();
            default -> throw new IllegalArgumentException();
        };
    }

    static JsonNode response(ObjectMapper json, JsonNode body, String ticket, boolean validate) throws IOException {
        if (body==null || !body.isObject()) throw new IOException();
        var data = json.createObjectNode();
        if (validate) {
            var code = body.path("OpCode");
            var message = body.path("OpDesc");
            if (!code.isIntegralNumber() || !code.canConvertToInt()
                    || !(message.isTextual() || message.isMissingNode() || message.isNull())) throw new IOException();
            data.put("code",code.intValue()).put("message",message.asText(null));
        } else {
            var id = body.path("Data");
            if (!id.isTextual() || id.asText().isBlank()) throw new IOException();
            data.put("userId",id.asText());
        }
        for (var value : data) if (value.isTextual() && value.asText().contains(ticket)) throw new IOException();
        return data;
    }

    static void checkIdentity(JsonNode value,String ticket) throws IOException {
        if (value==null || value.isTextual() && value.asText().contains(ticket)) throw new IOException();
        for (var field : value.properties()) {
            String name = field.getKey().toLowerCase(java.util.Locale.ROOT);
            if (name.matches(".*(token|passw|pwd|cookie|secret|authorization|privatekey).*")) throw new IOException();
        }
        for (var element : value) checkIdentity(element,ticket);
    }
}
