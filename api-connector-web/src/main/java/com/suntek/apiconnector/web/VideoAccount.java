package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.security.*;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

final class VideoAccount {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String ROOT = "/video-application-service/";
    static final String LOGIN = ROOT+"account/plat/login";
    private record Route(String instance, String required) {}
    private static final Map<String,Route> ROUTES = Map.ofEntries(
            Map.entry("plan/getCat",new Route("VIDEOREAD","")),
            Map.entry("plan/loadPlan",new Route("VIDEOPLAN","")),
            Map.entry("v1/get-record-list",new Route("VIDEOREAD","uuid deviceId startTime endTime")),
            Map.entry("v1/play",new Route("VIDEOPLAY","uuid deviceId protocol")),
            Map.entry("v1/playback",new Route("VIDEOPLAY","uuid deviceId startTime endTime")),
            Map.entry("v1/get-progress",new Route("VIDEOPLAY","uuid sessionId")),
            Map.entry("v1/pause",new Route("VIDEOPLAY","uuid sessionId")),
            Map.entry("v1/resume",new Route("VIDEOPLAY","uuid sessionId")),
            Map.entry("v1/set-speed",new Route("VIDEOPLAY","uuid sessionId speed")),
            Map.entry("v1/seek",new Route("VIDEOPLAY","uuid sessionId pos")),
            Map.entry("v1/preset-ctrl",new Route("VIDEOPRESET","uuid deviceId action presetNum")),
            Map.entry("v1/ptz-ctrl",new Route("VIDEOPTZ","uuid deviceId command stop speed")));

    static String digest(String secret,String algorithm) {
        if (!Set.of("MD5","SHA-256").contains(algorithm)) throw new IllegalArgumentException("Invalid video digest");
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance(algorithm).digest(secret.getBytes(UTF_8)));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("Missing video digest",unavailable);
        }
    }

    static HttpRequest multipart(HttpRequest.Builder builder,byte[] bytes) {
        try {
            var values = JSON.readTree(bytes);
            String boundary = "VideoForm"+UUID.randomUUID();
            StringBuilder body = new StringBuilder();
            for (var field : List.of("platFlag","password")) {
                String value = values.path(field).asText("");
                if (value.isBlank() || value.contains("\r") || value.contains("\n")) throw new IllegalArgumentException();
                body.append("--").append(boundary).append("\r\nContent-Disposition: form-data; name=\"")
                    .append(field).append("\"\r\n\r\n").append(value).append("\r\n");
            }
            body.append("--").append(boundary).append("--\r\n");
            return builder.setHeader("Content-Type","multipart/form-data; boundary="+boundary)
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString(),UTF_8)).build();
        } catch (IOException invalid) {
            throw new IllegalArgumentException("Invalid video form");
        }
    }

    static void checkLogin(byte[] bytes,AuthBinding auth) {
        try {
            var grant = JSON.readTree(bytes);
            var token = grant.at("/data/token");
            if (!"0".equals(grant.path("opCode").asText()) || !token.isTextual()
                    || !token.asText().matches("[!-~]+") || auth.echoed(token))
                throw new IllegalArgumentException("Video login failed");
        } catch (IOException invalid) {
            throw new IllegalArgumentException("Invalid video grant");
        }
    }

    static boolean allows(URI target,String name) {
        var path = target.getRawPath();
        if (LOGIN.equals(path) && target.getRawQuery()==null) return name.equalsIgnoreCase("Content-Type");
        if (!path.startsWith(ROOT) || !ROUTES.containsKey(path.substring(ROOT.length()))
                || target.getRawQuery()!=null && !path.equals(ROOT+"plan/loadPlan")) throw new IllegalArgumentException();
        return name.equalsIgnoreCase("x_auth_token") || name.equalsIgnoreCase("Content-Type");
    }

    static boolean valid(OperationRegistry.Operation op,JsonNode root) {
        if (!op.path().startsWith(ROOT)) return false;
        String key = op.path().substring(ROOT.length());
        var route = ROUTES.get(key);
        boolean post = key.startsWith("v1/");
        var login = root.at("/requests/login");
        var business = root.at("/requests/track");
        return route!=null && route.instance.equals(op.instance()) && (post?"POST":"GET").equals(op.method())
                && root.at("/session/loginBeforeBusiness").asBoolean() && root.path("requests").size()==2
                && "POST".equals(login.path("method").asText()) && !login.has("query")
                && "{execution.baseUrl}{execution.loginPath}".equals(login.path("url").asText())
                && "{execution.loginBody}".equals(root.at("/flows/authentication/steps/0/input/object").asText())
                && "$.data.token".equals(root.at("/flows/authentication/steps/1/extract/from/jsonpath").asText())
                && op.method().equals(business.path("method").asText())
                && ("{execution.baseUrl}"+op.path()).equals(business.path("url").asText())
                && "session.token".equals(business.at("/headers/x_auth_token/secretVar").asText())
                && "HEADER".equals(business.at("/headers/x_auth_token/sink").asText())
                && (post ? op.inputProjection()!=null && !business.has("query")
                    && "{execution.payload}".equals(root.at("/flows/business/steps/0/input/object").asText())
                    : !business.has("body") && business.path("query").size()==(key.equals("plan/loadPlan")?3:0))
                && !business.at("/replay/allowAutomaticReplay").asBoolean(true)
                && business.at("/replay/maxAttempts").asInt()==1;
    }

    static void prepare(OperationRegistry.Operation op,RequestInputs inputs) {
        if (op.path().endsWith("/loadPlan")) {
            for (String key : List.of("pageNo","pageSize","planId")) inputs.values().putIfAbsent(key,"");
        }
        if (!"POST".equals(op.method())) return;
        var body = inputs.objects().get("payload");
        for (var key : ROUTES.get(op.path().substring(ROOT.length())).required.split(" "))
            if (body==null || body.path(key).asText("").isBlank()) throw new IllegalArgumentException();
        body.fields().forEachRemaining(entry -> {
            var value = entry.getValue();
            if (value.isIntegralNumber() && !entry.getKey().equals("sessionId") && !value.canConvertToInt())
                throw new IllegalArgumentException();
        });
    }
}
