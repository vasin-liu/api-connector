package com.suntek.apiconnector.runtime.protocol;

import com.sun.net.httpserver.HttpServer;
import com.suntek.apiconnector.core.api.ExecuteCommand;
import com.suntek.apiconnector.core.api.ExecuteOptions;
import com.suntek.apiconnector.core.flow.StepOutcomeType;
import com.suntek.apiconnector.core.http.ResponseBody;
import com.suntek.apiconnector.core.jsonpath.RestrictedJsonPath;
import com.suntek.apiconnector.core.jsonpath.RestrictedJsonPath.JsonSelect;
import com.suntek.apiconnector.runtime.client.Phase0ApiClient;
import com.suntek.apiconnector.runtime.time.ScriptedClock;
import com.suntek.apiconnector.runtime.time.ScriptedNonce;
import com.suntek.apiconnector.transport.RawHttpResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfSystemProperty(named = "artemis.sdkClasspath", matches = ".+")
class ArtemisHostSimulatorTest {
    private static final String PARKING = "/artemis/api/pms/v1/park/remainSpaceNum";
    private static final String MONITORING = "/artemis/api/resource/v1/monitoringPoint/search";
    private static final String AK = "pilot-ak";
    private static final String SK = "pilot-sk";
    private static final String SIGNED_HEADERS = "X-Ca-Key,X-Ca-Nonce,X-Ca-Timestamp";
    private static final Map<String, Fixture> FIXTURES = Map.of(
            PARKING, new Fixture("{\"parkSyscode\":\"park-test\"}",
                    "{\"code\":\"0\",\"msg\":\"success\",\"data\":[{\"parkSyscode\":\"park-test\",\"leftPlace\":17}]}"),
            MONITORING, new Fixture("{\"name\":\"test-camera\",\"pageNo\":1,\"pageSize\":20}",
                    "{\"code\":\"0\",\"msg\":\"success\",\"data\":{\"total\":1,\"pageNo\":1,\"pageSize\":20,"
                            + "\"list\":[{\"indexCode\":\"point-test\",\"name\":\"test-camera\"}]}}"));

    @Test
    void sdkAndConnectorUseTheSameVendorContracts() throws Exception {
        var captured = new LinkedBlockingQueue<Capture>();
        var retryNext = new AtomicBoolean();
        var hold = new AtomicReference<Hold>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                String path = exchange.getRequestURI().getRawPath();
                var body = new String(exchange.getRequestBody().readAllBytes(), UTF_8);
                var request = new Capture(exchange.getRequestMethod(), path,
                        exchange.getRequestURI().getRawQuery(), body, Map.copyOf(exchange.getRequestHeaders()));
                captured.add(request);
                var fixture = FIXTURES.get(path);
                if (fixture == null) {
                    exchange.sendResponseHeaders(404, -1);
                    return;
                }
                String mismatch = mismatch(request);
                if (mismatch != null) {
                    respond(exchange, 401, mismatch);
                    return;
                }
                if (!fixture.body().equals(body)) {
                    respond(exchange, 400, "request body mismatch");
                    return;
                }
                var activeHold = hold.get();
                if (activeHold != null) {
                    activeHold.received().countDown();
                    try {
                        activeHold.release().await(12, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    respond(exchange, 503, "held response");
                    return;
                }
                if (retryNext.getAndSet(false)) {
                    respond(exchange, 503, "retry fixture");
                    return;
                }
                respond(exchange, 200, fixture.response());
            }
        });
        server.start();
        try {
            var javaExecutable = Path.of(System.getProperty("java.home"), "bin", "java").toString();
            var testClasses = Path.of(getClass().getProtectionDomain().getCodeSource().getLocation().toURI());
            var classpath = testClasses + java.io.File.pathSeparator + System.getProperty("artemis.sdkClasspath");
            var childLog = Files.createTempFile("artemis-sdk-pilot-", ".log");
            var child = new ProcessBuilder(javaExecutable, "-cp", classpath, ArtemisSdkPilotProbe.class.getName(),
                    Integer.toString(server.getAddress().getPort()), AK, SK,
                    PARKING, encode(FIXTURES.get(PARKING).body()), encode(FIXTURES.get(PARKING).response()),
                    MONITORING, encode(FIXTURES.get(MONITORING).body()), encode(FIXTURES.get(MONITORING).response()))
                    .redirectErrorStream(true)
                    .redirectOutput(childLog.toFile()).start();
            try {
                assertThat(child.waitFor(20, TimeUnit.SECONDS)).as("isolated Artemis SDK process").isTrue();
                assertThat(child.exitValue()).as("SDK simulator checks: %s; JVM errors: %s",
                        captured.stream().map(ArtemisHostSimulatorTest::mismatch).toList(),
                        Files.readAllLines(childLog).stream()
                                .filter(line -> line.startsWith("Exception in thread") || line.startsWith("Caused by:"))
                                .toList()).isZero();
            } finally {
                if (child.isAlive()) {
                    child.destroyForcibly();
                    child.waitFor(5, TimeUnit.SECONDS);
                }
                Files.deleteIfExists(childLog);
            }
            assertThat(captured).hasSize(FIXTURES.size());
            Capture parking = captured.element();
            for (String path : List.of(PARKING, MONITORING)) {
                var request = captured.remove();
                assertThat(request.path()).isEqualTo(path);
                assertThat(request.method()).isEqualTo("POST");
                assertThat(request.query()).isNull();
                assertThat(request.body()).isEqualTo(FIXTURES.get(path).body());
                assertThat(request.header("Content-MD5")).isNull();
            }
            try (var http = HttpClient.newHttpClient()) {
                var uri = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + PARKING);
                var badSignature = tamper(uri, parking, parking.body(), "invalid");
                var badBody = tamper(uri, parking, "{\"parkSyscode\":\"changed\"}", parking.header("X-Ca-Signature"));
                assertRejected(http, badSignature, "signature mismatch");
                var response = http.send(badBody, HttpResponse.BodyHandlers.ofString());
                assertThat(response.statusCode()).isEqualTo(400);
                assertThat(response.body()).isEqualTo("request body mismatch");
                captured.clear();
                for (String path : List.of(PARKING, MONITORING)) {
                    long started = System.nanoTime();
                    var fixture = FIXTURES.get(path);
                    var result = connector(http, server.getAddress().getPort(), path, fixture)
                            .execute(command()).result().toCompletableFuture().get(10, TimeUnit.SECONDS);
                    assertThat(result.outcome()).isEqualTo(StepOutcomeType.SUCCESS);
                    var responseBody = new String(((ResponseBody.BytesBody) result.body()).bytes(), UTF_8);
                    assertThat(RestrictedJsonPath.select(responseBody, "$.code")).isEqualTo(JsonSelect.found("0"));
                    assertThat(RestrictedJsonPath.select(responseBody, "$.data"))
                            .isInstanceOf(JsonSelect.Found.class)
                            .isEqualTo(RestrictedJsonPath.select(fixture.response(), "$.data"));
                    var request = captured.remove();
                    assertThat(request.path()).isEqualTo(path);
                    assertThat(request.body()).isEqualTo(fixture.body());
                    assertThat(request.header("Content-MD5")).isNotBlank();
                    System.out.printf("Artemis fixture %s load and execute: %d ms%n", path,
                            TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
                    if (path.equals(PARKING)) {
                        assertRejected(http, tamper(URI.create("http://127.0.0.1:"
                                + server.getAddress().getPort() + path), request,
                                "{\"parkSyscode\":\"changed\"}", request.header("X-Ca-Signature")),
                                "body digest mismatch");
                        assertThat(captured).hasSize(1);
                        captured.clear();
                    }
                }
                assertThat(captured).isEmpty();
                int port = server.getAddress().getPort();
                var parkingFixture = FIXTURES.get(PARKING);
                retryNext.set(true);
                var retry = connector(http, port, PARKING, parkingFixture)
                        .execute(command()).result().toCompletableFuture().get(10, TimeUnit.SECONDS);
                assertThat(retry.outcome()).isEqualTo(StepOutcomeType.SUCCESS);
                assertThat(captured).hasSize(2);
                Capture first = captured.remove();
                Capture second = captured.remove();
                assertThat(second.body()).isEqualTo(first.body());
                assertThat(second.header("X-Ca-Timestamp")).isNotEqualTo(first.header("X-Ca-Timestamp"));
                assertThat(second.header("X-Ca-Nonce")).isNotEqualTo(first.header("X-Ca-Nonce"));
                assertThat(!second.header("X-Ca-Signature").equals(first.header("X-Ca-Signature")))
                        .as("signature changes after rebuild").isTrue();

                var timeoutHold = new Hold();
                hold.set(timeoutHold);
                try {
                    var timeout = connector(http, port, PARKING, parkingFixture, false).execute(command());
                    assertThat(timeoutHold.received().await(5, TimeUnit.SECONDS)).isTrue();
                    assertThat(timeout.result().toCompletableFuture().get(10, TimeUnit.SECONDS).outcome())
                            .isEqualTo(StepOutcomeType.UNKNOWN_OUTCOME);
                    assertThat(captured).hasSize(1);
                    captured.clear();
                } finally {
                    timeoutHold.release().countDown();
                }

                var cancelHold = new Hold();
                hold.set(cancelHold);
                var cancelClient = connector(http, port, PARKING, parkingFixture);
                var cancel = cancelClient.execute(command());
                try {
                    assertThat(cancelHold.received().await(5, TimeUnit.SECONDS)).isTrue();
                    cancelClient.cancel(cancel.executionId());
                    cancelHold.release().countDown();
                    assertThat(cancel.result().toCompletableFuture().get(10, TimeUnit.SECONDS).outcome())
                            .isEqualTo(StepOutcomeType.CANCELLED);
                    assertThat(captured).hasSize(1);
                } finally {
                    cancelHold.release().countDown();
                }
            }
        } finally {
            server.stop(0);
        }
    }

    private static ExecuteCommand command() {
        return new ExecuteCommand("hikvision-artemis-post", "business", Map.of(), Optional.empty(),
                new ExecuteOptions(Duration.ofSeconds(10), false, Map.of()));
    }

    private static String encode(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(UTF_8));
    }

    private static Phase0ApiClient connector(HttpClient http, int port, String path, Fixture fixture) {
        return connector(http, port, path, fixture, true);
    }

    private static Phase0ApiClient connector(HttpClient http, int port, String path, Fixture fixture,
                                            boolean allowReplay) {
        var client = new Phase0ApiClient((request, context) -> {
            var outbound = HttpRequest.newBuilder(request.uri()).timeout(Duration.ofSeconds(5))
                    .POST(HttpRequest.BodyPublishers.ofByteArray(request.body().orElseThrow()));
            request.headers().forEach((name, values) -> values.forEach(value -> outbound.header(name, value)));
            try {
                var response = http.send(outbound.build(), HttpResponse.BodyHandlers.ofByteArray());
                return new RawHttpResponse(response.statusCode(), response.headers().map(),
                        new ResponseBody.BytesBody(response.body(), response.headers().firstValue("Content-Type")), true);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (java.io.IOException e) {
                return new RawHttpResponse(0, Map.of(), new ResponseBody.EmptyBody(), false);
            }
            return new RawHttpResponse(0, Map.of(), new ResponseBody.EmptyBody(), false);
        }, new ScriptedClock(1000L, 2000L, 3000L), new ScriptedNonce("1", "2", "3"));
        client.secrets().put("secret/hikvision-artemis-post/access-key", AK);
        client.secrets().put("secret/hikvision-artemis-post/secret-key", SK);
        String yaml = ProtocolDefinitions.hikvisionArtemisPost()
                .replace("https://hikvision.example", "http://127.0.0.1:" + port)
                .replace("/artemis/api/demo", path)
                .replace("{\"pageNo\":1,\"pageSize\":20}", fixture.body())
                .replace("    query:\n      start: \"{global.start}\"\n      size: \"{global.size}\"\n", "")
                .replace("            - { value: \"?\" }\n            - { var: execution.canonicalQuery }\n", "");
        client.loadPublished(allowReplay ? yaml : yaml.replace("allowAutomaticReplay: true", "allowAutomaticReplay: false"));
        return client;
    }

    private static void respond(com.sun.net.httpserver.HttpExchange exchange, int status, String body)
            throws java.io.IOException {
        byte[] bytes = body.getBytes(UTF_8);
        exchange.getResponseHeaders().set("Content-Type", status == 200 ? "application/json" : "text/plain");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    private static HttpRequest tamper(URI uri, Capture source, String body, String signature) {
        var request = HttpRequest.newBuilder(uri).POST(HttpRequest.BodyPublishers.ofString(body));
        for (String name : List.of("Accept", "Content-Type", "Content-MD5", "Date", "X-Ca-Key",
                "X-Ca-Nonce", "X-Ca-Timestamp", "X-Ca-Signature-Headers")) {
            String value = source.header(name);
            if (value != null) {
                request.header(name, value);
            }
        }
        return request.header("X-Ca-Signature", signature).build();
    }

    private static void assertRejected(HttpClient http, HttpRequest request, String checkpoint) throws Exception {
        long started = System.nanoTime();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.body()).isEqualTo(checkpoint);
        System.out.printf("Artemis %s response: %d ms%n", checkpoint,
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
    }

    private static String mismatch(Capture request) {
        if (!request.method().equals("POST") || request.query() != null) {
            return "request target mismatch";
        }
        String signedHeaders = request.header("X-Ca-Signature-Headers");
        if (!AK.equals(request.header("X-Ca-Key"))
                || !SIGNED_HEADERS.equalsIgnoreCase(signedHeaders)
                || request.header("X-Ca-Nonce") == null || request.header("X-Ca-Timestamp") == null) {
            return "signed header mismatch";
        }
        try {
            var base64 = Base64.getEncoder();
            String digest = base64.encodeToString(MessageDigest.getInstance("MD5").digest(request.body().getBytes(UTF_8)));
            if (request.header("Content-MD5") != null && !digest.equals(request.header("Content-MD5"))) {
                return "body digest mismatch";
            }
            var canonical = new StringBuilder("POST\n");
            for (String name : List.of("Accept", "Content-MD5", "Content-Type", "Date")) {
                String value = request.header(name);
                if (value != null) {
                    canonical.append(value).append('\n');
                }
            }
            for (String name : signedHeaders.split(",")) {
                canonical.append(name).append(':').append(request.header(name)).append('\n');
            }
            canonical.append(request.path());
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SK.getBytes(UTF_8), "HmacSHA256"));
            String signature = base64.encodeToString(mac.doFinal(canonical.toString().getBytes(UTF_8)));
            return signature.equals(request.header("X-Ca-Signature")) ? null : "signature mismatch";
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Simulator signing primitives unavailable", e);
        }
    }

    private record Fixture(String body, String response) {}

    private record Hold(CountDownLatch received, CountDownLatch release) {
        Hold() {
            this(new CountDownLatch(1), new CountDownLatch(1));
        }
    }

    private record Capture(String method, String path, String query, String body,
                           Map<String, List<String>> headers) {
        String header(String name) {
            return headers.entrySet().stream().filter(entry -> entry.getKey().equalsIgnoreCase(name))
                    .map(entry -> entry.getValue().getFirst()).findFirst().orElse(null);
        }
    }
}

final class ArtemisSdkPilotProbe {
    public static void main(String[] args) throws Exception {
        int port = Integer.parseInt(args[0]);
        var config = Class.forName("com.hikvision.artemis.sdk.config.ArtemisConfig");
        config.getField("host").set(null, "127.0.0.1:" + port);
        config.getField("appKey").set(null, args[1]);
        config.getField("appSecret").set(null, args[2]);
        var client = Class.forName("com.hikvision.artemis.sdk.ArtemisHttpUtil");
        var post = client.getMethod("doPostStringArtemis",
                Map.class, String.class, Map.class, String.class, String.class);
        for (int index = 3; index < args.length; index += 3) {
            String path = args[index];
            String body = new String(Base64.getDecoder().decode(args[index + 1]), UTF_8);
            String expected = new String(Base64.getDecoder().decode(args[index + 2]), UTF_8);
            Object response = post.invoke(null, Map.of("http://", path), body, null, null, "application/json");
            if (!expected.equals(response)) {
                throw new IllegalStateException("Unexpected simulator response for " + path);
            }
        }
    }
}
