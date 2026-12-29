package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.*;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

final class DirectoryGrant {
    static final Map<String,String> ROUTES = Map.of(
            "/gz/unifyUSser/getDeptList","organizationInfo",
            "/gz/unifyUSser/getUserList","userInfo",
            "/gz/unifyUSser/getDeptIncList","updatedOrganization",
            "/gz/unifyUSser/getIncUserList","updatedUser");
    private static final ObjectMapper JSON = new ObjectMapper();
    private final String login, prefix, basic, secret;

    DirectoryGrant(String login,String base,String client,String secret) {
        this.login = login;
        this.prefix = base+"/query/3-umt-mysql/3rdp.";
        this.secret = secret;
        if (client.contains(":") || login.startsWith(prefix)) throw new IllegalArgumentException("Invalid grant");
        basic = Base64.getEncoder().encodeToString((client+":"+secret).getBytes(UTF_8));
    }

    String loginPath() { return login; }
    String businessPath(String route) { return prefix+Objects.requireNonNull(ROUTES.get(route)); }
    boolean isLogin(URI target) { return login.equals(target.getRawPath()); }
    boolean echoed(String text) { return text.contains(secret) || text.contains(basic); }

    boolean allows(URI target,String header) {
        if (target.getRawQuery() != null) throw new IllegalArgumentException("Unexpected directory query");
        if (isLogin(target)) return false;
        if (ROUTES.values().stream().noneMatch(s -> (prefix+s).equals(target.getRawPath())))
            throw new IllegalArgumentException("Unexpected directory path");
        return "Content-Type".equalsIgnoreCase(header) || "Authorization".equalsIgnoreCase(header);
    }

    void authorize(HttpRequest.Builder request) {
        request.header("Content-Type","application/x-www-form-urlencoded")
                .header("Authorization","Basic "+basic);
    }

    static void rejectTokenEcho(byte[] bytes,String token) {
        try {
            var body = JSON.readTree(bytes);
            if (body != null && containsToken(body,token))
                throw new IllegalArgumentException("Directory echoed session");
        } catch (IOException invalid) {
            // Non-JSON HTTP errors are classified by the runtime and never returned to callers.
        }
    }

    private static boolean containsToken(JsonNode node,String token) {
        if (node.isTextual()) return node.textValue().contains(token);
        for (var item : node) if (containsToken(item,token)) return true;
        return false;
    }

    static byte[] normalize(byte[] bytes) {
        try {
            var result = JSON.readTree(bytes);
            String token = result.path("accessToken").asText(result.path("access_token").asText(""));
            long ttl = result.path("expiresIn").asLong(result.path("expires_in").asLong());
            if (!token.matches("[!-~]+") || ttl < 1 || ttl > Integer.MAX_VALUE)
                throw new IllegalArgumentException("Invalid token response");
            var envelope = JSON.createObjectNode().put("success",true);
            envelope.putObject("data").put("token","Bearer "+token).put("expiresAfter",ttl);
            return envelope.toString().getBytes(UTF_8);
        } catch (IOException invalid) {
            throw new IllegalArgumentException("Malformed login response");
        }
    }

    static JsonNode read(ObjectMapper json,JsonNode source,JsonNode projection) {
        var out = json.createObjectNode();
        if (!source.path("success").isBoolean()) throw new IllegalArgumentException("Missing status");
        if (!source.path("success").booleanValue()) {
            String code = source.path("code").asText("");
            if (code.isBlank() || !source.path("message").isTextual()) throw new IllegalArgumentException("Missing error");
            return out.put("code",code).put("message",source.path("message").textValue());
        }
        out.put("code","200").put("message","处理成功");
        if (!source.hasNonNull("payload")) return out;
        var records = source.at("/payload/data");
        var total = source.at("/payload/meta/total");
        if (!records.isArray() || !total.isMissingNode() && !total.isNull() && !total.isIntegralNumber())
            throw new IllegalArgumentException("Invalid directory payload");
        out.putObject("data").put("total",total.asLong(0))
                .set("list",OperationRegistry.project(json,records,projection,true));
        return out;
    }
}
