package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.*;
import java.io.IOException;
import java.net.*;
import java.net.http.HttpRequest;
import java.security.*;
import java.time.LocalDateTime;
import java.time.format.*;
import java.util.*;
import java.util.stream.Collectors;
import static java.nio.charset.StandardCharsets.UTF_8;

final class ParkingAccess {
    private static final String LOGIN = "/api/token";
    private static final String ROOT = "/api/third/jd/";
    private static final String SESSION = "X-Parking-Session";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Map<String,String> TARGETS = Map.of("/pyzhbc/jdParkList",ROOT+"park/list",
            "/pyzhbc/jdBerthList",ROOT+"berth/list","/pyzhbc/jdEquOrderList",ROOT+"equOrder/list",
            "/pyzhbc/jdPublicServiceInformation",ROOT+"public/service/information");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);
    private final String app,secret,version;

    ParkingAccess(String app,String secret,String version) {
        if (!app.matches("[A-Za-z0-9._-]+") || !version.matches("[A-Za-z0-9._-]+"))
            throw new IllegalArgumentException("Invalid parking configuration");
        this.app=app;
        this.secret=secret;
        this.version=version;
    }

    static boolean valid(OperationRegistry.Operation op,JsonNode root) {
        var grant = root.at("/requests/login");
        var read = root.at("/requests/read");
        return "PYZHBC".equals(op.instance()) && "GET".equals(op.method()) && TARGETS.containsKey(op.path())
                && root.path("requests").size()==2 && root.at("/session/loginBeforeBusiness").asBoolean()
                && "GET".equals(grant.path("method").asText()) && !grant.has("query")
                && ("{execution.baseUrl}"+LOGIN).equals(grant.path("url").asText())
                && "GET".equals(read.path("method").asText()) && !read.has("body")
                && ("{execution.baseUrl}"+TARGETS.get(op.path())).equals(read.path("url").asText())
                && "session.token".equals(read.at("/headers/"+SESSION+"/secretVar").asText())
                && "HEADER".equals(read.at("/headers/"+SESSION+"/sink").asText())
                && "$.value.token".equals(root.at("/flows/authentication/steps/1/extract/from/jsonpath").asText())
                && read.path("query").size()==op.parameters().size()
                && op.parameters().stream().allMatch(p -> ("{execution."+p.name()+"}").equals(
                        read.path("query").path(p.name()).path("template").asText()));
    }

    static void validate(RequestInputs inputs) {
        for (var key : List.of("startTime","endTime","updatedTime")) {
            String value = inputs.values().get(key);
            if (value==null) continue;
            if (value.isEmpty()) { inputs.values().remove(key); continue; }
            try { LocalDateTime.parse(value,DATE); }
            catch (DateTimeParseException invalid) { throw new IllegalArgumentException("Invalid parking date"); }
        }
    }

    void sign(HttpRequest.Builder builder,URI target,Map<String,List<String>> headers) {
        var args = new TreeMap<String,String>();
        if (LOGIN.equals(target.getRawPath())) {
            if (target.getRawQuery()!=null || headers.containsKey(SESSION)) throw new IllegalArgumentException();
        } else {
            if (!TARGETS.containsValue(target.getRawPath())) throw new IllegalArgumentException();
            String query = target.getRawQuery();
            if (query!=null && !query.isEmpty()) for (String pair : query.split("&")) {
                String[] parts = pair.split("=",2);
                if (parts.length!=2 || !Set.of("startTime","endTime","updatedTime","page","size").contains(parts[0])
                        || args.put(parts[0],URLDecoder.decode(parts[1],UTF_8))!=null) throw new IllegalArgumentException();
            }
            args.put("token",headers.get(SESSION).getFirst());
        }
        args.put("app_id",app);
        args.put("version",version);
        args.put("timestamp",Long.toString(System.currentTimeMillis()));
        String canonical = args.entrySet().stream().map(e -> e.getKey()+"="+e.getValue()).collect(Collectors.joining("&"));
        try {
            var hash = MessageDigest.getInstance("SHA-1").digest((canonical+secret).getBytes(UTF_8));
            args.put("sign",HexFormat.of().withUpperCase().formatHex(hash));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("Missing parking digest",failure);
        }
        args.remove("app_id");
        args.remove("version");
        String query = args.entrySet().stream().map(e -> e.getKey()+"="+OperationExecutor.encode(e.getValue()))
                .collect(Collectors.joining("&"));
        builder.uri(target.resolve(target.getRawPath()+"?"+query))
                .header("Inner-Access-Authorization","{\"app_id\":\""+app+"\",\"version\":\""+version+"\"}")
                .header("Ourclient","zhht");
    }

    void check(URI target,Map<String,List<String>> headers,byte[] bytes,AuthBinding auth) {
        try {
            var body = JSON.readTree(bytes);
            if (body==null || auth.echoed(body)) throw new IllegalArgumentException();
            if (LOGIN.equals(target.getRawPath())) {
                var token = body.at("/value/token");
                if (!body.path("state").asText().equals("10000") || !token.isTextual()
                        || !token.asText().matches("[!-~]+") || body.at("/value/expire").asInt()<160)
                    throw new IllegalArgumentException("Invalid parking grant");
            } else DirectoryGrant.rejectTokenEcho(bytes,headers.get(SESSION).getFirst());
        } catch (IOException invalid) {
            throw new IllegalArgumentException("Invalid parking response");
        }
    }
}
