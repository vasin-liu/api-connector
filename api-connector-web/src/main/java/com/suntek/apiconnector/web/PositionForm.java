package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.*;
import java.io.IOException;
import java.net.*;
import java.net.http.HttpRequest;
import java.security.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;
import static java.nio.charset.StandardCharsets.UTF_8;

final class PositionForm {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String SESSION = "X-Position-Session";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.of("Asia/Shanghai"));
    final String path;
    private final String key,secret;

    PositionForm(String key,String secret,String path) {
        this.key=key;
        this.secret=secret;
        this.path=path;
    }

    static boolean enabled(AuthProfile profile) {
        return profile.session()!=null && SESSION.equals(profile.session().tokenHeader());
    }

    boolean echoed(String text) { return text.contains(key) || text.contains(secret); }

    static boolean valid(OperationRegistry.Operation op,JsonNode root) {
        var login = root.at("/requests/login");
        var read = root.at("/requests/track");
        return "TUQIANG".equals(op.instance()) && (op.method().equals("GET") && op.path().equals("/tuqiang/getLatestGpsByImei")
                || op.method().equals("POST") && op.path().equals("/tuqiang/getTrackList"))
                && root.at("/session/loginBeforeBusiness").asBoolean() && root.path("requests").size()==2
                && "POST".equals(login.path("method").asText()) && !login.has("query")
                && "{execution.baseUrl}{execution.loginPath}".equals(login.path("url").asText())
                && "{execution.loginBody}".equals(root.at("/flows/authentication/steps/0/input/object").asText())
                && "$.result.accessToken".equals(root.at("/flows/authentication/steps/1/extract/from/jsonpath").asText())
                && "POST".equals(read.path("method").asText()) && !read.has("query")
                && login.path("url").equals(read.path("url"))
                && "session.token".equals(read.at("/headers/"+SESSION+"/secretVar").asText())
                && "HEADER".equals(read.at("/headers/"+SESSION+"/sink").asText())
                && "{execution.payload}".equals(root.at("/flows/business/steps/0/input/object").asText())
                && !read.at("/replay/allowAutomaticReplay").asBoolean(true) && read.at("/replay/maxAttempts").asInt()==1;
    }

    static String md5(String text) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(text.getBytes(UTF_8))); }
        catch (NoSuchAlgorithmException failure) { throw new IllegalStateException("Missing position digest",failure); }
    }

    static void prepare(OperationRegistry.Operation op,RequestInputs inputs) {
        var form = JSON.createObjectNode();
        if (op.method().equals("GET")) {
            String imei = inputs.values().remove("imei");
            if (imei==null || imei.isBlank()) throw new IllegalArgumentException();
            form.put("method","jimi.device.location.get").put("imeis",imei).put("map_type","GOOGLE");
        } else {
            var body = inputs.objects().get("payload");
            if (body.path("imei").asText("").isBlank()) throw new IllegalArgumentException();
            form.put("method","jimi.device.track.list");
            Map.of("imei","imei","beginTime","begin_time","endTime","end_time","mapType","map_type","calMile","cal_mile")
                    .forEach((k,v) -> { if (body.has(k)) form.set(v,body.get(k)); });
        }
        inputs.objects().put("payload",form);
    }

    HttpRequest request(HttpRequest.Builder builder,URI target,Map<String,List<String>> headers,byte[] bytes) {
        if (target.getRawQuery()!=null || !path.equals(target.getRawPath())) throw new IllegalArgumentException();
        var args = new TreeMap<String,String>();
        try { JSON.readTree(bytes).fields().forEachRemaining(e -> args.put(e.getKey(),e.getValue().asText())); }
        catch (IOException invalid) { throw new IllegalArgumentException("Invalid position form"); }
        if (headers.containsKey(SESSION)) {
            if (!Set.of("jimi.device.location.get","jimi.device.track.list").contains(args.get("method")))
                throw new IllegalArgumentException();
            args.put("access_token",headers.get(SESSION).getFirst());
        } else {
            if (!args.keySet().equals(Set.of("user_id","user_pwd_md5"))) throw new IllegalArgumentException();
            args.put("method","jimi.oauth.token.get");
            args.put("expires_in","7200");
        }
        args.put("app_key",key);
        args.put("v","1.0");
        args.put("timestamp",DATE.format(Instant.now()));
        args.put("sign_method","md5");
        args.put("format","json");
        var canonical = new StringBuilder(secret);
        args.forEach((k,v) -> { if (!v.isEmpty()) canonical.append(k).append(v); });
        args.put("sign",md5(canonical.append(secret).toString()).toUpperCase(Locale.ROOT));
        String body = args.entrySet().stream().map(e -> e.getKey()+"="+URLEncoder.encode(e.getValue(),UTF_8))
                .collect(Collectors.joining("&"));
        return builder.header("Content-Type","application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body,UTF_8)).build();
    }

    static byte[] check(Map<String,List<String>> headers,byte[] bytes,AuthBinding auth) {
        if (headers.containsKey(SESSION)) {
            DirectoryGrant.rejectTokenEcho(bytes,headers.get(SESSION).getFirst());
            return bytes;
        }
        try {
            var login = JSON.readTree(bytes);
            var data = login.path("result");
            var token = data.has("accessToken") ? data.get("accessToken") : data.path("access_token");
            int seconds = data.path("expiresIn").asInt(data.path("expires_in").asInt());
            if (!"0".equals(login.path("code").asText()) || !token.isTextual() || token.asText().isBlank()
                    || auth.echoed(token) || seconds<60) throw new IllegalArgumentException("Invalid position grant");
            var out = JSON.createObjectNode();
            out.putObject("result").set("accessToken",token);
            return JSON.writeValueAsBytes(out);
        } catch (IOException invalid) { throw new IllegalArgumentException("Invalid position response"); }
    }
}
