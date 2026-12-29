package com.suntek.apiconnector.web;

import java.security.*;
import java.time.Clock;
import java.util.*;
import java.util.function.Function;
import static java.nio.charset.StandardCharsets.UTF_8;

final class Yhb {
    static final String PATH = "/webservice/api/auth/getExteriorAuthUserInfo";
    private final SecureRandom random = new SecureRandom();
    private final String passId, secret;

    Yhb(String version, Function<String,String> config) {
        passId = config.apply("app-id");
        secret = switch (version) {
            case "v1.2" -> config.apply("app-secret");
            case "v2" -> null;
            default -> throw new IllegalArgumentException("Invalid YHB version");
        };
    }

    void bind(RequestInputs inputs, Clock clock) {
        String token = inputs.values().get("userToken");
        if (token==null || token.isBlank() || token.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException();
        String timestamp = Long.toString(secret==null ? clock.millis() : clock.instant().getEpochSecond());
        String nonce = secret==null ? String.format(Locale.ROOT,"%010d",random.nextLong(10_000_000_000L))
                : Integer.toString(random.nextInt(1,99));
        inputs.values().put("passId",passId);
        inputs.values().put("timestamp",timestamp);
        inputs.values().put("nonce",nonce);
        inputs.raw().add("passId");
    }

    void sign(java.net.http.HttpRequest.Builder request,java.net.URI uri,Map<String,List<String>> headers) {
        if (!PATH.equals(uri.getRawPath()) || uri.getRawQuery()!=null) throw new IllegalArgumentException();
        if (secret==null) return;
        String time = SupportGps.header(headers,"x-yhb-timestamp");
        String nonce = SupportGps.header(headers,"x-yhb-nonce");
        try {
            var digest = MessageDigest.getInstance("SHA-256").digest((time+secret+nonce+time).getBytes(UTF_8));
            request.header("x-yhb-signature",HexFormat.of().withUpperCase().formatHex(digest));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }
}
