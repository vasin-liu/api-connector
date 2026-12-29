package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.*;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.security.*;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

final class VehicleAccess {
    private static final String LOGIN = "/openapi-platform/api/getAccessToken";
    private static final String LIST = "/openapi-server/slvapi/getVehicleList";
    private static final String TRACK = "/openapi-server/slvapi/batchGetVehicleList";
    private static final String SESSION = "X-Vehicle-Session";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final SecureRandom RANDOM = new SecureRandom();
    private final String client,secret,source;

    VehicleAccess(String client,String secret,String source) {
        if (!source.matches("[!-~]+")) throw new IllegalArgumentException("Invalid vehicle source");
        this.client=client;
        this.secret=secret;
        this.source=source;
    }

    static boolean valid(OperationRegistry.Operation op,JsonNode root) {
        var grant = root.at("/requests/login");
        var read = root.at("/requests/read");
        boolean post = op.path().equals("/xinshiqi/getTrackList");
        return "XINSHIQI".equals(op.instance()) && (post || op.path().equals("/xinshiqi/getVehicleList"))
                && (post?"POST":"GET").equals(op.method()) && root.path("requests").size()==2
                && root.at("/session/loginBeforeBusiness").asBoolean() && "GET".equals(grant.path("method").asText())
                && !grant.has("query") && ("{execution.baseUrl}"+LOGIN).equals(grant.path("url").asText())
                && op.method().equals(read.path("method").asText()) && !read.has("query")
                && ("{execution.baseUrl}"+(post?TRACK:LIST)).equals(read.path("url").asText())
                && "session.token".equals(read.at("/headers/"+SESSION+"/secretVar").asText())
                && "HEADER".equals(read.at("/headers/"+SESSION+"/sink").asText())
                && "$.data.accessToken".equals(root.at("/flows/authentication/steps/1/extract/from/jsonpath").asText())
                && (!post || "{execution.payload}".equals(root.at("/flows/business/steps/0/input/object").asText()))
                && !read.at("/replay/allowAutomaticReplay").asBoolean(true) && read.at("/replay/maxAttempts").asInt()==1;
    }

    static void prepare(RequestInputs inputs) {
        var vin = inputs.objects().get("payload").path("vin");
        if (!vin.isArray() || vin.isEmpty()) throw new IllegalArgumentException();
        for (var value : vin) if (!value.isTextual() || value.asText().isBlank()) throw new IllegalArgumentException();
        inputs.objects().put("payload",vin);
    }

    void sign(HttpRequest.Builder builder,URI target,Map<String,List<String>> headers) {
        if (target.getRawQuery()!=null) throw new IllegalArgumentException();
        if (LOGIN.equals(target.getRawPath())) {
            builder.uri(target.resolve(LOGIN+"?client_id="+OperationExecutor.encode(client)
                    +"&client_secret="+OperationExecutor.encode(secret)+"&grant_type=client_credentials"))
                    .header("Content-Type","application/x-www-form-urlencoded");
            return;
        }
        if (!Set.of(LIST,TRACK).contains(target.getRawPath())) throw new IllegalArgumentException();
        String stamp = Long.toString(System.currentTimeMillis()/1000);
        String nonce = Integer.toString(10*(1+RANDOM.nextInt(9))+1+RANDOM.nextInt(9));
        String[] parts = {stamp,nonce,secret};
        Arrays.sort(parts);
        try {
            String sign = HexFormat.of().withUpperCase().formatHex(MessageDigest.getInstance("SHA-1")
                    .digest(String.join("",parts).getBytes(UTF_8)));
            builder.uri(target.resolve(target.getRawPath()+"?access_token="+OperationExecutor.encode(headers.get(SESSION).getFirst())
                    +"&timeStamp="+stamp+"&nonce="+nonce+"&signature="+sign)).header("X-from",source);
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("Missing vehicle digest",failure);
        }
    }

    static void check(URI target,Map<String,List<String>> headers,byte[] bytes,AuthBinding auth) {
        if (!LOGIN.equals(target.getRawPath())) {
            DirectoryGrant.rejectTokenEcho(bytes,headers.get(SESSION).getFirst());
            return;
        }
        try {
            var body = JSON.readTree(bytes);
            var token = body.at("/data/accessToken");
            if (!body.path("code").asText().equals("200") || !token.isTextual() || token.asText().isBlank()
                    || auth.echoed(token) || body.at("/data/expiresIn").asInt()<60)
                throw new IllegalArgumentException("Invalid vehicle grant");
        } catch (IOException invalid) {
            throw new IllegalArgumentException("Invalid vehicle response");
        }
    }
}
