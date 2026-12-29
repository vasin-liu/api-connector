package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.net.http.HttpRequest;
import java.security.GeneralSecurityException;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import static java.nio.charset.StandardCharsets.UTF_8;

final class TrackBody {
    private static final String PATH = "/open-api/device/gpsTrackList";
    private final String key;
    private final SecretKeySpec secret;

    TrackBody(String key,String secret) {
        this.key = key;
        this.secret = new SecretKeySpec(secret.getBytes(UTF_8),"HmacSHA256");
    }

    static boolean valid(OperationRegistry.Operation op,JsonNode root) {
        var request = root.at("/requests/schedule");
        return "XINYUE".equals(op.instance()) && "/xinyuezhilian/getTrackList".equals(op.path())
                && "POST".equals(op.method()) && root.path("requests").size()==1 && op.inputProjection()!=null
                && "POST".equals(request.path("method").asText()) && ("{execution.baseUrl}"+PATH).equals(request.path("url").asText())
                && !request.has("query") && request.path("headers").size()==2
                && "{execution.payload}".equals(root.at("/flows/business/steps/0/input/object").asText())
                && "jsonBody".equals(request.at("/body/pipeline").asText())
                && !request.at("/replay/allowAutomaticReplay").asBoolean(true) && request.at("/replay/maxAttempts").asInt()==1;
    }

    static void prepare(RequestInputs inputs) {
        var body = (ObjectNode)inputs.objects().get("payload");
        if (body.path("imei").asText("").isBlank()) throw new IllegalArgumentException();
        for (var type : body.path("locationTypes")) if (!type.canConvertToInt()) throw new IllegalArgumentException();
        for (String name : List.of("startTime","endTime","locationTypes"))
            if (!body.has(name)) body.putNull(name);
    }

    void sign(HttpRequest.Builder builder,URI target,byte[] body) {
        if (!PATH.equals(target.getRawPath()) || target.getRawQuery()!=null) throw new IllegalArgumentException();
        String timestamp = Long.toString(System.currentTimeMillis());
        String nonce = UUID.randomUUID().toString().replace("-","");
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(secret);
            mac.update(("X-Api-AppKey="+key+"&X-Api-Body=").getBytes(UTF_8));
            mac.update(body);
            mac.update(("&X-Api-Nonce="+nonce+"&X-Api-Timestamp="+timestamp).getBytes(UTF_8));
            builder.header("X-Api-AppKey",key).header("X-Api-Timestamp",timestamp).header("X-Api-Nonce",nonce)
                    .header("X-Api-Signature",Base64.getEncoder().encodeToString(mac.doFinal()));
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("Missing track signature provider",failure);
        }
    }
}
