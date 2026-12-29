package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.*;
import java.net.http.HttpRequest;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.core.env.Environment;

final class HuaweiIvs {
    static final String LOGIN = "/loginInfo/login/v1.0";
    private final String user, password;
    private volatile String session;
    private long started;

    HuaweiIvs(String user,String password) {
        this.user=user;
        this.password=password;
    }

    static Set<String> codes(Environment env) {
        var codes = new LinkedHashSet<String>();
        for (String code : env.getRequiredProperty("huawei-sources.codes").split(",",-1)) {
            if (!code.strip().matches("[A-Za-z0-9_-]+") || !codes.add(code.strip()))
                throw new IllegalArgumentException("Invalid IVS code");
        }
        return codes;
    }

    HttpRequest login(HttpRequest.Builder builder) {
        var body = new ObjectMapper().createObjectNode().put("userName",user).put("password",password);
        return builder.POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();
    }

    void authorize(HttpRequest.Builder builder,URI target) {
        if (LOGIN.equals(target.getRawPath()) && target.getRawQuery()==null) return;
        String cookie = session;
        if (cookie==null || !Set.of("/users/logout","/device/deviceList/v1.0","/video/rtspurl/v1.0").contains(target.getRawPath()))
            throw new IllegalArgumentException();
        builder.header("Cookie","JSESSIONID="+cookie);
    }

    private void open(ObjectMapper json,OperationExecutor executor) throws IOException, InterruptedException, TimeoutException {
        var reply = executor.executeResponse("huaweiivs.login",Map.of(),Set.of(),Map.of());
        var body = json.readTree(reply.bytes());
        if (body==null || !"0".equals(body.path("resultCode").asText())) throw new IOException();
        var cookies = reply.headers().allValues("Set-Cookie").stream().flatMap(v -> HttpCookie.parse(v).stream())
                .filter(c -> "JSESSIONID".equals(c.getName()) && !c.hasExpired()).toList();
        if (cookies.size()!=1 || !cookies.getFirst().getValue().matches("[A-Za-z0-9._~+=/-]+")) throw new IOException();
        session = cookies.getFirst().getValue();
        started = System.nanoTime();
    }

    synchronized JsonNode run(ObjectMapper json,OperationRegistry.Operation op,RequestInputs inputs,OperationExecutor executor)
            throws IOException, InterruptedException, TimeoutException {
        boolean logout = op.id().equals("huaweiivs.usersLogout");
        inputs.values().clear();
        if (op.id().equals("huaweiivs.deviceDeviceList")) {
            var payload = inputs.objects().remove("payload");
            for (String key : List.of("deviceType","fromIndex","toIndex"))
                inputs.values().put(key,payload.path(key).asText(""));
        }
        if (session==null || System.nanoTime()-started>=TimeUnit.MINUTES.toNanos(25)) open(json,executor);
        try {
            var body = json.readTree(executor.execute(op.id(),inputs.values(),inputs.raw(),inputs.objects()));
            if (!(body instanceof ObjectNode result) || !result.path("resultCode").asText().matches("-?[0-9]+")
                    || result.toString().contains(session) || result.toString().contains(password)) throw new IOException();
            if (logout) result.retain("data","resultCode");
            else if (op.id().equals("huaweiivs.videoRtspurl")) {
                result.retain("resultCode","rtspURL");
                if ("0".equals(result.path("resultCode").asText())) {
                    URI stream = URI.create(result.path("rtspURL").asText());
                    if (stream.getHost()==null || stream.getUserInfo()!=null || !"rtsp".equalsIgnoreCase(stream.getScheme()))
                        throw new IOException();
                }
            } else result.retain("resultCode","cameraBriefInfos","shadowCameraBriefInfos","audioBriefInfos",
                    "alarmBriefInfos","cameraBriefExInfos","cameraBriefInfosV2");
            checkFields(result);
            return result;
        } catch (IOException | TimeoutException | InterruptedException | RuntimeException failure) {
            session=null;
            throw failure;
        } finally {
            if (logout) session=null;
        }
    }

    private static void checkFields(JsonNode node) throws IOException {
        for (var entry : node.properties())
            if (entry.getKey().toLowerCase(Locale.ROOT).matches(".*(password|secret|token|cookie|passwd).*"))
                throw new IOException();
        for (var value : node) if (value.isContainerNode()) checkFields(value);
    }
}
