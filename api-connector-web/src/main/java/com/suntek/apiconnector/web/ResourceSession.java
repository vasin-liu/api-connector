package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.*;
import org.springframework.core.env.Environment;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static java.nio.charset.StandardCharsets.UTF_8;

/** The engine stores the token. This adapter only handles the two approved origins and wire format. */
final class ResourceSession {
    static final String LOGIN = "/xsp-auth/oauth2/token";
    private static final ObjectMapper JSON = new ObjectMapper();
    private final URI endpoint;
    private final String task;
    private final String authType;
    private final Set<String> resources = ConcurrentHashMap.newKeySet();

    ResourceSession(Environment env, String prefix) {
        URI base = URI.create(env.getRequiredProperty(prefix+"token-base"));
        boolean local = "127.0.0.1".equals(base.getHost()) && "http".equals(base.getScheme());
        if ((!local && !"https".equals(base.getScheme())) || base.getHost() == null || base.getUserInfo() != null
                || !base.getRawPath().isEmpty() || base.getRawQuery() != null || base.getRawFragment() != null)
            throw new IllegalArgumentException("Invalid token origin");
        endpoint = base.resolve(LOGIN);
        task = env.getRequiredProperty(prefix+"task-id");
        authType = env.getProperty(prefix+"auth-type","1");
        if (task.isBlank() || authType.isBlank()) throw new IllegalArgumentException("Incomplete resource settings");
    }

    void bind(RequestInputs inputs, String path) {
        resources.add(path);
        var body = (com.fasterxml.jackson.databind.node.ObjectNode)inputs.objects().get("loginBody");
        body.put("grant_type","client_credentials").put("scope","email");
        inputs.values().put("businessPath",path);
        inputs.raw().add("businessPath");
    }

    URI endpoint(URI target) {
        if (target.getRawQuery() != null) throw new IllegalArgumentException("Unexpected resource query");
        if (LOGIN.equals(target.getRawPath())) return endpoint;
        if (!resources.contains(target.getRawPath())) throw new IllegalArgumentException("Unexpected resource");
        return target;
    }

    private String encoded(String token) {
        var data = JSON.createObjectNode().put("tokenId",token).put("taskId",task).put("authType",authType);
        return Base64.getEncoder().encodeToString(data.toString().getBytes(UTF_8));
    }

    void headers(HttpRequest.Builder builder, String authorization) {
        String token = authorization.substring(authorization.indexOf(' ')+1);
        String value = encoded(token);
        for (String name : List.of("zero-trust","zero-turst","zerotrust")) builder.header(name,value);
    }

    byte[] response(URI target, Map<String,List<String>> headers, byte[] bytes) {
        if (LOGIN.equals(target.getRawPath())) {
            try {
                JsonNode body = JSON.readTree(bytes);
                String token = body.path("access_token").asText("");
                String type = body.path("token_type").asText("");
                if (type.isBlank()) type = "bearer";
                if (!type.matches("[A-Za-z][A-Za-z0-9_-]*") || !token.matches("[!-~]+"))
                    throw new IllegalArgumentException("Invalid access token");
                int ttl = body.path("expires_in").asInt(7200);
                if (ttl <= 0) throw new IllegalArgumentException("Expired token");
                var normalized = JSON.createObjectNode().put("success",true);
                normalized.putObject("data").put("token",type+" "+token).put("expiresAfter",Math.max(1,ttl-1000));
                return normalized.toString().getBytes(UTF_8);
            } catch (IOException failure) {
                throw new IllegalArgumentException("Malformed token response");
            }
        }
        String body = new String(bytes,UTF_8);
        headers.forEach((name, values) -> {
            if (name.equalsIgnoreCase("Authorization")) for (String value : values) {
                String token = value.substring(value.indexOf(' ')+1);
                if (body.contains(token) || body.contains(encoded(token)) || body.contains(task))
                    throw new IllegalArgumentException("Resource echoed credentials");
            }
        });
        return bytes;
    }
}
