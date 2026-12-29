package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.time.LocalDateTime;
import java.time.format.*;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

final class AgitsGrant {
    static final String LOGIN = "/oauth/token";
    static final String READ = "/saas-signal/predict/road/segment/forecast";
    private static final String HEADER = "X-Agits-Session";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> KEYS = Set.of("ids","page","size","start_time","end_time");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);
    private final String secret, basic;

    AgitsGrant(String id,String secret) {
        if (id.contains(":")) throw new IllegalArgumentException("Invalid client ID");
        this.secret = secret;
        basic = Base64.getEncoder().encodeToString((id+":"+secret).getBytes(UTF_8));
    }

    boolean echoed(String text) {
        return text.contains(secret) || text.contains(basic);
    }

    static boolean valid(OperationRegistry.Operation op, JsonNode root) {
        var query = root.at("/requests/track/query");
        return "AGITS".equals(op.instance()) && "POST".equals(op.method())
                && root.path("requests").size()==2 && root.at("/session/loginBeforeBusiness").asBoolean()
                && "POST".equals(root.at("/requests/login/method").asText())
                && "GET".equals(root.at("/requests/track/method").asText())
                && root.at("/requests/login/replay/maxAttempts").asInt()==1
                && "session.token".equals(root.at("/requests/track/headers/X-Agits-Session/secretVar").asText())
                && query.size()==KEYS.size() && KEYS.stream().allMatch(key ->
                    ("{execution."+key+"}").equals(query.path(key).path("template").asText()));
    }

    static void bind(RequestInputs inputs) {
        var payload = inputs.objects().remove("payload");
        for (String key : KEYS) {
            String value = payload.path(key).asText("");
            if (key.endsWith("_time") && !value.isEmpty()) {
                try {
                    LocalDateTime.parse(value,TIME);
                } catch (DateTimeParseException invalid) {
                    throw new IllegalArgumentException("Invalid forecast window");
                }
            }
            inputs.values().put(key,value);
        }
    }

    HttpRequest request(HttpRequest.Builder builder,URI target,Map<String,List<String>> headers) {
        if (LOGIN.equals(target.getRawPath()) && target.getRawQuery()==null)
            return builder.header("Authorization","Basic "+basic)
                    .header("Content-Type","application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString("grant_type=client_credentials")).build();
        String token = SupportGps.header(headers,HEADER);
        if (!READ.equals(target.getRawPath()) || token.isBlank()) throw new IllegalArgumentException();
        return builder.header("Authorization","Bearer "+token).GET().build();
    }

    byte[] response(URI target,Map<String,List<String>> headers,byte[] bytes) {
        try {
            var body = JSON.readTree(bytes);
            if (body==null || echoed(body.toString())) throw new IllegalArgumentException();
            if (LOGIN.equals(target.getRawPath())) {
                var token = body.path("access_token");
                var lifetime = body.path("expires_in");
                if (!token.isTextual() || token.asText().isBlank() || !lifetime.canConvertToInt()
                        || !lifetime.isIntegralNumber() || lifetime.intValue()<=60) throw new IllegalArgumentException();
                var grant = JSON.createObjectNode().put("success",true);
                grant.putObject("data").put("token",token.asText()).put("expiresAfter",lifetime.intValue()-60);
                return JSON.writeValueAsBytes(grant);
            }
            if (body.toString().contains(SupportGps.header(headers,HEADER))) throw new IllegalArgumentException();
            return bytes;
        } catch (IOException invalid) {
            throw new IllegalArgumentException("Invalid forecast response");
        }
    }
}
