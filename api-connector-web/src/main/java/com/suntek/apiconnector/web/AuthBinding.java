package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.suntek.apiconnector.runtime.client.Phase0ApiClient;
import org.springframework.core.env.Environment;

import java.net.URI;
import java.util.*;

import static java.nio.charset.StandardCharsets.UTF_8;

/** One binding per instance. Only the runtime owns token and cookie state. */
final class AuthBinding {
    final AuthProfile profile;
    final PciStream stream;
    final HuaweiIvs ivs;
    final IdentitySearch identitySearch;
    final ResourceSession resource;
    final DirectoryGrant directory;
    final MetroRequest metro;
    final ParkingAccess parkingAccess;
    final VehicleAccess vehicleAccess;
    final TrackBody track;
    final SupportGps gps;
    final GzPark gzPark;
    final String smsCredentials;
    final String passwordPath;
    final boolean publicSso;
    final Yhb yhb;
    final GzGateway gateway;
    final boolean fileTicket;
    final AgitsGrant agits;
    final PositionForm position;
    final OmofRead omof;
    private final Map<String,String> secrets = new HashMap<>();
    private final String platformDigest;
    private final Map<String,String> callbacks = new HashMap<>();
    private final Map<String,String> login = new HashMap<>();
    private final Map<String,String> eventHeaders = new HashMap<>();
    private final Map<String,String> paths = new HashMap<>();

    AuthBinding(AuthProfile profile, Environment env, String prefix, String caller) {
        this.profile = profile;
        var seen = new HashSet<String>();
        seen.add(caller);
        java.util.function.Function<String,String> resolve = property -> {
            String value = env.getRequiredProperty(prefix + property);
            if (value.isBlank() || !seen.add(value)) throw new IllegalArgumentException("Invalid credentials for " + prefix);
            return value;
        };
        profile.credentials().forEach((name, c) -> {
            if (!"bodyKey".equals(name)) secrets.put(c.ref(), resolve.apply(c.property()));
        });
        gateway = prefix.startsWith("gzgw") ? new GzGateway(prefix,property -> {
            String value = resolve.apply(property);
            secrets.put("gateway/"+property,value);
            return value;
        }) : null;
        if ("cetc.".equals(prefix) && secrets.get("secret/cetc/app-secret").getBytes(java.nio.charset.StandardCharsets.UTF_8).length!=16)
            throw new IllegalArgumentException("Invalid event key length");
        if ("hpgovsms.".equals(prefix)) {
            String cid = resolve.apply("app-id");
            String pass = resolve.apply("app-secret");
            secrets.put("sms/pass",pass);
            smsCredentials = "&cid="+OperationExecutor.encode(cid)+"&pass="+OperationExecutor.encode(pass);
        } else smsCredentials = null;
        passwordPath = switch (prefix) {
            case "publicinsert." -> "/sysmanager/api/sysUser/insert";
            case "publicupdate." -> "/sysmanager/api/sysUser/update";
            case "publicmodify." -> "/sysmanager/inner/sysUser/modifyPassword";
            case "publicreset." -> "/sysmanager/inner/sysUser/resetPassword";
            default -> null;
        };
        publicSso = Set.of("publicsso.","idpsuser.","tcplalive.").contains(prefix);
        yhb = "yhb.".equals(prefix) ? new Yhb(env.getRequiredProperty("yhb.version"),property -> {
            String value = resolve.apply(property);
            secrets.put("yhb/"+property,value);
            return value;
        }) : null;
        gzPark = prefix.startsWith("gzpark") ? new GzPark(prefix,property -> {
            String value = resolve.apply(property);
            if (!"target-url".equals(property)) secrets.put("gzpark/"+property,value);
            return value;
        }) : null;
        gps = profile.credentials().containsKey("agreedKey") ? new SupportGps(property -> {
            String value = env.getRequiredProperty(prefix + property);
            if (value.isBlank() || value.equals(caller)) throw new IllegalArgumentException("Invalid GPS configuration");
            secrets.put("gps/"+property,value);
            return value;
        }) : null;
        track = profile.credentials().containsKey("trackSecret")
                ? new TrackBody(secrets.get("secret/xinyue/app-key"),secrets.get("secret/xinyue/app-secret")) : null;
        vehicleAccess = profile.credentials().containsKey("vehicleSecret")
                ? new VehicleAccess(secrets.get("secret/xinshiqi/client-id"),secrets.get("secret/xinshiqi/client-secret"),
                        env.getRequiredProperty(prefix+"x-from")) : null;
        parkingAccess = profile.credentials().containsKey("parkingSecret")
                ? new ParkingAccess(secrets.get("secret/pyzhbc/app-id"),secrets.get("secret/pyzhbc/app-secret"),
                        env.getRequiredProperty(prefix+"version")) : null;
        var digest = profile.credentials().get("platformDigest");
        platformDigest = digest == null ? null : PlatformRead.digest(secrets.get(digest.ref()));
        var bodyKey = profile.credentials().get("bodyKey");
        if (bodyKey != null) {
            String access = secrets.get(profile.credentials().get("accessKey").ref());
            secrets.put(bodyKey.ref(), JsonNodeFactory.instance.textNode(access).toString());
        }
        if (profile.signature() != null && profile.signature().eventHeaders()) {
            eventHeaders.put("appId",resolve.apply("app-id"));
            eventHeaders.put("operationUserId",env.getProperty(prefix+"operation-user-id","1"));
            eventHeaders.put("operationUserName",env.getProperty(prefix+"operation-user-name","idps"));
            eventHeaders.put("operationUserCode",env.getProperty(prefix+"operation-user-code","idps"));
            eventHeaders.put("operationAppCode",env.getProperty(prefix+"operation-app-code","jtdn"));
            if (eventHeaders.values().stream().anyMatch(v -> v.isBlank() || !v.matches("[ -~]+")))
                throw new IllegalArgumentException("Invalid event header");
        }
        metro = profile.signature() != null && profile.signature().metroHeaders()
                ? new MetroRequest(resolve.apply("pass-id"),path(env.getRequiredProperty(prefix+"query-path"))) : null;
        var session = profile.session();
        agits = session!=null && "X-Agits-Session".equals(session.tokenHeader())
                ? new AgitsGrant(resolve.apply("client-id"),resolve.apply("client-secret")) : null;
        fileTicket = session!=null && "X-File-Session".equals(session.tokenHeader());
        position = PositionForm.enabled(profile) ? new PositionForm(resolve.apply("app-key"),resolve.apply("app-secret"),
                path(env.getRequiredProperty(prefix+"api-path"))) : null;
        omof = OmofRead.enabled(profile) ? new OmofRead(env,prefix) : null;
        stream = "pcistream.".equals(prefix) ? new PciStream(resolve.apply("authorization")) : null;
        ivs = prefix.startsWith("huawei-ivs.") ? new HuaweiIvs(resolve.apply("user"),resolve.apply("password")) : null;
        identitySearch = "identitysearch.".equals(prefix) ? new IdentitySearch(env) : null;
        resource = session != null && session.resourceGrant() ? new ResourceSession(env,prefix) : null;
        directory = session != null && session.directoryGrant() ? new DirectoryGrant(
                path(env.getRequiredProperty(prefix+"login-path")),path(env.getRequiredProperty(prefix+"data-path")),
                resolve.apply(session.loginFields().get("clientId")),resolve.apply(session.loginFields().get("clientSecret"))) : null;
        if (agits!=null) {
            paths.put("loginPath",AgitsGrant.LOGIN);
            paths.put("businessPath",AgitsGrant.READ);
        } else if (position!=null) {
            paths.put("loginPath",position.path);
            login.put("user_id",resolve.apply("account"));
            String password = resolve.apply("password");
            secrets.put("position-password",password);
            login.put("user_pwd_md5",PositionForm.md5(password));
        } else if (omof!=null) {
            paths.put("loginPath",OmofRead.LOGIN);
            session.loginFields().forEach((field,property) -> login.put(field,resolve.apply(property)));
        } else if (session != null && session.videoGrant()) {
            paths.put("loginPath",IvspEvents.enabled(profile) ? IvspEvents.LOGIN : VideoAccount.LOGIN);
            if (IvspEvents.enabled(profile) && prefix.equals("ivspsubscribe.")) {
                callbacks.put("httpAddressMaster",env.getRequiredProperty(prefix+"master"));
                callbacks.put("httpAddressStandby",env.getProperty(prefix+"standby",""));
                if (callbacks.get("httpAddressMaster").isBlank()) throw new IllegalArgumentException("Missing callback");
            }
            login.put("platFlag",resolve.apply("app-id"));
            String secret = resolve.apply("app-secret");
            secrets.put("video-password",secret);
            login.put("password",VideoAccount.digest(secret,env.getProperty(prefix+"digest","MD5")));
        } else if (directory != null) {
            paths.put("loginPath",directory.loginPath());
        } else if (session != null && (session.fleetGrant() || session.privilegeGrant())) {
            paths.put("loginPath",session.privilegeGrant() ? PrivilegeVehicle.LOGIN : FleetRead.LOGIN);
            session.loginFields().forEach((field,property) -> login.put(field,resolve.apply(property)));
        } else if (resource != null) {
            paths.put("loginPath",ResourceSession.LOGIN);
            session.loginFields().forEach((field, property) -> login.put(field, resolve.apply(property)));
        } else if (session != null) {
            paths.put("loginPath", path(env.getRequiredProperty(prefix + session.loginPath())));
            paths.put("businessPath", path(env.getRequiredProperty(prefix + session.businessPath())));
            if (fileTicket && (!Goldmsg.LOGIN.equals(paths.get("loginPath")) || !Goldmsg.FILES.equals(paths.get("businessPath"))))
                throw new IllegalArgumentException("Unexpected file endpoint");
            if (paths.get("loginPath").equals(paths.get("businessPath")))
                throw new IllegalArgumentException("Login and business paths must differ");
            session.loginFields().forEach((field, property) -> login.put(field, resolve.apply(property)));
        }
    }

    private static String path(String value) {
        if (!value.matches("(/[A-Za-z0-9._~-]+)+") || !URI.create(value).normalize().toString().equals(value))
            throw new IllegalArgumentException("Invalid session endpoint");
        return value;
    }

    void install(Phase0ApiClient client) {
        for (var credential : profile.credentials().values()) {
            String value = secrets.get(credential.ref());
            if (credential.equals(profile.credentials().get("peakToken"))) value = "Bearer "+value;
            if (credential.equals(profile.credentials().get("platformDigest"))) value = platformDigest;
            if (PmsRead.enabled(profile) && credential.equals(profile.credentials().get("appkey")))
                value = new String(com.fasterxml.jackson.core.io.JsonStringEncoder.getInstance().quoteAsString(value));
            client.secrets().put(credential.ref(), credential.queryEncoded() ? OperationExecutor.encode(value) : value);
        }
    }

    private static final java.util.concurrent.atomic.AtomicLong LAST_ID = new java.util.concurrent.atomic.AtomicLong();
    private static final java.time.format.DateTimeFormatter OFFSET_SECONDS =
            java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");

    private static void canonicalGet(RequestInputs inputs) {
        var values = inputs.values();
        values.replaceAll((name, value) -> OperationExecutor.encode(value).replace("*","%2A").replace("%7E","~"));
        String query = values.entrySet().stream().map(e -> e.getKey()+"="+e.getValue()).sorted()
                .collect(java.util.stream.Collectors.joining("&"));
        values.put("canonicalQuery", query);
        values.put("timestamp", java.time.ZonedDateTime.now().format(OFFSET_SECONDS));
        values.put("snowflake",nextRequestId());
        inputs.raw().addAll(values.keySet());
    }

    static String nextRequestId() {
        long candidate = ((System.currentTimeMillis() - 1288834974657L) << 22)
                | java.util.concurrent.ThreadLocalRandom.current().nextLong(1L << 22);
        return Long.toString(LAST_ID.updateAndGet(previous -> Math.max(previous+1, candidate)));
    }

    void bind(RequestInputs inputs, OperationRegistry.Operation op) {
        if ("CETC".equals(op.instance())) {
            var event = inputs.objects().remove("payload");
            for (String key : List.of("alarmNo","alarmTime","deviceCode","type","factory","picPath","videoPath"))
                if (event.path(key).asText("").isBlank()) throw new IllegalArgumentException();
            inputs.values().put("eventJson",event.toString());
            inputs.raw().add("eventJson");
        }
        if (agits!=null) AgitsGrant.bind(inputs);
        if (fileTicket) Goldmsg.validate(inputs.objects().get("payload"));
        if (gzPark!=null) gzPark.bind(inputs);
        if (gps!=null) gps.bind(inputs);
        if (track!=null) TrackBody.prepare(inputs);
        if (position!=null) PositionForm.prepare(op,inputs);
        if (omof!=null) omof.bind(inputs);
        if (vehicleAccess!=null && op.method().equals("POST")) VehicleAccess.prepare(inputs);
        if (parkingAccess!=null) ParkingAccess.validate(inputs);
        if (IvspEvents.enabled(profile)) IvspEvents.prepare(op,inputs,callbacks);
        if (PmsRead.enabled(profile)) PmsRead.bind(op, inputs);
        if (profile.signature() != null && profile.signature().canonicalGet()) {
            canonicalGet(inputs);
            for (var param : op.parameters())
                if (param.query() != null && param.query().optional()) inputs.values().putIfAbsent(param.variable(), "");
        }
        inputs.values().putAll(eventHeaders);
        inputs.raw().addAll(eventHeaders.keySet());
        var query = profile.signedQuery();
        if (query != null) {
            var aliases = new HashSet<String>();
            for (var p : op.parameters()) {
                if (p.source() == OperationRegistry.Source.SERVER_KEY) aliases.add(p.variable());
            }
            inputs.values().put(query.timestamp(), Long.toString(System.currentTimeMillis()));
            inputs.values().put(query.digest(), query.sign(inputs.values(),
                    secrets.get(profile.credentials().get("accessKey").ref()),
                    secrets.get(profile.credentials().get("secretKey").ref()), aliases));
        }
        if (profile.session() == null) return;
        var body = JsonNodeFactory.instance.objectNode();
        login.forEach(body::put);
        inputs.objects().put("loginBody", body);
        inputs.values().putAll(paths);
        inputs.raw().addAll(paths.keySet());
        if (directory != null) {
            inputs.values().put("businessPath",directory.businessPath(op.path()));
            inputs.raw().add("businessPath");
        }
        if (resource != null) resource.bind(inputs,op.resourcePath());
    }

    boolean allows(URI target, String name) {
        if (profile.session() != null) {
            if (agits!=null) return false;
            if (fileTicket) return name.equalsIgnoreCase("Content-Type");
            if (position!=null) return false;
            if (omof!=null) return omof.allows(target,name);
            if (IvspEvents.enabled(profile)) return IvspEvents.allows(target,name);
            if (profile.session().videoGrant()) return VideoAccount.allows(target,name);
            if (profile.session().privilegeGrant()) return PrivilegeVehicle.allows(target,name);
            if (profile.session().fleetGrant()) return FleetRead.allows(target,name);
            if (directory != null) return directory.allows(target,name);
            if (resource == null && (target.getRawQuery() != null || !paths.containsValue(target.getRawPath())))
                throw new IllegalArgumentException("Unexpected session endpoint");
            if (paths.get("loginPath").equals(target.getRawPath())) return name.equalsIgnoreCase("Content-Type");
        }
        return profile.headers().contains(name);
    }

    boolean echoed(JsonNode response) {
        if (response.isContainerNode()) {
            for (var child : response) if (echoed(child)) return true;
        }
        if (!response.isTextual()) return false;
        String text = response.textValue();
        return agits!=null && agits.echoed(text) || position!=null && position.echoed(text) || platformDigest != null && text.contains(platformDigest)
                || directory != null && directory.echoed(text) || secrets.values().stream().anyMatch(text::contains)
                || login.entrySet().stream().anyMatch(entry ->
                    !profile.session().identifiers().contains(entry.getKey()) && text.contains(entry.getValue()));
    }

    void checkResponse(URI target, Map<String,List<String>> headers, byte[] bytes) {
        if (PmsRead.enabled(profile)) PmsRead.rejectTokenEcho(target, bytes);
        if (omof!=null && target.getRawPath().equals(OmofRead.LOGIN)) OmofRead.checkLogin(bytes,this);
        if (profile.signature() == null && profile.session() == null) return;
        if (profile.session() != null && profile.session().videoGrant() && paths.get("loginPath").equals(target.getRawPath()))
            VideoAccount.checkLogin(bytes,this);
        if (profile.session() != null && profile.session().privilegeGrant() && PrivilegeVehicle.LOGIN.equals(target.getRawPath())) {
            try {
                var grant = new com.fasterxml.jackson.databind.ObjectMapper().readTree(bytes);
                var token = grant.at("/result/jwt_token");
                if (!"0".equals(grant.path("code").asText()) || !token.isTextual() || token.asText().isBlank())
                    throw new IllegalArgumentException("Invalid privilege login");
            } catch (java.io.IOException invalid) {
                throw new IllegalArgumentException("Invalid privilege login");
            }
        }
        if (target.getRawPath().equals(paths.get("loginPath"))) return;
        String body = new String(bytes, UTF_8);
        String sensitive = profile.session() == null ? profile.signature().header() : profile.session().tokenHeader();
        headers.forEach((name, values) -> {
            if (name.equalsIgnoreCase(sensitive) || name.equalsIgnoreCase("Cookie")) {
                for (String value : values) {
                    if (directory != null && name.equalsIgnoreCase("Authorization") && value.startsWith("Bearer "))
                        DirectoryGrant.rejectTokenEcho(bytes,value.substring(7));
                    if (!value.isBlank() && body.contains(value))
                        throw new IllegalArgumentException("Upstream echoed authentication material");
                }
            }
        });
    }
}
