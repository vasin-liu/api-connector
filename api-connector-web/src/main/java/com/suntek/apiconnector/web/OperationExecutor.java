package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.suntek.apiconnector.core.api.ExecuteCommand;
import com.suntek.apiconnector.core.api.ExecuteOptions;
import com.suntek.apiconnector.core.flow.StepOutcomeType;
import com.suntek.apiconnector.core.http.ResponseBody;
import com.suntek.apiconnector.core.value.DataValue;
import com.suntek.apiconnector.runtime.client.Phase0ApiClient;
import com.suntek.apiconnector.transport.RawHttpRequest;
import com.suntek.apiconnector.transport.RawHttpResponse;
import com.suntek.apiconnector.transport.TransportContext;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static java.nio.charset.StandardCharsets.UTF_8;

/** One client and credential store per configured instance. */
final class OperationExecutor implements AutoCloseable {
    private final Phase0ApiClient client = new Phase0ApiClient(this::send);
    private final HttpClient http;
    private final Duration timeout;
    private final AuthBinding auth;
    private final URI origin;
    // Phase0 cancellation is cooperative. Bridge it to the in-flight HTTP exchange.
    private final Map<String,String> privateInputs = new ConcurrentHashMap<>();
    private final Map<String, CompletableFuture<HttpResponse<byte[]>>> calls = new ConcurrentHashMap<>();

    OperationExecutor(URI base, Duration timeout, AuthBinding auth) {
        this.auth = auth;
        this.origin = base;
        this.timeout = timeout;
        auth.install(client);
        http = HttpClient.newBuilder().connectTimeout(timeout).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    void publish(String resource) {
        try (var stream = OperationExecutor.class.getResourceAsStream(resource)) {
            if (stream == null) throw new IllegalArgumentException("Missing protocol " + resource);
            client.loadPublished(new String(stream.readAllBytes(), UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // The runtime appends bindings verbatim. Encode each query component exactly once.
    static String encode(String value) {
        return URLEncoder.encode(value, UTF_8).replace("+", "%20");
    }

    String execute(String operation, Map<String, String> parameters) throws InterruptedException, TimeoutException, IOException {
        return execute(operation, parameters, Set.of(), Map.of());
    }

    String execute(String operation, Map<String, String> parameters, Set<String> rawVariables,
                   Map<String, JsonNode> objects) throws InterruptedException, TimeoutException, IOException {
        return execute(operation, parameters, rawVariables, objects, false);
    }

    String execute(String operation, Map<String, String> parameters, Set<String> rawVariables,
                   Map<String, JsonNode> objects, boolean gzip) throws InterruptedException, TimeoutException, IOException {
        byte[] bytes = executeBytes(operation,parameters,rawVariables,objects);
        return gzip ? MapReadMode.decode(bytes) : new String(bytes, UTF_8);
    }

    byte[] executeBytes(String operation, Map<String,String> parameters, Set<String> rawVariables,
                        Map<String,JsonNode> objects) throws InterruptedException, TimeoutException, IOException {
        return executeResponse(operation,parameters,rawVariables,objects).bytes();
    }

    record ExecutedResponse(byte[] bytes, java.net.http.HttpHeaders headers) {}

    ExecutedResponse executeResponse(String operation, Map<String,String> parameters, Set<String> rawVariables,
                                     Map<String,JsonNode> objects) throws InterruptedException, TimeoutException, IOException {
        String id = UUID.randomUUID().toString();
        var input = new java.util.HashMap<String, DataValue>();
        parameters.forEach((key, value) -> {
            if (auth.passwordPath!=null) return;
            if ((auth.publicSso || auth.yhb!=null) && key.equals("userToken")) return;
            input.put(key,new DataValue.StringValue(rawVariables.contains(key) ? value : encode(value)));
        });
        objects.forEach((key, node) -> {
            if (auth.profile.credentials().containsKey("bodyKey")) {
                if (!"payload".equals(key) || !node.isObject() || node.has("userKey"))
                    throw new IllegalArgumentException("Invalid protected body");
                String payload = node.toString();
                // The pipeline writes the credential first. Only the remaining JSON fields are ordinary inputs.
                input.put(key, new DataValue.StringValue(node.isEmpty() ? "}" : "," + payload.substring(1)));
            } else {
                input.put(key, auth.profile.signature() != null ? new DataValue.StringValue(node.toString())
                        : new DataValue.JsonValue(node.toString()));
            }
        });
        input.put("baseUrl", new DataValue.StringValue(origin.toString()));
        input.put("callId", new DataValue.StringValue(id));
        var command = new ExecuteCommand(operation, "business", input, Optional.empty(),
                new ExecuteOptions(timeout, false, Map.of()));
        calls.put(id, new CompletableFuture<>());
        try {
            if (auth.publicSso || auth.yhb!=null) privateInputs.put(id,parameters.get("userToken"));
            if (auth.passwordPath!=null) privateInputs.put(id,parameters.get("privateBody"));
            var handle = client.execute(command);
            try {
                var result = handle.result().toCompletableFuture().get(timeout.toMillis(), TimeUnit.MILLISECONDS);
                if (result.outcome() != StepOutcomeType.SUCCESS || result.httpStatus().orElse(0) != 200
                        || !(result.body() instanceof ResponseBody.BytesBody body)) {
                    throw new IOException("Upstream request failed");
                }
                var response = calls.get(id).getNow(null);
                if (response==null) throw new IOException("Missing HTTP response");
                return new ExecutedResponse(body.bytes(),response.headers());
            } catch (InterruptedException | TimeoutException e) {
                client.cancel(handle.executionId());
                throw e;
            } catch (ExecutionException e) {
                if (e.getCause() instanceof UncheckedIOException io && io.getCause() instanceof HttpTimeoutException) {
                    throw new TimeoutException();
                }
                throw new IOException("Upstream transport failed");
            }
        } finally {
            privateInputs.remove(id);
            calls.remove(id).cancel(true);
        }
    }

    private static final com.fasterxml.jackson.databind.ObjectMapper JSON = new com.fasterxml.jackson.databind.ObjectMapper();

    private static void rejectFieldEcho(byte[] sent, byte[] received, String field) {
        try {
            var request = JSON.readTree(sent);
            var response = JSON.readTree(received);
            String key = request==null ? "" : request.path(field).asText("");
            if (key.isEmpty() || response==null || response.isMissingNode() || response.toString().contains(key))
                throw new IllegalArgumentException("Invalid protected response");
        } catch (IOException invalid) {
            throw new IllegalArgumentException("Invalid protected request");
        }
    }

    private RawHttpResponse send(RawHttpRequest request, TransportContext context) {
        String id = request.headers().get("X-Internal-Call").getFirst();
        URI target = request.uri();
        if (!origin.getScheme().equalsIgnoreCase(target.getScheme())
                || !origin.getHost().equalsIgnoreCase(target.getHost())
                || origin.getPort() != target.getPort() || target.getUserInfo() != null
                || target.getRawFragment() != null) {
            throw new IllegalArgumentException("Request outside configured origin");
        }
        if (auth.gps != null && SupportGps.QUERY.equals(target.getRawPath())
                && SupportGps.header(request.headers(),"X-Access-Token").isBlank()) {
            // Start the engine authentication flow without sending an unsigned plate number.
            return new RawHttpResponse(401,Map.of(),new ResponseBody.BytesBody(new byte[0],Optional.empty()),true);
        }
        URI destination = auth.gps == null ? target : auth.gps.endpoint(target);
        if (auth.fileTicket) destination = Goldmsg.endpoint(target,request.headers());
        var builder = HttpRequest.newBuilder(auth.resource == null ? destination : auth.resource.endpoint(target)).timeout(timeout);
        if (auth.yhb!=null) {
            auth.yhb.sign(builder,target,request.headers());
            String ticket = privateInputs.remove(id);
            if (ticket==null) throw new IllegalArgumentException("Missing request ticket");
            builder.setHeader("Authorization","Bearer "+ticket);
        }
        if (auth.track!=null) auth.track.sign(builder,target,request.body().orElseThrow());
        if (auth.vehicleAccess!=null) auth.vehicleAccess.sign(builder,target,request.headers());
        if (auth.parkingAccess!=null) auth.parkingAccess.sign(builder,target,request.headers());
        request.headers().forEach((name, values) -> {
            if (auth.allows(target, name)) {
                values.forEach(value -> builder.header(name, value));
                if (auth.resource != null && name.equalsIgnoreCase("Authorization"))
                    auth.resource.headers(builder,values.getFirst());
            }
        });
        boolean grant = auth.directory != null && auth.directory.isLogin(target);
        if (grant) auth.directory.authorize(builder);
        boolean videoLogin = auth.profile.session() != null && auth.profile.session().videoGrant()
                && (IvspEvents.enabled(auth.profile) ? IvspEvents.LOGIN : VideoAccount.LOGIN).equals(target.getRawPath());
        if (auth.ivs!=null) auth.ivs.authorize(builder,target);
        var outbound = auth.ivs!=null && HuaweiIvs.LOGIN.equals(target.getRawPath()) ? auth.ivs.login(builder)
                : auth.passwordPath!=null ? PublicPassword.request(builder,target,auth.passwordPath,privateInputs.remove(id))
                : auth.publicSso ? PublicSso.request(builder,target,privateInputs.remove(id))
                : auth.agits!=null ? auth.agits.request(builder,target,request.headers())
                : auth.smsCredentials!=null ? builder.POST(HttpRequest.BodyPublishers.ofString(
                        new String(request.body().orElseThrow(),UTF_8)+auth.smsCredentials)).build()
                : auth.position!=null ? auth.position.request(builder,target,request.headers(),request.body().orElseThrow())
                : videoLogin ? VideoAccount.multipart(builder,request.body().orElseThrow()) : switch (request.method()) {
            case "GET" -> builder.GET().build();
            case "POST" -> builder.POST(grant ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(
                    request.body().orElseThrow(() -> new IllegalArgumentException("Missing POST body")))).build();
            case "PUT", "DELETE" -> {
                if (auth.profile.session() == null || !auth.profile.session().privilegeGrant())
                    throw new IllegalArgumentException("Unsupported upstream method");
                yield builder.method(request.method(),HttpRequest.BodyPublishers.ofByteArray(
                        request.body().orElseThrow(() -> new IllegalArgumentException("Missing request body")))).build();
            }
            default -> throw new IllegalArgumentException("Unsupported upstream method");
        };
        if (auth.stream!=null) return auth.stream.send(http,outbound,id);
        var exchange = calls.computeIfPresent(id, (key, pending) ->
                http.sendAsync(outbound, HttpResponse.BodyHandlers.ofByteArray()));
        if (exchange == null) {
            throw new java.util.concurrent.CancellationException();
        }
        try {
            var response = exchange.get();
            if (auth.profile.vehicleChallenge())
                VehicleChallenge.check(target,request.headers(),response.statusCode(),response.body());
            if (auth.vehicleAccess!=null && response.statusCode()==200)
                VehicleAccess.check(target,request.headers(),response.body(),auth);
            if (auth.parkingAccess!=null && response.statusCode()==200)
                auth.parkingAccess.check(target,request.headers(),response.body(),auth);
            if (auth.gps!=null && response.statusCode()==200)
                auth.gps.check(target,request.headers(),response.body());
            auth.checkResponse(target, request.headers(), response.body());
            if (auth.profile.credentials().containsKey("appSecret")
                    && "secret/cetc/app-secret".equals(auth.profile.credentials().get("appSecret").ref()))
                rejectFieldEcho(request.body().orElseThrow(),response.body(),"data");
            if (ParkingRequest.enabled(auth.profile))
                rejectFieldEcho(request.body().orElseThrow(),response.body(),"key");
            byte[] body = auth.resource == null || response.statusCode() != 200 ? response.body()
                    : auth.resource.response(target,request.headers(),response.body());
            if (auth.agits!=null && response.statusCode()==200)
                body = auth.agits.response(target,request.headers(),body);
            if (auth.fileTicket && response.statusCode()==200)
                body = Goldmsg.response(target,request.headers(),body,auth);
            if (grant && response.statusCode() == 200) body = DirectoryGrant.normalize(body);
            if (auth.profile.credentials().containsKey("trafficApp") && response.statusCode() == 200)
                body = CheckpointRead.check(target,request.headers(),body,auth);
            if (auth.position!=null && response.statusCode()==200)
                body = PositionForm.check(request.headers(),body,auth);
            if (PlatformRead.authenticated(auth.profile) && response.statusCode() == 200)
                body = PlatformRead.check(target, request.headers(), body, auth);
            if (PlatformRead.authenticated(auth.profile) && PlatformDownload.PATH.equals(target.getRawPath()) && response.statusCode()==200)
                PlatformDownload.rejectEcho(request.headers(),response.headers(),body);
            return new RawHttpResponse(response.statusCode(), response.headers().map(),
                    new ResponseBody.BytesBody(body, response.headers().firstValue("Content-Type")), true);
        } catch (InterruptedException e) {
            exchange.cancel(true);
            Thread.currentThread().interrupt();
            throw new java.util.concurrent.CancellationException();
        } catch (ExecutionException e) {
            if (e.getCause() instanceof HttpTimeoutException timeoutFailure) {
                throw new UncheckedIOException(timeoutFailure);
            }
            throw new UncheckedIOException(new IOException("Upstream transport failed"));
        }
    }

    org.springframework.web.servlet.function.ServerResponse stream(String operation,JsonNode payload)
            throws InterruptedException, TimeoutException, IOException {
        String id = UUID.randomUUID().toString();
        var command = new ExecuteCommand(operation,"business",Map.of(
                "baseUrl",new DataValue.StringValue(origin.toString()),
                "callId",new DataValue.StringValue(id),
                "payload",new DataValue.JsonValue(payload.toString())),Optional.empty(),
                new ExecuteOptions(timeout,false,Map.of()));
        auth.stream.reserve(id);
        boolean handedOff = false;
        try {
            var handle = client.execute(command);
            try {
                var result = handle.result().toCompletableFuture().get(timeout.toMillis(),TimeUnit.MILLISECONDS);
                if (result.outcome()!=StepOutcomeType.SUCCESS || result.httpStatus().orElse(0)!=200
                        || !(result.body() instanceof ResponseBody.StreamBody body)) throw new IOException();
                var response = auth.stream.forward(id,body);
                handedOff = true;
                return response;
            } catch (ExecutionException failure) {
                throw new IOException("Stream unavailable");
            } catch (InterruptedException | TimeoutException failure) {
                client.cancel(handle.executionId());
                throw failure;
            }
        } finally {
            if (!handedOff) auth.stream.release(id);
        }
    }

    @Override
    public void close() {
        if (auth.stream!=null) auth.stream.close();
        calls.values().forEach(call -> call.cancel(true));
        http.close();
    }
}
