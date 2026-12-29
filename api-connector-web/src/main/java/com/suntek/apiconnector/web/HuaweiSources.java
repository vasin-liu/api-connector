package com.suntek.apiconnector.web;

import org.springframework.core.env.Environment;
import org.springframework.web.servlet.function.ServerRequest;
import org.springframework.web.servlet.function.ServerResponse;

import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;
import static java.nio.charset.StandardCharsets.UTF_8;

final class HuaweiSources {
    private final byte[] authorization;
    private final List<String> codes;

    private HuaweiSources(String token, String configured) {
        authorization = ("Bearer "+token).getBytes(UTF_8);
        codes = Arrays.stream(configured.split(",",-1)).map(String::strip).toList();
        if (token.isBlank() || codes.stream().anyMatch(code -> !code.matches("[A-Za-z0-9_.-]+") || code.equals(token)))
            throw new IllegalArgumentException("Invalid Huawei source configuration");
    }

    static HuaweiSources load(Environment env) {
        if (!env.getProperty("huawei-sources.enabled",Boolean.class,false)) return null;
        return new HuaweiSources(env.getRequiredProperty("huawei-sources.token"),
                env.getRequiredProperty("huawei-sources.codes"));
    }

    ServerResponse read(ServerRequest request) {
        String header = request.headers().firstHeader("Authorization");
        if (header == null || !MessageDigest.isEqual(authorization,header.getBytes(UTF_8)))
            return ServerResponse.status(401).build();
        return ServerResponse.ok().header("Cache-Control","no-store").body(codes);
    }
}
