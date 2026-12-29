package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

import static com.suntek.apiconnector.web.OperationRegistry.*;

final class ProtocolCheck {
    private static final Pattern VARIABLE = Pattern.compile("\\{execution\\.(\\w+)}");

    static void verify(Operation op, Instance instance, ObjectMapper json) throws IOException {
        try (var stream = ProtocolCheck.class.getResourceAsStream(op.protocol())) {
            require(stream != null, op);
            var options = new LoaderOptions();
            options.setAllowDuplicateKeys(false);
            Object document = new Yaml(new SafeConstructor(options)).load(stream);
            check(op, instance, json.valueToTree(document));
        }
    }

    static void check(Operation op, Instance instance, JsonNode root) {
        require(op.id().equals(root.at("/definition/id").asText()), op);
        var profile = instance.profile();
        require((op.event() != null) == (profile.signature() != null && profile.signature().eventHeaders()),op);
        if (op.event() != null) require(op.event().valid(op,root),op);
        var credentials = root.path("credentials");
        require(credentials.size() == profile.credentials().size(), op);
        profile.credentials().forEach((name, c) -> {
            var declaration = credentials.path(name);
            require(c.ref().equals(declaration.path("valueRef").asText())
                    && op.id().equals(declaration.path("apiId").asText()), op);
        });
        if ("PUBLIC_INSERT".equals(op.instance()) || "PUBLIC_UPDATE".equals(op.instance())) {
            boolean insert = "PUBLIC_INSERT".equals(op.instance());
            var request = root.at("/requests/lookup");
            require((insert ? "/publicService/addNewSysManageUser" : "/publicService/updateSysManageUserInfo").equals(op.path())
                    && "POST".equals(request.path("method").asText()) && root.path("requests").size()==1
                    && request.at("/replay/maxAttempts").asInt()==1 && !request.at("/replay/allowAutomaticReplay").asBoolean(true)
                    && ("{execution.baseUrl}/sysmanager/api/sysUser/"+(insert ? "insert" : "update"))
                    .equals(request.path("url").asText()),op);
            return;
        }
        if ("PUBLIC_MODIFY".equals(op.instance()) || "PUBLIC_RESET".equals(op.instance())) {
            String name = "PUBLIC_MODIFY".equals(op.instance()) ? "modifyPassword" : "resetPassword";
            var request = root.at("/requests/lookup");
            require(("/publicService/"+name).equals(op.path()) && "POST".equals(request.path("method").asText())
                    && root.path("requests").size()==1 && request.at("/replay/maxAttempts").asInt()==1
                    && !request.at("/replay/allowAutomaticReplay").asBoolean(true)
                    && ("{execution.baseUrl}/sysmanager/inner/sysUser/"+name).equals(request.path("url").asText()),op);
            return;
        }
        if ("viewdetail.person".equals(op.id())) {
            var request = root.at("/requests/read");
            require("GET".equals(request.path("method").asText()) && root.path("requests").size()==1
                    && "{execution.baseUrl}/archive-person-service/archive-person/{execution.personId}".equals(request.path("url").asText())
                    && "{execution.supplierCode}".equals(request.at("/query/SupplierCode/template").asText())
                    && request.at("/replay/maxAttempts").asInt()==1,op);
            return;
        }
        if ("HUAWEI_IVS".equals(op.instance())) {
            String path = switch (op.path()) {
                case "/huawei/deviceDeviceList" -> "/device/deviceList/v1.0";
                case "/huawei/videoRtspurl" -> "/video/rtspurl/v1.0";
                case "/huawei/usersLogout" -> "/users/logout";
                default -> throw new IllegalArgumentException();
            };
            boolean video = path.startsWith("/video/");
            var request = root.at(video ? "/requests/schedule" : "/requests/read");
            require((video ? "POST" : "GET").equals(request.path("method").asText())
                    && root.path("requests").size()==1 && request.at("/replay/maxAttempts").asInt()==1
                    && ("{execution.baseUrl}"+path).equals(request.path("url").asText()),op);
            return;
        }
        if ("IDPS_USER".equals(op.instance())) {
            var request = root.at("/requests/lookup");
            require("POST".equals(request.path("method").asText()) && root.path("requests").size()==1
                    && "{execution.baseUrl}/brain-auth/check/getUserInfo".equals(request.path("url").asText())
                    && request.at("/replay/maxAttempts").asInt()==1,op);
            return;
        }
        if ("TCPL_ALIVE".equals(op.instance())) {
            var request = root.at("/requests/lookup");
            require("PUT".equals(request.path("method").asText()) && root.path("requests").size()==1
                    && "{execution.baseUrl}/jg/AuthPlatform/token/keepalive".equals(request.path("url").asText())
                    && request.at("/replay/maxAttempts").asInt()==1
                    && !request.at("/replay/allowAutomaticReplay").asBoolean(true),op);
            return;
        }
        if ("PUBLIC_SSO".equals(op.instance())) {
            boolean check = op.path().equals("/publicService/validateSsoToken");
            var request = root.at(check ? "/requests/lookup" : "/requests/read");
            require((check ? "POST" : "GET").equals(request.path("method").asText())
                    && root.path("requests").size()==1 && request.at("/replay/maxAttempts").asInt()==1
                    && ("{execution.baseUrl}/sso/"+(check ? "validateToken" : "getUserInfo"))
                    .equals(request.path("url").asText()),op);
            return;
        }
        if ("HP_SMS".equals(op.instance())) {
            var request = root.at("/requests/schedule");
            require("POST".equals(request.path("method").asText()) && root.path("requests").size()==1
                    && "{execution.baseUrl}/emp/send".equals(request.path("url").asText())
                    && request.at("/replay/maxAttempts").asInt()==1
                    && !request.at("/replay/allowAutomaticReplay").asBoolean(true),op);
            return;
        }
        if ("YHB".equals(op.instance())) {
            var request = root.at("/requests/lookup");
            require("POST".equals(request.path("method").asText()) && root.path("requests").size()==1
                    && ("{execution.baseUrl}"+Yhb.PATH).equals(request.path("url").asText())
                    && request.at("/headers/Authorization").isMissingNode()
                    && request.at("/replay/maxAttempts").asInt()==1,op);
            return;
        }
        if ("NET_VIDEO".equals(op.instance())) {
            var read = root.at("/requests/read");
            String path = switch (op.path()) {
                case "/netPlatform/realTimeVideoUrl" -> "/play_real/{execution.deviceId}/{execution.streamId}";
                case "/netPlatform/historyVideoUrl" -> "/play_back/00000000000000000000/{execution.deviceId}/{execution.startTime}/{execution.endTime}";
                default -> throw new IllegalArgumentException();
            };
            require("GET".equals(read.path("method").asText()) && root.path("requests").size()==1
                    && ("{execution.baseUrl}"+path).equals(read.path("url").asText())
                    && !read.has("query") && !read.has("body") && read.at("/replay/maxAttempts").asInt()==1,op);
            return;
        }
        if ("UCC_READS".equals(op.instance())) {
            require(UccReads.valid(op,root),op);
            return;
        }
        if ("CETC".equals(op.instance())) {
            var request = root.at("/requests/collect");
            require("POST".equals(op.method()) && op.inputProjection()!=null && root.path("requests").size()==1
                    && "POST".equals(request.path("method").asText())
                    && "{execution.baseUrl}/detect/third/traffic/event/collect".equals(request.path("url").asText())
                    && "UNSAFE".equals(request.at("/replay/replayability").asText())
                    && !request.at("/replay/allowAutomaticReplay").asBoolean(true)
                    && request.at("/replay/maxAttempts").asInt()==1
                    && "wireBody".equals(request.at("/body/pipeline").asText())
                    && "cipher.sm4-ecb".equals(root.at("/pipelines/encryptBody/nodes/1/type").asText())
                    && "flow.ciphertext".equals(root.at("/pipelines/wireBody/nodes/0/config/parts/1/var").asText()),op);
            return;
        }
        if ("QYH_GPS".equals(op.instance()) || profile.credentials().containsKey("agreedKey")) {
            require("QYH_GPS".equals(op.instance()) && "POST".equals(op.method())
                    && "/qyh/supportVehicle/getGps".equals(op.path())
                    && profile.credentials().keySet().equals(Set.of("username","agreedKey"))
                    && root.path("requests").size()==2
                    && ("{execution.baseUrl}"+SupportGps.QUERY).equals(root.at("/requests/queryGps/url").asText())
                    && ("{execution.baseUrl}"+SupportGps.LOGIN).equals(root.at("/requests/getToken/url").asText()),op);
            return;
        }
        if ("TRAFFIC_MEIYA".equals(op.instance()) || profile.credentials().containsKey("trafficApp")) {
            require(CheckpointRead.valid(op,root),op);
            return;
        }
        if ("CHANGCHUN".equals(op.instance())) {
            var road = root.at("/requests/schedule");
            require("/changchun/roadnet/crossInfo/query".equals(op.path()) && op.method().equals("POST")
                    && "{execution.baseUrl}/api/v1/traffic/congestion/crossInfo".equals(road.path("url").asText())
                    && "POST".equals(road.path("method").asText()) && !road.has("query")
                    && road.path("headers").size()==5 && profile.credentials().isEmpty()
                    && "{execution.traceDate}".equals(road.at("/headers/X-Ait-Date").asText())
                    && "{execution.traceId}".equals(road.at("/headers/X-Ait-Request-Id").asText())
                    && "{execution.payload}".equals(root.at("/flows/business/steps/0/input/object").asText())
                    && !road.at("/replay/allowAutomaticReplay").asBoolean(true)
                    && road.at("/replay/maxAttempts").asInt()==1,op);
            return;
        }
        if ("JINGYI".equals(op.instance()) || profile.credentials().containsKey("unitSecret")) {
            require(UnitRead.valid(op,root),op);
            return;
        }
        if (FlowAlgorithm.applies(op) || profile.credentials().containsKey("peakToken")) {
            require(FlowAlgorithm.valid(op,profile,root),op);
            return;
        }
        if (profile.credentials().containsKey("trackSecret") || "XINYUE".equals(op.instance())) {
            require(TrackBody.valid(op,root),op);
            return;
        }
        if (profile.credentials().containsKey("vehicleSecret") || "XINSHIQI".equals(op.instance())) {
            require(VehicleAccess.valid(op,root),op);
            return;
        }
        if (profile.credentials().containsKey("parkingSecret") || "PYZHBC".equals(op.instance())) {
            require(ParkingAccess.valid(op,root),op);
            return;
        }
        if (PmsRead.enabled(profile)) {
            require(PmsRead.valid(op,profile,root), op);
            return;
        }
        if ("QYH_UAV".equals(op.instance())) {
            var page = root.at("/requests/read");
            require("/qyh/uavInfo".equals(op.path()) && "POST".equals(op.method())
                    && op.inputProjection() != null && profile.credentials().isEmpty()
                    && root.path("requests").size()==1 && !page.has("query")
                    && "{execution.baseUrl}/api/v2/pol/extdata/deviceList".equals(page.path("url").asText())
                    && "POST".equals(page.path("method").asText()) && page.path("headers").size()==2
                    && "application/json".equals(page.at("/headers/Content-Type").asText())
                    && "jsonBody".equals(page.at("/body/pipeline").asText())
                    && "{execution.payload}".equals(root.at("/flows/business/steps/0/input/object").asText())
                    && !page.at("/replay/allowAutomaticReplay").asBoolean(true)
                    && page.at("/replay/maxAttempts").asInt()==1,op);
            return;
        }
        if (PlatformRead.applies(op) || PlatformRead.authenticated(profile)) {
            require(PlatformRead.valid(op, profile, root), op);
            return;
        }
        if (FeatureRead.enabled(profile)) {
            require(FeatureRead.valid(op, profile, root), op);
            return;
        }
        if (profile.vehicleChallenge()) {
            require(VehicleChallenge.valid(op,root),op);
            return;
        }
        if (op.parkingService() != null || ParkingRequest.enabled(profile)) {
            require(ParkingRequest.enabled(profile) && ParkingRequest.valid(op,root),op);
            return;
        }
        if (profile.session() != null) {
            if (profile.session().directoryGrant())
                require(DirectoryGrant.ROUTES.containsKey(op.path()) && op.inputProjection() != null,op);
            if ("X-Agits-Session".equals(profile.session().tokenHeader())) require(AgitsGrant.valid(op,root),op);
            else if (PositionForm.enabled(profile)) require(PositionForm.valid(op,root),op);
            else if (OmofRead.enabled(profile)) require(OmofRead.valid(op,root),op);
            else if (IvspEvents.enabled(profile)) require(IvspEvents.valid(op,root),op);
            else if (profile.session().videoGrant()) require(VideoAccount.valid(op,root),op);
            else if (profile.session().privilegeGrant()) require(PrivilegeVehicle.valid(op,root),op);
            else if (profile.session().fleetGrant()) require(FleetRead.valid(op,root),op);
            else verifySession(op, profile.session(), root);
            return;
        }
        boolean signed = profile.signature() != null;
        var steps = root.at("/flows/business/steps");
        require(steps.isArray() && !steps.isEmpty() && root.path("requests").size() == 1, op);
        var step = steps.get(steps.size() - 1);
        var request = root.path("requests").path(step.path("request").asText());
        boolean fields = FieldMapping.applies(op);
        if (signed && profile.signature().metroHeaders()) {
            require(MetroRequest.valid(op,profile.signature(),root,request),op);
            return;
        }
        if (op.subscriptionWrite() != null)
            require(signed && op.subscriptionWrite().valid(op,root,request), op);
        if (op.jsonWrite() != null)
            require(op.jsonWrite().valid(op,request) && steps.size() == 1 && profile.credentials().isEmpty(),op);
        boolean bodyRequest = op.parameters().stream().anyMatch(p -> p.source().outboundBody());
        boolean postQuery = op.parameters().stream().anyMatch(p -> p.source() == Source.POST_QUERY);
        String verb = postQuery || bodyRequest || op.overview() != null && op.overview().post() ? "POST" : op.method();
        if (fields && op.parameters().getFirst().source() == Source.FIELD_QUERY) verb = "GET";
        if (op.mapRead() != null) {
            require(op.mapRead().valid(op, profile, request, steps), op);
            verb = "GET";
        }
        require((profile.signedQuery() != null && !bodyRequest ? "GET" : verb).equals(request.path("method").asText())
                && (signed ? request.path("url").asText().equals("{execution.baseUrl}{global.uriPath}")
                           : request.path("url").asText().startsWith("{execution.baseUrl}/"))
                && request.at("/headers/X-Internal-Call").asText().equals("{execution.callId}")
                && request.at("/replay/allowAutomaticReplay").isBoolean()
                && !request.at("/replay/allowAutomaticReplay").asBoolean()
                && request.at("/replay/maxAttempts").asInt() == 1, op);

        if (postQuery) {
            require("GET".equals(op.method()) && !signed && profile.signedQuery() == null
                    && profile.credentials().isEmpty() && steps.size() == 1 && !step.has("input")
                    && "identity".equals(step.path("pipeline").asText())
                    && request.path("headers").size() == 2
                    && "application/json".equals(request.at("/headers/Content-Type").asText())
                    && request.path("url").asText().matches("\\{execution\\.baseUrl}/[a-zA-Z0-9_/-]+")
                    && request.path("query").size() == op.parameters().size()
                    && "wireBody".equals(request.at("/body/pipeline").asText())
                    && "GLOBAL".equals(root.at("/variables/nullBody/scope").asText())
                    && "string".equals(root.at("/variables/nullBody/type").asText())
                    && "null".equals(root.at("/variables/nullBody/value").textValue()), op);
            var nodes = root.at("/pipelines/wireBody/nodes");
            require(nodes.size() == 1 && "canonicalizer.concat".equals(nodes.at("/0/type").asText())
                    && nodes.at("/0/config/parts").size() == 1
                    && "global.nullBody".equals(nodes.at("/0/config/parts/0/var").asText()), op);
            for (var p : op.parameters()) {
                var binding = request.path("query").path(p.variable());
                var variable = root.path("variables").path(p.variable());
                require(p.source() == Source.POST_QUERY && "string".equals(variable.path("type").asText())
                        && "EXECUTION".equals(variable.path("scope").asText())
                        && ("{execution." + p.variable() + "}").equals(binding.path("template").asText())
                        && binding.path("includeEmpty").asBoolean(), op);
            }
            return;
        }
        if (fields) {
            require("POST".equals(op.method()) && !signed && profile.credentials().isEmpty()
                    && steps.size() == 1 && FieldMapping.valid(op.parameters().getFirst(),request,root),op);
            return;
        }
        if (op.overview() != null) {
            require(op.method().equals("GET") && profile.credentials().isEmpty() && !signed
                    && request.path("headers").size() == 2
                    && "application/json".equals(request.at("/headers/Content-Type").asText())
                    && op.projection() != null, op);
            if (op.overview().post()) {
                require(!request.has("query") && "{execution.payload}".equals(step.at("/input/object").asText())
                        && "codec.json".equals(root.at("/pipelines/jsonBody/nodes/0/type").asText())
                        && "jsonBody".equals(request.at("/body/pipeline").asText()), op);
            } else {
                require(!request.has("body") && request.path("query").size() == op.parameters().size(), op);
                for (var param : op.parameters())
                    require(("{execution." + param.variable() + "}").equals(request.path("query").path(param.variable()).asText()), op);
            }
            return;
        }
        if (profile.signedQuery() != null) {
            var names = profile.signedQuery();
            var query = request.path("query");
            require(op.method().equals("POST") && steps.size() == 2
                    && query.size() == (bodyRequest ? 3 : op.parameters().size() + 3)
                    && ("{execution." + names.timestamp() + "}").equals(query.path(names.timestamp()).path("template").asText())
                    && ("{execution." + names.digest() + "}").equals(query.path(names.digest()).path("template").asText())
                    && "execution.accessKey".equals(query.path(names.key()).path("secretVar").asText())
                    && "QUERY".equals(query.path(names.key()).path("sink").asText())
                    && "accessKey.value".equals(steps.at("/0/assign/execution.accessKey/credential").asText()), op);
            boolean bodyAlias = profile.credentials().containsKey("bodyKey");
            require(!bodyAlias || bodyRequest, op);
            if (bodyRequest) {
                require(op.parameters().size() == 1 && op.parameters().getFirst().source() == Source.BODY
                        && op.parameters().getFirst().variable().equals("payload") && op.inputProjection() != null
                        && request.path("headers").size() == 2
                        && "application/json".equals(request.at("/headers/Content-Type").asText())
                        && "jsonBody".equals(request.at("/body/pipeline").asText())
                        && "jsonBody".equals(step.path("pipeline").asText())
                        && (bodyAlias ? protectedBody(op, root, step)
                            : "{execution.payload}".equals(step.at("/input/object").asText())
                            && "codec.json".equals(root.at("/pipelines/jsonBody/nodes/0/type").asText()))
                        && root.at("/pipelines/jsonBody/nodes").size() == 1
                        && !op.inputProjection().has(names.key()) && !op.inputProjection().has(names.timestamp())
                        && !op.inputProjection().has(names.digest())
                        && names.aliases().stream().noneMatch(op.inputProjection()::has), op);
                return;
            }
            require(!request.has("body") && request.path("headers").size() == 1, op);
            for (var p : op.parameters()) {
                var binding = query.path(p.variable());
                if (p.source() == Source.SERVER_KEY) {
                    require(names.aliases().contains(p.variable()) && binding.equals(query.path(names.key())), op);
                } else {
                    require(!names.aliases().contains(p.variable()) && p.source().jsonScalar()
                            && (p.source() == Source.JSON_POSITIVE_LONG ? p.name().matches("/[A-Za-z][A-Za-z0-9_]*")
                                : p.name().equals("/" + p.variable()) || p.name().equals("/data/" + p.variable())
                                || p.name().equals("/data/" + p.label()) && p.label() != null
                                    && p.label().matches("[A-Za-z][A-Za-z0-9]*"))
                            && (p.source() != Source.JSON_POSITIVE_LONG || p.query() != null
                                && Long.parseLong(p.query().defaultValue()) > 0)
                            && ("{execution." + p.variable() + "}").equals(binding.path("template").asText())
                            && binding.path("includeEmpty").asBoolean(), op);
                }
            }
            return;
        }
        if (signed && profile.signature().canonicalGet()) {
            var signature = profile.signature();
            var headers = request.path("headers");
            require(op.method().equals("GET") && !request.has("body") && !root.has("authentication")
                    && headers.size() == signature.bindings().size() + 1
                    && request.path("query").size() == op.parameters().size()
                    && root.at("/variables/uriPath/value").asText().equals(TrafficIndex.protocolPath(op))
                    && "FAIL".equals(root.at("/policy/onUnknownOutcome").asText()), op);
            signature.bindings().forEach((name, value) -> require(value.equals(headers.path(name).asText()), op));
            signature.checks().forEach((pointer, value) -> require(value.equals(root.at(pointer).asText()), op));
            for (var p : op.parameters()) {
                require(p.source() == Source.QUERY && p.variable().matches("[A-Za-z0-9_]+")
                        && !Set.of("canonicalQuery","timestamp","snowflake").contains(p.variable())
                        && ("{execution." + p.variable() + "}").equals(request.path("query").path(p.variable()).path("template").asText())
                        && request.path("query").path(p.variable()).path("includeEmpty").asBoolean() == !(p.query() != null && p.query().optional() && p.query().defaultValue() == null), op);
            }
            return;
        }
        if (signed) {
            verifySigned(op, profile.signature(), root, request);
            return;
        }
        if (op.dataset() != null) {
            require(op.parameters().size() == 1 && op.parameters().get(0).name().isEmpty()
                    && op.parameters().get(0).variable().equals("payload") && steps.size() == 3
                    && "{execution.baseUrl}/dcp/api/v1/getData".equals(request.path("url").asText())
                    && request.path("query").size() == 2
                    && "execution.appId".equals(request.at("/query/app_id/secretVar").asText())
                    && "execution.apiKey".equals(request.at("/query/api_key/secretVar").asText())
                    && "appId.value".equals(steps.at("/0/assign/execution.appId/credential").asText())
                    && "apiKey.value".equals(steps.at("/1/assign/execution.apiKey/credential").asText()), op);
        }
        var referenced = new HashSet<String>();
        request.path("headers").fieldNames().forEachRemaining(name ->
                require(name.equals("X-Internal-Call") || profile.headers().contains(name), op));
        var matcher = VARIABLE.matcher(request.toString() + step.path("input"));
        while (matcher.find()) referenced.add(matcher.group(1));
        var declared = new HashSet<>(Set.of("baseUrl","callId"));
        int bodies = 0;
        for (var param : op.parameters()) {
            declared.add(param.variable());
            boolean body = param.source().outboundBody();
            var variable = root.path("variables").path(param.variable());
            require((body ? "object" : "string").equals(variable.path("type").asText())
                    && "EXECUTION".equals(variable.path("scope").asText()), op);
            String ref = "{execution." + param.variable() + "}";
            if (body) {
                bodies++;
                if (param.source() == Source.BODY) com.fasterxml.jackson.core.JsonPointer.compile(param.name());
                String pipeline = request.at("/body/pipeline").asText();
                var nodes = root.path("pipelines").path(pipeline).path("nodes");
                require("application/json".equals(request.at("/headers/Content-Type").asText())
                        && ref.equals(step.at("/input/object").asText()) && nodes.size() == 1
                        && "codec.json".equals(nodes.at("/0/type").asText())
                        && pipeline.equals(step.path("pipeline").asText()), op);
            }
            if (param.source() == Source.HEADER) {
                require(request.path("headers").toString().contains(ref)
                        && !request.path("url").asText().contains(ref)
                        && !request.path("query").toString().contains(ref), op);
            }
        }
        require(declared.equals(referenced) && bodies == ("POST".equals(verb) ? 1 : 0), op);
    }

    private static boolean protectedBody(Operation op, JsonNode root, JsonNode step) {
        var node = root.at("/pipelines/jsonBody/nodes/0");
        var parts = node.at("/config/parts");
        return !op.inputProjection().has("userKey") && !step.has("input") && !step.has("output")
                && "string".equals(root.at("/variables/payload/type").asText())
                && "canonicalizer.concat".equals(node.path("type").asText())
                && node.at("/config/separator").asText().isEmpty()
                && parts.size() == 3 && parts.get(0).size() == 1 && parts.get(1).size() == 2 && parts.get(2).size() == 1
                && "{\"userKey\":".equals(parts.at("/0/value").asText())
                && "bodyKey".equals(parts.at("/1/secretRef").asText()) && "BODY".equals(parts.at("/1/sink").asText())
                && "execution.payload".equals(parts.at("/2/var").asText());
    }

    private static void verifySession(Operation op, AuthProfile.Session session, JsonNode root) {
        var auth = root.at("/flows/authentication/steps");
        var business = root.at("/flows/business/steps");
        var login = root.path("requests").path(auth.at("/0/request").asText());
        var query = root.path("requests").path(business.at("/0/request").asText());
        var extraction = auth.at("/1/extract");
        var token = query.path("headers").path(session.tokenHeader());
        var transitions = business.at("/0/transitions");
        require("POST".equals(op.method()) && op.parameters().size() == 1
                && (op.parameters().getFirst().source() == Source.BODY
                    || ("identitysearch.search".equals(op.id()) && op.parameters().getFirst().source()==Source.POST_QUERY))
                && auth.size() == 2 && business.size() == 1 && root.path("requests").size() == 2
                && root.at("/session/loginBeforeBusiness").asBoolean()
                && root.at("/session/ttlSecondsPath").asText().startsWith("$.")
                && "{execution.baseUrl}{execution.loginPath}".equals(login.path("url").asText())
                && "{execution.baseUrl}{execution.businessPath}".equals(query.path("url").asText())
                && "{execution.loginBody}".equals(auth.at("/0/input/object").asText())
                && ("{execution." + op.parameters().getFirst().variable() + "}").equals(business.at("/0/input/object").asText())
                && extraction.at("/from/jsonpath").asText().startsWith("$.")
                && "secret".equals(extraction.at("/from/as").asText())
                && "Authorization".equals(token.path("sink").asText())
                && extraction.path("to").asText().startsWith("session.")
                && extraction.path("to").asText().equals(token.path("secretVar").asText())
                && login.at("/replay/maxAttempts").asInt() == 1
                && !login.at("/replay/allowAutomaticReplay").asBoolean(true)
                && query.at("/replay/maxAttempts").asInt() == 2
                && "SAFE".equals(query.at("/replay/replayability").asText())
                && transitions.size() == 2
                && Set.of(401,403).contains(transitions.at("/0/when/status").asInt())
                && "AUTHENTICATE".equals(transitions.at("/0/action").asText())
                && "REPLAY_REQUEST".equals(transitions.at("/0/then").asText())
                && "SUCCESS".equals(transitions.at("/1/action").asText())
                && session.cookies() == root.at("/session/cookies").asBoolean()
                && session.cookies() == "acceptSetCookie".equals(login.path("cookies").asText())
                && session.cookies() == "fromStore".equals(query.path("cookies").asText()), op);
        for (var request : root.path("requests")) {
            require("POST".equals(request.path("method").asText()) && !request.has("query")
                    && "{execution.callId}".equals(request.at("/headers/X-Internal-Call").asText())
                    && "application/json".equals(request.at("/headers/Content-Type").asText())
                    && request.path("headers").size() == (request == login ? 2 : 3), op);
        }
    }

    private static void verifySigned(Operation op, AuthProfile.Signature signature, JsonNode root, JsonNode request) {
        var headers = request.path("headers");
        require(headers.size() == signature.bindings().size() + 1 && "POST".equals(op.method())
                && !request.has("query") && op.parameters().size() == 1
                && Set.of(Source.BODY, Source.EMPTY_BODY).contains(op.parameters().getFirst().source())
                && "FAIL".equals(root.at("/policy/onUnknownOutcome").asText()), op);
        signature.bindings().forEach((name, value) -> require(value.equals(headers.path(name).asText()), op));
        signature.checks().forEach((pointer, value) -> require(value.equals(root.at(pointer).asText()), op));
        String variable = op.parameters().getFirst().variable();
        var declaration = root.path("variables").path(variable);
        var parts = root.path("pipelines").path(request.at("/body/pipeline").asText()).at("/nodes/0/config/parts");
        require("string".equals(declaration.path("type").asText())
                && "EXECUTION".equals(declaration.path("scope").asText())
                && parts.size() == 1 && ("execution." + variable).equals(parts.at("/0/var").asText()), op);
    }

    private static void require(boolean condition, Operation op) {
        if (!condition) throw new IllegalArgumentException("Inconsistent HTTP protocol for " + op.id());
    }
}
