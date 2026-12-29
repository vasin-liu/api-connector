package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.function.*;

import java.io.IOException;
import java.net.URI;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeoutException;

import static java.nio.charset.StandardCharsets.UTF_8;

@Component
final class OperationRegistry implements AutoCloseable {
    record Instance(String prefix, AuthProfile profile) {}
    enum Source {
        QUERY, POST_QUERY, HEADER, PATH, FORM, FIELD_QUERY, BODY, EMPTY_BODY, PARAM_BODY, PATH_BODY, GEO_BODY, JSON_STRING, JSON_INTEGER, JSON_BOOLEAN, JSON_POSITIVE_LONG, JSON_STRING_LIST, SERVER_KEY;

        boolean outboundBody() {
            return this == BODY || this == EMPTY_BODY || this == PARAM_BODY || this == PATH_BODY || this == GEO_BODY;
        }

        boolean jsonScalar() {
            return this == JSON_STRING_LIST || this == JSON_POSITIVE_LONG || this == JSON_STRING || this == JSON_INTEGER || this == JSON_BOOLEAN;
        }
    }
    record QueryOptions(boolean optional, boolean integer, String defaultValue) {}
    record Parameter(String name, String variable, String label, Source source, List<String> fields, List<String> required, Map<String,String> rename, QueryOptions query, List<String> integerFields, List<String> dateFields) {
        Parameter {
            if (source == null) source = Source.QUERY;
        }
        Parameter(String name, String variable, String label) {
            this(name, variable, label, Source.QUERY, null, null, null, null, null, null);
        }
    }
    record FixedMessages(String success, String failure, String failureCode) {}
    record Response(String status, List<JsonNode> success, String message, String data, String fallback,
                    Map<String,String> enrich, String defaultMessage, FixedMessages fixed,
                    Map<String,String> aliases, boolean omitNulls, String alternateMessage, boolean discardErrorData, String successMessage, String pageSizeVariable, Map<String,String> rowAliases, String errorCode, Integer aggregateSize) {}
    record Operation(String path, String instance, String id, String protocol,
                     List<Parameter> parameters, JsonNode projection, String method, Response response, DatasetPage dataset, CrossingOverview overview, boolean congestionMetrics,
                     JsonNode inputProjection, boolean preserveCode, boolean generateSequence, String resourcePath, DeviceReadMapping deviceRead, String parkingService, EventRequest event, MapReadMode mapRead, SubscriptionWrite subscriptionWrite, JsonWrite jsonWrite) {
        Operation {
            if (inputProjection != null && inputProjection.isNull()) inputProjection = null;
        }

        Operation(String path, String instance, String id, String protocol,
                  List<Parameter> parameters, JsonNode projection, String method, Response response) {
            this(path, instance, id, protocol, parameters, projection, method, response, null, null, false, null, false, false, null, null, null, null, null, null, null);
        }
    }
    record Catalog(Map<String, Instance> instances, List<Operation> operations) {
        void validate() {
            var paths = new HashSet<String>();
            var ids = new HashSet<String>();
            for (var op : operations) {
                if (!instances.containsKey(op.instance) || !Set.of("GET","POST").contains(op.method)
                        || !paths.add(op.method + op.path.replaceAll("\\{[^}]+}", "{}"))
                        || !op.path.matches("(/([a-zA-Z0-9_-]+|\\{\\w+}))+") || !ids.add(op.instance + ":" + op.id)) {
                    throw new IllegalArgumentException("Invalid operation " + op.id);
                }
                var variables = new HashSet<>(Set.of("baseUrl", "callId", "accessKey"));
                var profile = instances.get(op.instance).profile();
                variables.addAll(profile.credentials().keySet());
                if ((profile.session() != null && profile.session().resourceGrant()) != (op.resourcePath != null))
                    throw new IllegalArgumentException("Resource profile mismatch");
                if ("IDENTITY_SEARCH".equals(op.instance) != IdentitySearch.PATH.equals(op.resourcePath))
                    throw new IllegalArgumentException("Invalid identity resource");
                if (op.resourcePath != null && (!op.resourcePath.matches("/api/res/R-[0-9_-]+|/search/CkSearchService/batchGPS|/search/viia/web/identity/faceSearch")
                        || (op.inputProjection == null && !"identitysearch.search".equals(op.id)) || !op.method.equals("POST")))
                    throw new IllegalArgumentException("Invalid resource declaration");
                var signed = profile.signedQuery();
                if (signed != null) variables.addAll(Set.of(signed.timestamp(), signed.digest(), signed.key()));
                if (profile.session() != null) variables.addAll(Set.of("loginBody","loginPath","businessPath"));
                var names = new HashSet<String>();
                for (var param : op.parameters) {
                    if ((param.source == Source.SERVER_KEY && signed == null)
                            || (signed != null && signed.aliases().contains(param.variable) != (param.source == Source.SERVER_KEY))
                            || !variables.add(param.variable) || !names.add(param.source + ":" + param.name)
                            || ((param.source == Source.PATH || param.source == Source.PATH_BODY) && !op.path.contains("{" + param.name + "}"))
                            || (param.source == Source.HEADER && Set.of("authorization","cookie","x-internal-call")
                                    .contains(param.name.toLowerCase(Locale.ROOT)))) {
                        throw new IllegalArgumentException("Invalid parameters for " + op.id);
                    }
                }
                if (op.response.pageSizeVariable != null && op.parameters.stream().noneMatch(p ->
                        p.source == Source.JSON_POSITIVE_LONG && p.variable.equals(op.response.pageSizeVariable)))
                    throw new IllegalArgumentException("Unbound page size");
                validateProjection(op.projection);
                if (op.deviceRead != null && (op.inputProjection == null || profile.signature() == null
                        || !op.deviceRead.valid(op.projection)))
                    throw new IllegalArgumentException("Invalid device mapping");
                if (op.inputProjection != null) {
                    validateProjection(op.inputProjection);
                    if (!op.inputProjection.isObject() || op.parameters.size() != 1
                            || op.parameters.getFirst().source != Source.BODY)
                        throw new IllegalArgumentException("Expected one JSON body");
                }
                if (op.generateSequence && !op.projection.isArray()) throw new IllegalArgumentException("Expected rows");
                if (op.response.success.isEmpty() || op.response.success.stream()
                        .anyMatch(v -> v == null || v.isNull() || !v.isValueNode())) {
                    throw new IllegalArgumentException(op.id);
                }
                if (op.response.enrich != null) {
                    if (!op.projection.isArray()) throw new IllegalArgumentException(op.id);
                    op.response.enrich.forEach((field, pointer) -> {
                        com.fasterxml.jackson.core.JsonPointer.compile(pointer);
                        if (!op.projection.get(0).has(field) || op.parameters.stream().noneMatch(p ->
                                p.source == Source.BODY && pointer.startsWith("/" + p.variable + "/"))) {
                            throw new IllegalArgumentException(op.id);
                        }
                    });
                }
                for (String pointer : List.of(op.response.status, op.response.message, op.response.data)) {
                    com.fasterxml.jackson.core.JsonPointer.compile(pointer);
                }
                if (op.response.errorCode != null) com.fasterxml.jackson.core.JsonPointer.compile(op.response.errorCode);
                if (op.response.aggregateSize != null && (!"GET".equals(op.method) || op.response.aggregateSize <= 0
                        || !op.projection.path("pageContent").isArray()
                        || op.parameters.stream().filter(p -> Set.of("page","page_size").contains(p.variable)
                        && p.query != null && p.query.optional && p.query.integer).count() != 2))
                    throw new IllegalArgumentException(op.id);
                if (op.response.alternateMessage != null) com.fasterxml.jackson.core.JsonPointer.compile(op.response.alternateMessage);
                if (op.response.fallback != null) com.fasterxml.jackson.core.JsonPointer.compile(op.response.fallback);
            }
        }

        private static void validateProjection(JsonNode node) {
            if (node.isTextual() && Set.of("$integer", "$number", "$boolean", "$booleanMap", "$string", "$object").contains(node.textValue())) return;
            if (node.isObject() || node.isArray() && node.size() == 1) {
                node.forEach(Catalog::validateProjection);
            } else if (!(node.isTextual() && node.asText().matches("[a-z][a-z0-9_]*"))
                    && !node.isIntegralNumber() && (!node.isBoolean() || !node.booleanValue())) {
                throw new IllegalArgumentException("Invalid projection");
            }
        }
    }

    private static final class Host {
        final URI origin;
        final OperationExecutor executor;
        final String category;
        final Integer parkingAppId;
        final byte[] authorization;
        final String eventDestination;
        final String embeddingModel;
        final URI documentOrigin;
        final AuthBinding auth;
        final PublicLog logQueue;

        Host(Instance instance, Environment env) {
            this(instance,env,"base");
        }

        Host(Instance instance, Environment env, String baseProperty) {
            String prefix = instance.prefix + ".";
            URI base = URI.create(env.getRequiredProperty(prefix + baseProperty));
            origin = base;
            int timeout = env.getRequiredProperty(prefix + "timeout-ms", Integer.class);
            String token = env.getRequiredProperty(prefix + "token");
            boolean local = "127.0.0.1".equals(base.getHost()) && "http".equals(base.getScheme());
            if ((!local && !"https".equals(base.getScheme())) || base.getHost() == null
                    || base.getUserInfo() != null || !base.getRawPath().isEmpty()
                    || base.getQuery() != null || base.getFragment() != null
                    || timeout < 1 || timeout > 60000 || token.isBlank()) {
                throw new IllegalArgumentException("Invalid configuration for " + instance.prefix);
            }
            parkingAppId = ParkingRequest.enabled(instance.profile)
                    ? env.getRequiredProperty(prefix + "app-id",Integer.class) : null;
            category = env.getProperty(prefix + "cat-id", "");
            documentOrigin = "ocrurl".equals(instance.prefix)
                    ? DocOcr.origin(env.getRequiredProperty(prefix+"file-origin")) : null;
            embeddingModel = env.getProperty(prefix + "model", "TransEmbedding");
            eventDestination = env.getProperty(prefix + "event-dest");
            authorization = ("Bearer " + token).getBytes(UTF_8);
            auth = new AuthBinding(instance.profile(), env, prefix, token);
            executor = new OperationExecutor(base, Duration.ofMillis(timeout), auth);
            logQueue = "publiclog.".equals(prefix) ? new PublicLog(executor) : null;
        }
    }

    private final Map<String, Host> hosts = new HashMap<>();
    private final ObjectMapper json;
    private final Clock clock;
    private final Catalog catalog;
    private final HuaweiSources huaweiSources;

    OperationRegistry(ObjectMapper json, Clock clock, Environment env, Catalog catalog) throws IOException {
        this.json = json;
        this.clock = clock;
        this.catalog = catalog;
        huaweiSources = HuaweiSources.load(env);
        catalog.validate();
        try {
            for (var op : catalog.operations) {
                var instance = catalog.instances.get(op.instance);
                ProtocolCheck.verify(op, instance, json);
                if (!env.getProperty(instance.prefix + ".enabled", Boolean.class, true)) continue;
                if ("HUAWEI_IVS".equals(op.instance)) {
                    for (String code : HuaweiIvs.codes(env)) {
                        String key = "HUAWEI_IVS/"+code;
                        var source = hosts.computeIfAbsent(key,id -> new Host(new Instance("huawei-ivs."+code,instance.profile),env));
                        if ("huaweiivs.usersLogout".equals(op.id)) source.executor.publish("/huaweiivs/login.yaml");
                        source.executor.publish(op.protocol);
                    }
                    continue;
                }
                var host = hosts.computeIfAbsent(op.instance, id -> new Host(catalog.instances.get(id), env));
                if (op.subscriptionWrite == SubscriptionWrite.SUBSCRIBE)
                    SubscriptionWrite.validateDestination(host.eventDestination);
                host.executor.publish(op.protocol);
                if ("TIMETABLE".equals(op.instance) && env.containsProperty("timetable.weekly-base")) {
                    var weekly = new Host(catalog.instances.get(op.instance),env,"weekly-base");
                    hosts.put("TIMETABLE_WEEKLY",weekly);
                    weekly.executor.publish("/timetable/weekly.yaml");
                }
                if ("UTCS_PLAN".equals(op.instance)) host.executor.publish("/utcsplan/stages.yaml");
            }
        } catch (IOException | RuntimeException e) {
            close();
            throw e;
        }
    }

    @Bean
    RouterFunction<ServerResponse> operations() {
        var router = RouterFunctions.route();
        if (huaweiSources != null) router.GET("/huawei/getCode3rdList",huaweiSources::read);
        router.GET("/healthz", request -> result("200", "处理成功", null));
        for (var op : catalog.operations) {
            if ("HUAWEI_IVS".equals(op.instance) && hosts.keySet().stream().anyMatch(k -> k.startsWith("HUAWEI_IVS/"))) {
                org.springframework.web.servlet.function.HandlerFunction<ServerResponse> handler = request -> {
                    var codes = request.servletRequest().getParameterValues("code3rd");
                    Host source = codes==null || codes.length!=1 ? null : hosts.get("HUAWEI_IVS/"+codes[0]);
                    return source==null ? ServerResponse.badRequest().build() : handle(request,op,source);
                };
                if (op.method.equals("POST")) router.POST(op.path,handler);
                else router.GET(op.path,handler);
                continue;
            }
            Host host = hosts.get(op.instance);
            if (host == null) continue;
            if (op.method.equals("POST")) router.POST(op.path, request -> handle(request, op, host));
            else router.GET(op.path, request -> handle(request, op, host));
        }
        return router.build();
    }

    private ServerResponse aggregate(Operation op, Host host, RequestInputs original) {
        var rows = json.createArrayNode();
        var mapping = op.response;
        long deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
        int expected = -1;
        try {
            for (int page = 1; page <= 500; page++) {
                if (System.nanoTime() - deadline >= 0) return ServerResponse.status(504).build();
                var inputs = new RequestInputs(new HashMap<>(original.values()), new HashSet<>(), new HashMap<>());
                inputs.values().put("page", Integer.toString(page));
                inputs.values().put("page_size", mapping.aggregateSize.toString());
                host.auth.bind(inputs, op);
                var body = json.readTree(host.executor.execute(op.id, inputs.values(), inputs.raw(), inputs.objects()));
                if (body == null || !body.at(mapping.status).isBoolean()) break;
                if (!mapping.success.contains(body.at(mapping.status))) {
                    var message = body.at(mapping.message);
                    if (!message.isTextual() || host.auth.echoed(message)) break;
                    return result(errorCode(body, mapping), message.asText(), null);
                }
                var data = body.at(mapping.data);
                var total = data.path("totalCount");
                var content = data.path("pageContent");
                if (!total.isIntegralNumber() || !total.canConvertToInt() || !content.isArray()) break;
                if (page == 1) expected = total.intValue();
                if (expected != total.intValue() || expected > 100000 || content.size() > mapping.aggregateSize
                        || rows.size() + content.size() > expected) break;
                var projected = project(json, content, op.projection.path("pageContent"), mapping.omitNulls);
                if (host.auth.echoed(projected)) break;
                projected.forEach(rows::add);
                if (rows.size() == expected) return result("200",mapping.successMessage,rows);
                if (content.isEmpty()) break;
            }
        } catch (TimeoutException timeout) {
            return ServerResponse.status(504).build();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (IOException | IllegalArgumentException invalid) {
            return ServerResponse.status(502).build();
        }
        return ServerResponse.status(502).build();
    }

    private static String errorCode(JsonNode body, Response mapping) {
        JsonNode code = body.at(mapping.errorCode);
        if (!code.isIntegralNumber() && !(code.isTextual() && code.asText().matches("-?[0-9]+")))
            throw new IllegalArgumentException("Missing upstream error code");
        return code.asText();
    }

    private ServerResponse handle(ServerRequest request, Operation op, Host host) {
        String auth = request.headers().firstHeader("Authorization");
        if (auth == null || !MessageDigest.isEqual(host.authorization, auth.getBytes(UTF_8))) {
            return ServerResponse.status(401).build();
        }
        RequestInputs inputs;
        try {
            inputs = RequestInputs.read(request, op, json);
            if (host.auth.smsCredentials!=null) {
                String mobile = inputs.values().remove("phoneNo");
                String text = inputs.values().remove("content");
                if (mobile==null || mobile.isBlank() || text==null || text.isBlank())
                    throw new IllegalArgumentException();
                inputs.values().put("wire","mobile="+OperationExecutor.encode(mobile)
                        +"&content="+OperationExecutor.encode(text)+"&extno=0");
                inputs.raw().add("wire");
            }
            if (host.auth.passwordPath!=null) PublicPassword.bind(json,inputs,host.auth.passwordPath);
            if ("TCPL_ALIVE".equals(op.instance)) {
                String ticket = inputs.objects().remove("payload").path("token").asText("");
                if (!ticket.matches("[!-~]+")) throw new IllegalArgumentException();
                inputs.values().put("userToken",ticket);
            }
            if (host.auth.publicSso && inputs.values().get("userToken").isBlank()) throw new IllegalArgumentException();
            if (host.auth.yhb!=null) host.auth.yhb.bind(inputs,clock);
            if ("NET_VIDEO".equals(op.instance)) {
                for (var field : op.parameters) {
                    String value = inputs.values().get(field.variable);
                    if (value==null || value.isBlank() || value.equals(".") || value.equals("..")
                            || value.contains("/") || value.contains("\\") || value.contains("%")
                            || value.chars().anyMatch(Character::isISOControl)) return ServerResponse.badRequest().build();
                }
            }
            if ("UCC_READS".equals(op.instance)) UccReads.bind(op,inputs);
            if ("FUSION_PAGE".equals(op.instance)) {
                for (var key : List.of("id","createTime","modifyTime"))
                    inputs.values().computeIfPresent(key,(k,v) -> v.isEmpty() ? "" : Long.toString(Long.parseLong(v)));
                for (var field : op.parameters) inputs.values().putIfAbsent(field.variable,"");
            }
            if ("HUADU".equals(op.instance)) {
                if (!(inputs.objects().get("payload").path("data") instanceof com.fasterxml.jackson.databind.node.ObjectNode page))
                    return ServerResponse.badRequest().build();
                if (page.path("current").asLong()<=0) page.put("current",1);
                if (page.path("size").asLong()<=0) page.put("size",10);
            }
            if (host.auth.gateway != null) host.auth.gateway.bind(inputs,request);
            if (op.id.startsWith("dococr.")) DocOcr.bind(json,inputs,host.documentOrigin);
            if ("VIEW_READS".equals(op.instance)) ViewReads.bind(op,inputs);
            if ("UTCS_PHASE".equals(op.instance)) UtcsPhase.bind(json,inputs);
            if ("UTCS_PLAN".equals(op.instance) || "UTCS_SITE".equals(op.instance) && op.path.startsWith("/schedulePlan/")) {
                String site = null;
                var payload = inputs.objects().get("payload");
                if (payload != null) {
                    if (!"xinKong".equals(payload.path("code3rd").asText())) return ServerResponse.badRequest().build();
                    site = payload.path("crossId").asText("");
                }
                if ("utcssite.pageBasSiteinfo".equals(op.id)) {
                    if (payload == null || !payload.path("currentPage").canConvertToInt()
                            || !payload.path("pageSize").canConvertToInt()) return ServerResponse.badRequest().build();
                    ((com.fasterxml.jackson.databind.node.ObjectNode)payload).remove("code3rd");
                } else {
                    if (site == null || site.isBlank()) return ServerResponse.badRequest().build();
                    inputs.objects().put("payload",json.createObjectNode().put("siteCode",site));
                }
            }
            if ("EMBEDDING".equals(op.instance)) {
                var text = inputs.objects().getOrDefault("payload",json.nullNode()).path("data");
                if (!text.isTextual() || text.asText().isBlank() || host.embeddingModel.isBlank())
                    return ServerResponse.badRequest().build();
                inputs.objects().put("payload",json.createObjectNode()
                        .put("input",text.textValue()).put("model",host.embeddingModel));
            }
            if (FeatureRead.enabled(host.auth.profile)) FeatureRead.bind(host.origin, inputs);
            if ("CHANGCHUN".equals(op.instance)) {
                var ids = inputs.objects().get("payload").path("crossIds").asText("");
                inputs.objects().put("payload",json.createObjectNode().put("crossIds",ids));
                inputs.values().put("traceDate",Long.toString(clock.millis()));
                inputs.values().put("traceId",java.util.UUID.randomUUID().toString().replace("-",""));
            }
            if ("JINGYI".equals(op.instance)) UnitRead.bind(op,inputs,request);
            if (FlowAlgorithm.applies(op)) FlowAlgorithm.bind(op,inputs,json);
            if ("QYH_UAV".equals(op.instance)) DevicePage.bind(inputs,json);
            if (PlatformRead.applies(op)) PlatformRead.bind(op, inputs, json);
            if (op.subscriptionWrite != null)
                op.subscriptionWrite.validate(inputs.objects().get("bodyJson"), host.eventDestination);
            if (op.deviceRead != null && !op.deviceRead.accepts(inputs.objects().get(op.parameters.getFirst().variable)))
                return result("400","未知设备类型",null);
            if (host.auth.metro != null) host.auth.metro.bind(inputs,clock);
            if (host.auth.profile.vehicleChallenge()) {
                VehicleChallenge.prepare(op,inputs);
                VehicleChallenge.page(op,inputs,request);
            }
            if ("HIKIMAGE".equals(op.instance)) {
                var input = inputs.objects().get("bodyJson");
                if (input.path("picUri").asText("").isBlank() || input.path("aswSyscode").asText("").isBlank())
                    throw new IllegalArgumentException();
            }
            if (op.jsonWrite != null) op.jsonWrite.prepare(inputs);
            if (host.auth.profile.session() != null && host.auth.profile.session().fleetGrant())
                FleetRead.prepare(inputs,op.path(),clock);
            if (host.auth.profile.session() != null && host.auth.profile.session().privilegeGrant())
                PrivilegeVehicle.validate(op.path(),inputs.objects().get("payload"));
            if (host.auth.profile.session() != null && host.auth.profile.session().videoGrant() && !IvspEvents.enabled(host.auth.profile))
                VideoAccount.prepare(op,inputs);
            if (op.event != null) op.event.prepare(inputs,json);
            if (op.parkingService != null)
                ParkingRequest.bind(inputs,op.parkingService,host.parkingAppId,json);
            if (FieldMapping.applies(op)) FieldMapping.bind(inputs,op.parameters.getFirst(),host.category);
            if (op.parameters.stream().anyMatch(p -> p.source == Source.GEO_BODY && !inputs.objects().containsKey(p.variable)))
                return result("200","处理成功",null);
            if (TrafficIndex.applies(op)) {
                try {
                    return result("200","处理成功",TrafficIndex.fetch(json,op,inputs,host.auth,host.executor));
                } catch (TimeoutException timeout) {
                    return ServerResponse.status(504).build();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return ServerResponse.status(503).build();
                } catch (IOException | IllegalArgumentException failure) {
                    return ServerResponse.status(502).build();
                }
            }
            if (op.response != null && op.response.aggregateSize != null
                    && !inputs.values().containsKey("page") && !inputs.values().containsKey("page_size"))
                return aggregate(op, host, inputs);
            host.auth.bind(inputs, op);
        } catch (IOException | IllegalArgumentException invalid) {
            return ServerResponse.badRequest().build();
        }
        for (var param : op.parameters) {
            if (!param.source.jsonScalar() && param.query == null && "".equals(inputs.values().get(param.variable))) {
                return result("400", "请求失败:" + param.label + "不能为空", null);
            }
        }
        try {
            if ("TCPL_ALIVE".equals(op.instance)) {
                host.executor.executeBytes(op.id,inputs.values(),inputs.raw(),inputs.objects());
                return result("200","处理成功",json.getNodeFactory().booleanNode(true));
            }
            if (host.auth.stream!=null) {
                var payload = PciStream.prepare(inputs.objects().get("payload"));
                return host.executor.stream(op.id,payload);
            }
            if (host.logQueue!=null) {
                try {
                    boolean accepted = host.logQueue.submit(json,inputs.objects().get("payload"));
                    return result("200","处理成功",json.getNodeFactory().booleanNode(accepted));
                } catch (java.util.concurrent.RejectedExecutionException full) {
                    return ServerResponse.status(503).build();
                }
            }
            if (host.auth.ivs!=null) {
                var data = host.auth.ivs.run(json,op,inputs,host.executor);
                String code = data.path("resultCode").asText();
                boolean logout = op.id.equals("huaweiivs.usersLogout");
                if (!code.equals("0")) return result(logout ? "400" : "500",code,null);
                return result("200",logout ? code : "处理成功",logout ? data.get("data") : data);
            }
            if (host.auth.identitySearch!=null) {
                var answer = host.auth.identitySearch.run(json,op,inputs,host.executor,host.auth);
                if ("identitysearch.search".equals(op.id)) return result("200","处理成功",answer);
                return ServerResponse.ok().body(answer);
            }
            if (host.auth.gateway != null) {
                String wire = host.executor.execute(op.id,inputs.values(),inputs.raw(),inputs.objects());
                if ("GZGW_LOGIN".equals(op.instance)) {
                    var reply = json.readTree(wire);
                    if (reply == null || !reply.path("success").isBoolean()) return ServerResponse.status(502).build();
                    if (!reply.path("success").booleanValue()) return result("500","停车场登录失败",null);
                    var token = reply.at("/result/accessToken");
                    if (!token.isTextual() || token.asText().isBlank() || reply.at("/result/expireInSeconds").asLong()<=0
                            || host.auth.echoed(token)) return ServerResponse.status(502).build();
                    return result("200","处理成功",json.getNodeFactory().booleanNode(true));
                }
                var rows = GzGateway.forecast(json,wire,request,clock,op.projection.get(0));
                if (host.auth.echoed(rows)) return ServerResponse.status(502).build();
                return result("200","处理成功",rows);
            }
            if ("TIMETABLE".equals(op.instance)) {
                var input = inputs.objects().get("payload");
                String source = input.path("code3rd").asText("");
                String cross = input.path("crossId").asText("");
                boolean weekly = source.equals("yunChuang");
                if (cross.isBlank() || !weekly && !source.equals("xinKong")) return ServerResponse.badRequest().build();
                var origin = weekly ? hosts.get("TIMETABLE_WEEKLY") : host;
                if (origin==null) return ServerResponse.status(503).build();
                var payload = json.createObjectNode().put(weekly ? "crossId" : "siteCode",cross);
                if (!weekly) {
                    payload.put("timeInterval","00:00~23:59");
                    if (input.hasNonNull("dayTime")) payload.set("dayTime",input.get("dayTime"));
                }
                var reply = json.readTree(origin.executor.execute(weekly ? "timetable.weekly" : op.id,
                        Map.of(),Set.of(),Map.of("payload",payload)));
                var rows = weekly ? Timetable.weekly(json,cross,reply) : Timetable.daily(json,cross,reply);
                return result("200","处理成功",project(json,rows,op.projection,true));
            }
            if ("/resourcePlatform/downloadResTableData".equals(op.path))
                return PlatformDownload.response(host.executor.executeResponse(op.id,inputs.values(),inputs.raw(),inputs.objects()));
            if ("HIKIMAGE".equals(op.instance) || "PMSIMAGE".equals(op.instance)) {
                var bytes = host.executor.executeBytes(op.id,inputs.values(),inputs.raw(),inputs.objects());
                return ImageRead.response(bytes,"HIKIMAGE".equals(op.instance));
            }
            JsonNode upstream = json.readTree(host.executor.execute(op.id, inputs.values(), inputs.raw(), inputs.objects(),
                    op.mapRead != null && op.mapRead.compressed()));
            if (host.auth.gzPark != null) {
                if (upstream == null || host.auth.echoed(upstream)) return ServerResponse.status(502).build();
                var status = upstream.at(op.response.status);
                if (!op.response.success.contains(status)) {
                    if (!status.isValueNode() || status.isNull()) return ServerResponse.status(502).build();
                    return result("500","停车场数据查询失败",null);
                }
                var rows = upstream.at(op.response.data);
                if (!rows.isArray()) return ServerResponse.status(502).build();
                return result("200","处理成功",project(json,rows,op.projection,true));
            }
            if ("CETC".equals(op.instance)) {
                if (upstream==null || !upstream.path("code").isIntegralNumber() || !upstream.path("msg").isTextual()
                        || host.auth.echoed(upstream)) return ServerResponse.status(502).build();
                return result(upstream.path("code").asLong()==200 ? "200" : "400",upstream.path("msg").asText(),null);
            }
            if (host.auth.smsCredentials!=null) {
                var status = upstream==null ? null : upstream.path("status");
                if (status==null || !(status.isTextual() || status.isIntegralNumber()) || status.asText().isBlank())
                    return ServerResponse.status(502).build();
                return result("200","处理成功",json.getNodeFactory().booleanNode("0".equals(status.asText())));
            }
            if (host.auth.passwordPath!=null)
                return result("200","处理成功",PublicPassword.response(json,upstream));
            if ("IDPS_USER".equals(op.instance)) {
                PublicSso.checkIdentity(upstream,inputs.values().get("userToken"));
                if (!upstream.path("success").isBoolean() || host.auth.echoed(upstream)) throw new IOException();
                boolean success = upstream.path("success").booleanValue();
                if (success && !upstream.path("obj").isObject()) throw new IOException();
                return result(success ? "200" : "400",upstream.path("msg").asText(success ? "处理成功" : "请求失败"),
                        success ? upstream.get("obj") : null);
            }
            if (host.auth.publicSso)
                return result("200","处理成功",PublicSso.response(json,upstream,inputs.values().get("userToken"),
                        op.path.endsWith("/validateSsoToken")));
            if (host.auth.yhb!=null) {
                if (upstream==null || !upstream.path("code").isIntegralNumber() || host.auth.echoed(upstream)
                        || upstream.toString().contains(inputs.values().get("userToken")))
                    return ServerResponse.status(502).build();
                if (upstream.path("code").asInt()!=200)
                    return result(upstream.path("code").asText(),"禹好办用户查询失败",null);
                var data = upstream.path("data");
                if (data.path("code").isNumber() && (data.has("msg") || data.has("message"))) {
                    if (data.path("code").asInt()!=200) return ServerResponse.status(502).build();
                    data = data.path("data");
                }
                var user = project(json,data,op.projection,true);
                if (user.isEmpty()) return ServerResponse.status(502).build();
                return result("200","处理成功",user);
            }
            if ("NET_VIDEO".equals(op.instance)) {
                if (upstream==null || !op.response.success.contains(upstream.path("OpCode")))
                    return ServerResponse.status(502).build();
                var address = upstream.at("/Data/StreamUrl");
                if (!address.isTextual()) return ServerResponse.status(502).build();
                URI stream = URI.create(address.asText());
                if (stream.getHost()==null || stream.getUserInfo()!=null || !stream.isAbsolute())
                    return ServerResponse.status(502).build();
                return result("200","处理成功",json.createObjectNode().put("streamUrl",address.asText()));
            }
            if ("UCC_READS".equals(op.instance)) {
                if (upstream==null || !upstream.path("status").isTextual()) return ServerResponse.status(502).build();
                if (!"0000".equals(upstream.path("status").asText())) return result("500","统一认证服务请求失败",null);
                if ("GET".equals(op.method)) return result("200","处理成功",json.getNodeFactory().booleanNode(true));
                return result("200","处理成功",UccReads.page(json,op,upstream.path("result")));
            }
            if (op.jsonWrite == JsonWrite.DIKE) {
                var status = upstream == null ? json.nullNode() : upstream.at(op.response.status);
                if (op.response.success.contains(status)) return result("200","处理成功",null);
                if ("400".equals(status.asText())) return result("400","违法上报失败",null);
                return ServerResponse.status(502).build();
            }
            if (op.jsonWrite == JsonWrite.SHARE) {
                var status = upstream == null ? json.nullNode() : upstream.at(op.response.status);
                if (!status.isIntegralNumber() && (!status.isTextual() || status.asText().isBlank()))
                    return ServerResponse.status(502).build();
                return result("200","处理成功",json.getNodeFactory().booleanNode("200".equals(status.asText())));
            }
            if (op.id.startsWith("dococr.")) {
                if (upstream == null || !upstream.isObject()) return ServerResponse.status(502).build();
                var text = upstream.at(op.response.data);
                if (text.isMissingNode() || text.isNull()) return result("400","",null);
                if (!text.isTextual()) return ServerResponse.status(502).build();
                return result("200","",text);
            }
            if ("UTCS_PLAN".equals(op.instance)) {
                var plans = UtcsPlan.plans(json,upstream);
                var stages = json.readTree(host.executor.execute("utcsplan.stages",Map.of(),Set.of(),inputs.objects()));
                var body = json.createObjectNode();
                body.set("signalPlanDTOS",plans);
                body.set("signalPhaseDTOS",UtcsPlan.lanes(json,stages));
                return result("200","处理成功",project(json,body,op.projection,true));
            }
            if (host.auth.gps != null) {
                if (upstream == null || !upstream.path("success").isBoolean()) return ServerResponse.status(502).build();
                if (!upstream.path("success").booleanValue()) return result("500","[赛事车辆GPS]-接口调用失败",null);
                var rows = SupportGps.records(json,upstream.path("result"),op.projection);
                if (host.auth.echoed(rows)) return ServerResponse.status(502).build();
                return result("200","处理成功",rows);
            }
            if ("EMBEDDING".equals(op.instance)) {
                if (upstream == null || upstream.hasNonNull("error")) return ServerResponse.status(502).build();
                var vector = upstream.at(op.response.data);
                if (!vector.isArray() || vector.isEmpty()) return ServerResponse.status(502).build();
                for (var value : vector)
                    if (!value.isNumber() || !Double.isFinite(value.doubleValue()))
                        return ServerResponse.status(502).build();
                return result("200","处理成功",vector);
            }
            if (host.auth.profile.session() != null && host.auth.profile.session().videoGrant()) {
                if (upstream == null || !upstream.path("opCode").isIntegralNumber() || host.auth.echoed(upstream))
                    return ServerResponse.status(502).build();
                if (!"0".equals(upstream.path("opCode").asText()))
                    return result("500",upstream.path("opDesc").asText("服务错误"),null);
                if (IvspEvents.enabled(host.auth.profile))
                    return result("200","处理成功",IvspEvents.data(json,op,upstream));
                if (op.projection.isBoolean()) return result("200","处理成功",null);
                if (!upstream.hasNonNull("data")) return ServerResponse.status(502).build();
                return result("200","处理成功",project(json,upstream.path("data"),op.projection,true));
            }
            if (host.auth.profile.session() != null && host.auth.profile.session().privilegeGrant()) {
                if (upstream == null || !upstream.isObject() || host.auth.echoed(upstream) || !upstream.hasNonNull("code"))
                    return result("060011","科达接口集成异常",null);
                boolean ok = op.path().endsWith("/queryFromOut") ? upstream.path("code").isIntegralNumber()
                        && upstream.path("code").asText().equals("200") : "0".equals(upstream.path("code").asText());
                var data = project(json,upstream,op.projection,true);
                return ok ? result("200","处理成功",data) : result("060010","科达服务返回业务错误",data);
            }
            if (host.auth.omof!=null) {
                if (upstream==null || !upstream.isObject() || host.auth.echoed(upstream))
                    return ServerResponse.status(502).build();
                if (!"0".equals(upstream.path("StatusCode").asText()))
                    return result("400","设备平台查询失败",null);
                return result("200","处理成功",host.auth.omof.page(json,op,inputs,upstream));
            }
            if ("CHANGCHUN".equals(op.instance)) {
                if (upstream==null || upstream.isNull()) return result("500","基础路网接口响应为空",null);
                var rows = upstream.path("data");
                if (rows.isArray() && !rows.isEmpty()) return result("200","处理成功",project(json,rows,op.projection,true));
                String code = upstream.path("code").asText("500");
                String message = upstream.path("msg").asText(upstream.path("message").asText("基础路网路口信息为空"));
                return result(code.isBlank() || code.equals("200") ? "500" : code,message,null);
            }
            if (FlowAlgorithm.applies(op)) {
                if (upstream==null || host.auth.echoed(upstream) || !upstream.hasNonNull("code"))
                    return ServerResponse.status(502).build();
                String code = upstream.path("code").asText();
                if (!code.equals("200"))
                    return result(op.instance.equals("PCITIME") ? "400" : code,"请求失败",null);
                return result("200","处理成功",FlowAlgorithm.data(op,inputs,upstream.path("data"),json));
            }
            if (op.mapRead != null) {
                if (upstream == null || !upstream.isObject() || host.auth.echoed(upstream))
                    return ServerResponse.status(502).build();
                if (op.mapRead.compressed()) {
                    if (upstream.toString().contains(inputs.values().get(host.auth.profile.signedQuery().digest())))
                        return ServerResponse.status(502).build();
                    return result("200", "处理成功", op.mapRead.state(upstream, op.projection, json));
                }
            }
            if (PmsRead.enabled(host.auth.profile)) {
                if (upstream == null || host.auth.echoed(upstream)) return ServerResponse.status(502).build();
                return result("200", "处理成功", PmsRead.response(json,op,upstream));
            }
            if (FeatureRead.enabled(host.auth.profile))
                upstream = FeatureRead.response(json, host.origin, host.auth, inputs, upstream);
            if ("QYH_UAV".equals(op.instance)) DevicePage.map(inputs,upstream);
            if (PlatformRead.applies(op))
                upstream = PlatformRead.response(json, op, upstream);
            if (op.path.equals("/resourcePlatform/listDevice") && upstream.path("ok").asBoolean())
                ((com.fasterxml.jackson.databind.node.ObjectNode)upstream).set("data",
                        PlatformDevices.rows(json,inputs.values().get("deviceAlias"),upstream.path("data")));
            if (op.resourcePath != null && op.resourcePath.startsWith("/search/")) {
                var rows = project(json,upstream,op.projection,true);
                for (var row : rows) {
                    if (!(row instanceof com.fasterxml.jackson.databind.node.ObjectNode object))
                        throw new IllegalArgumentException("Invalid position");
                    String[] pair = row.path("location").asText("").split(",",-1);
                    if (pair.length == 2) object.put("latitude",pair[0]).put("longitude",pair[1]);
                }
                if (host.auth.echoed(rows)) return ServerResponse.status(502).build();
                return result("200","处理成功",rows.isEmpty() ? null : rows);
            }
            if (op.overview != null) {
                if (op.overview.event()) {
                    if (upstream == null || host.auth.echoed(upstream)) return ServerResponse.status(502).build();
                    var event = CrossingEvents.read(upstream, op.overview.shape(), op.projection, json);
                    return result(event.code(), event.message(), event.data());
                }
                var value = op.overview.read(upstream, op.projection, inputs.values(), json);
                return result("200", "处理成功", value);
            }
            if (host.auth.profile.vehicleChallenge()) {
                if (upstream == null || host.auth.echoed(upstream)) return ServerResponse.status(502).build();
                var answer = VehicleChallenge.read(json,op,upstream);
                if (host.auth.echoed(answer)) return ServerResponse.status(502).build();
                return result(answer.path("code").asText(),answer.path("message").asText(),answer.get("data"));
            }
            if (host.auth.profile.session() != null && host.auth.profile.session().fleetGrant()
                    && FleetRead.direct(op.path())) {
                if (upstream == null || !upstream.isObject() || host.auth.echoed(upstream))
                    return ServerResponse.status(502).build();
                var data = project(json,upstream,op.projection,true);
                return result("200","处理成功",data);
            }
            if (host.auth.directory != null) {
                var answer = DirectoryGrant.read(json,upstream,op.projection);
                if (host.auth.echoed(answer)) return ServerResponse.status(502).build();
                return result(answer.path("code").asText(),answer.path("message").asText(),answer.get("data"));
            }
            if (op.event == EventRequest.PAGE) upstream = EventRequest.page(upstream,inputs,json);
            if (op.subscriptionWrite != null) {
                if (upstream == null || host.auth.echoed(upstream)) return ServerResponse.status(502).build();
                boolean accepted = SubscriptionWrite.accepted(upstream);
                return result(accepted ? "200" : "500", accepted ? "处理成功" : "服务错误",
                        json.getNodeFactory().booleanNode(accepted));
            }
            Response mapping = op.response;
            JsonNode status = upstream.at(mapping.status);
            JsonNode data = upstream.at(mapping.data);
            if ((data.isNull() || data.isMissingNode()) && mapping.fallback != null) data = upstream.at(mapping.fallback);
            boolean success = mapping.success.contains(status);
            if (success && host.auth.metro != null) {
                if (data.isMissingNode() || data.isNull() || data.isArray() && data.isEmpty()) success = false;
                else if (!data.isArray()) return ServerResponse.status(502).build();
            }
            if (success && op.parkingService != null && !data.isNull()) {
                if (data.isTextual()) data = json.reader().with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                        .with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY).readTree(data.textValue());
                if (data == null || !data.isObject()) return ServerResponse.status(502).build();
            }
            if (mapping.success.stream().noneMatch(s -> s.getNodeType() == status.getNodeType()))
                return ServerResponse.status(502).build();
            if (mapping.fixed != null) {
                if (!success) return result(mapping.fixed.failureCode, mapping.fixed.failure, null);
                JsonNode projected = data.isMissingNode() || data.isNull() ? null : project(json, data, op.projection, mapping.omitNulls);
                if (projected != null && host.auth.echoed(projected)) return ServerResponse.status(502).build();
                return result("200", mapping.fixed.success, projected);
            }
            JsonNode message = upstream.at(mapping.message);
            if (mapping.alternateMessage != null && (message.isMissingNode() || message.isNull()))
                message = upstream.at(mapping.alternateMessage);
            if (!success && mapping.discardErrorData) data = json.nullNode();
            var signed = host.auth.profile.signedQuery();
            if (signed != null && upstream.toString().contains(inputs.values().get(signed.digest())))
                return ServerResponse.status(502).build();
            if (op.dataset != null && message.isIntegralNumber()) message = json.getNodeFactory().textNode(message.asText());
            if (success && mapping.successMessage != null)
                message = json.getNodeFactory().textNode(mapping.successMessage);
            boolean defaultMessage = success && mapping.defaultMessage != null
                    && (message.isMissingNode() || message.isNull() || "".equals(message.textValue()));
            if ((!message.isTextual() && !defaultMessage) || host.auth.echoed(message)) {
                return ServerResponse.status(502).build();
            }
            boolean absent = data.isMissingNode() || data.isNull();
            if (mapping.aliases != null && data instanceof com.fasterxml.jackson.databind.node.ObjectNode object) {
                mapping.aliases.forEach((source, target) -> {
                    if (!object.has(target) && object.has(source)) object.set(target, object.get(source));
                });
            }
            if (success && mapping.pageSizeVariable != null) {
                if (!data.path("currentPage").isIntegralNumber() || !data.path("totalPage").isIntegralNumber()
                        || !data.path("list").isArray()) throw new IllegalArgumentException("Invalid page");
                var page = json.createObjectNode().put("current", data.path("currentPage").longValue())
                        .put("total", data.path("totalPage").longValue()).put("pages", 0)
                        .put("size", Long.parseLong(inputs.values().get(mapping.pageSizeVariable)));
                page.set("records", data.path("list"));
                data = page;
            }
            if (success && "UTCS_PHASE".equals(op.instance)) UtcsPhase.normalize(data, mapping.rowAliases);
            if (success && "FUSION_PAGE".equals(op.instance)) {
                if (!data.path("records").isArray()) return ServerResponse.status(502).build();
                for (var key : List.of("current","size","total","pages"))
                    if (data.has(key) && !data.path(key).isIntegralNumber()) return ServerResponse.status(502).build();
                for (var record : data.path("records")) {
                    if (!(record instanceof com.fasterxml.jackson.databind.node.ObjectNode row))
                        return ServerResponse.status(502).build();
                    if (row.hasNonNull("fusedParam") && row.path("fusedParam").isEmpty()
                            && (row.path("fusedParam").isObject() || row.path("fusedParam").asText().isEmpty()
                            && row.path("fusedParam").isTextual())) row.putNull("fusedParam");
                }
            }
            if (success && host.auth.agits!=null && !data.path("content").isArray())
                return ServerResponse.status(502).build();
            if (success && host.auth.fileTicket) Goldmsg.validatePage(data);
            if (success && "VIEW_READS".equals(op.instance)) ViewReads.defaults(op,data);
            if (success && mapping.rowAliases != null) {
                var rows = mapping.pageSizeVariable == null ? data : data.path("records");
                for (var row : rows) {
                    if (row instanceof com.fasterxml.jackson.databind.node.ObjectNode object)
                        mapping.rowAliases.forEach((from, to) -> {
                            if (object.has(from)) object.set(to, object.get(from));
                        });
                }
            }
            if (success && op.dataset != null)
                data = op.dataset.response(inputs.objects().get("payload"), upstream, data, json);
            JsonNode output;
            if (success && op.deviceRead != null)
                output = op.deviceRead.map(json,inputs.objects().get(op.parameters.getFirst().variable),data,op.projection);
            else output = absent && (!success || mapping.omitNulls) ? null : project(json, data, op.projection, mapping.omitNulls);
            if (success && (op.jsonWrite == JsonWrite.LEARNING || op.jsonWrite == JsonWrite.VIOLATION)
                    && (output==null || !output.isObject() || output.isEmpty())) return ServerResponse.status(502).build();
            if (op.jsonWrite != null) op.jsonWrite.finish(output);
            if (success && op.resourcePath != null) {
                if (output == null || !output.isArray()) throw new IllegalArgumentException("Expected resource rows");
                var page = json.createObjectNode().put("total",Long.parseLong(upstream.at("/states/total").asText()))
                        .put("current",1).put("size",10).put("pages",0);
                page.set("records",output);
                output = page;
            }
            if (success && op.generateSequence && output != null) {
                for (var item : output) {
                    if (!(item instanceof com.fasterxml.jackson.databind.node.ObjectNode row))
                        throw new IllegalArgumentException("Invalid sequence row");
                    String stamp = java.time.LocalDateTime.now(clock)
                            .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS"));
                    row.put("seq", stamp + String.format(Locale.ROOT,"%03d",
                            java.util.concurrent.ThreadLocalRandom.current().nextInt(1000)));
                }
            }
            if (success && op.congestionMetrics && output != null) {
                for (var row : output) {
                    if (!(row instanceof com.fasterxml.jackson.databind.node.ObjectNode object)) continue;
                    for (String key : List.of("speed","congestionIndexe","congestionMiles")) {
                        if (!object.hasNonNull(key)) continue;
                        try {
                            var value = new java.math.BigDecimal(object.get(key).asText());
                            object.put(key,value);
                            if (key.equals("congestionMiles"))
                                object.put("congestionMilesKm", value.movePointLeft(3).setScale(3, java.math.RoundingMode.HALF_UP));
                        } catch (NumberFormatException invalid) {
                            object.remove(key);
                        }
                    }
                }
            }
            if (success && op.mapRead != null) op.mapRead.transform(output);
            if (success && mapping.enrich != null && output != null) {
                var objects = json.valueToTree(inputs.objects());
                for (var item : output) {
                    if (!(item instanceof com.fasterxml.jackson.databind.node.ObjectNode row)) {
                        return ServerResponse.status(502).build();
                    }
                    mapping.enrich.forEach((field, pointer) -> row.set(field, objects.at(pointer)));
                }
            }
            if (output != null && host.auth.echoed(output)) return ServerResponse.status(502).build();
            String code = op.preserveCode ? status.asText() : success ? "200" : "400";
            if (!success && mapping.errorCode != null) {
                code = errorCode(upstream, mapping);
            }
            return result(code, defaultMessage ? mapping.defaultMessage : message.textValue(), output);
        } catch (TimeoutException timeout) {
            return ServerResponse.status(504).build();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return ServerResponse.status(503).build();
        } catch (IOException | IllegalArgumentException failure) {
            return ServerResponse.status(502).build();
        }
    }

    static JsonNode project(ObjectMapper json, JsonNode value, JsonNode schema, boolean omitNulls) {
        if ("$integer".equals(schema.textValue()) && (!value.isIntegralNumber() || !value.canConvertToLong()))
            throw new IllegalArgumentException("Expected integer");
        if ("$number".equals(schema.textValue()) && !value.isNumber())
            throw new IllegalArgumentException("Expected number");
        if ("$boolean".equals(schema.textValue()) && !value.isBoolean())
            throw new IllegalArgumentException("Expected boolean value");
        if ("$booleanMap".equals(schema.textValue())) {
            if (!value.isObject()) throw new IllegalArgumentException("Expected boolean map");
            for (var entry : value) {
                if (!entry.isBoolean()) throw new IllegalArgumentException("Expected boolean map value");
            }
            return value;
        }
        if ("$object".equals(schema.textValue()) && !value.isObject())
            throw new IllegalArgumentException("Expected object");
        if ("$string".equals(schema.textValue()) && !value.isTextual())
            throw new IllegalArgumentException("Expected text field");
        if (schema.isValueNode()) return value;
        if (schema.isArray() && value.isArray()) {
            var array = json.createArrayNode();
            value.forEach(item -> array.add(item.isNull() ? item : project(json, item, schema.get(0), omitNulls)));
            return array;
        }
        if (schema.isObject() && value.isObject()) {
            var object = json.createObjectNode();
            schema.fields().forEachRemaining(field -> {
                JsonNode child = value.get(field.getKey());
                if (child == null && field.getValue().isTextual() && !field.getValue().textValue().startsWith("$"))
                    child = value.get(field.getValue().textValue());
                if (child == null && field.getValue().isIntegralNumber()) child = field.getValue();
                if (child != null && !(omitNulls && child.isNull())) object.set(field.getKey(),
                        child.isNull() ? child : project(json, child, field.getValue(), omitNulls));
            });
            return object;
        }
        throw new IllegalArgumentException("Unexpected result shape");
    }

    private ServerResponse result(String code, String message, JsonNode data) {
        var body = json.createObjectNode().put("code", code).put("message", message)
                .put("timestamp", clock.millis());
        if (data != null) body.set("data", data);
        return ServerResponse.ok().body(body);
    }

    @Override
    public void close() {
        hosts.values().forEach(host -> {
            if (host.logQueue!=null) host.logQueue.close();
            host.executor.close();
        });
    }
}
