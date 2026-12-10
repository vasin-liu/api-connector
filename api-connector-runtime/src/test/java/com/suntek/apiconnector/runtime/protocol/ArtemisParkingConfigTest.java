package com.suntek.apiconnector.runtime.protocol;

import com.sun.net.httpserver.HttpServer;
import com.suntek.apiconnector.core.api.ExecuteCommand;
import com.suntek.apiconnector.core.api.ExecuteOptions;
import com.suntek.apiconnector.core.api.ExecutionResult;
import com.suntek.apiconnector.core.flow.StepOutcomeType;
import com.suntek.apiconnector.core.http.ResponseBody;
import com.suntek.apiconnector.core.jsonpath.RestrictedJsonPath;
import com.suntek.apiconnector.core.jsonpath.RestrictedJsonPath.JsonSelect;
import com.suntek.apiconnector.core.value.DataValue;
import com.suntek.apiconnector.runtime.client.Phase0ApiClient;
import com.suntek.apiconnector.runtime.example.ArtemisParkingCli;
import com.suntek.apiconnector.runtime.pipeline.JsonBytes;
import com.suntek.apiconnector.transport.RawHttpResponse;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ArtemisParkingConfigTest {
    private static final String API = "hikvision-artemis-parking";
    private static final String PARKING_PATH = "/artemis/api/pms/v1/park/remainSpaceNum";
    private static final String ACCESS_KEY = "pilot-ak";
    private static final String SECRET_KEY = "pilot-sk";
    private static final String ACCESS_KEY_REF = "secret/" + API + "/access-key";
    private static final String SECRET_KEY_REF = "secret/" + API + "/secret-key";
    private static final String ESCAPED_PARKING_ID = "park-\"second";
    private static final Path DEFINITION = Path.of("..", "docs", "design", "v2.7-protocols",
            "hikvision-artemis-parking.yaml");

    @Test
    void publishedDefinitionQueriesTwoParkingIds() throws Exception {
        try (var simulator = new ParkingSimulator(false)) {
            var client = simulator.client(SECRET_KEY);
            assertParkingResult(execute(client, simulator.baseUrl(), "park-first"), "park-first", 17);
            assertParkingResult(execute(client, simulator.baseUrl(), ESCAPED_PARKING_ID), ESCAPED_PARKING_ID, 8);
            assertThat(simulator.requests.size()).isEqualTo(2);
        }
    }

    @Test
    void missingGatewayOrCredentialSendsNothing() throws Exception {
        try (var simulator = new ParkingSimulator(false)) {
            assertThatThrownBy(() -> execute(simulator.client(SECRET_KEY), "", "park-first"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Artemis gateway URL is required");
            assertThatThrownBy(() -> simulator.client(null))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Artemis credentials are required");
            assertThat(simulator.requests.size()).isZero();
        }
    }

    @Test
    void invalidSignatureProducesRedactedRejection() throws Exception {
        try (var simulator = new ParkingSimulator(false)) {
            var result = execute(simulator.client("incorrect-secret"), simulator.baseUrl(), "park-first");
            assertThat(result.httpStatus()).contains(401);
            assertThat(result.outcome()).isNotEqualTo(StepOutcomeType.SUCCESS);
            var request = simulator.requests.remove();
            assertThat(responseBody(result)).isEqualTo("signature mismatch");
            assertThat(String.valueOf(result.trace())).doesNotContain(
                    ACCESS_KEY, SECRET_KEY, "incorrect-secret", request.header("X-Ca-Signature"), "POST\n*/*");
        }
    }

    @Test
    void timeoutAfterReceiptDoesNotReplay() throws Exception {
        try (var simulator = new ParkingSimulator(true)) {
            var result = execute(simulator.client(SECRET_KEY), simulator.baseUrl(), "park-first");
            assertThat(result.outcome()).isEqualTo(StepOutcomeType.UNKNOWN_OUTCOME);
            assertThat(result.httpStatus()).isEmpty();
            assertThat(simulator.requests.size()).isEqualTo(1);
        }
    }

    @Test
    void cliLoadsOneDefinitionForTwoParkingIds() throws Exception {
        try (var simulator = new ParkingSimulator(false)) {
            assertCliParking(cli(simulator.baseUrl(), "park-first", SECRET_KEY), "park-first", 17);
            assertCliParking(cli(simulator.baseUrl(), ESCAPED_PARKING_ID, SECRET_KEY), ESCAPED_PARKING_ID, 8);
            assertThat(simulator.requests.size()).isEqualTo(2);
        }
    }

    @Test
    void cliFailsBeforeSendWhenArgumentsOrCredentialsAreMissing() throws Exception {
        try (var simulator = new ParkingSimulator(false)) {
            assertCliFailure(cli(simulator.baseUrl(), null, SECRET_KEY), 2, "Usage:");
            assertCliFailure(cli(simulator.baseUrl(), "park-first", null), 2, "Usage:");
            assertThat(simulator.requests.size()).isZero();
        }
    }

    @Test
    void cliReportsRejectedSignatureAndOtherFailures() throws Exception {
        try (var simulator = new ParkingSimulator(false)) {
            var rejection = cli(simulator.baseUrl(), "park-first", "incorrect-secret");
            assertCliFailure(rejection, 3, "rejected request authorization");
            assertThat(rejection.stderr()).doesNotContain(simulator.requests.remove().header("X-Ca-Signature"));
            assertCliFailure(cli(simulator.baseUrl(), "unknown-park", SECRET_KEY), 1, "request failed");
            assertCliFailure(cli(simulator.baseUrl(), "invalid-response", SECRET_KEY), 1, "Invalid Artemis parking response");
            assertThat(simulator.requests.size()).isEqualTo(2);
        }
    }

    @Test
    void cliReportsUnknownOutcomeWithoutReplay() throws Exception {
        try (var simulator = new ParkingSimulator(true)) {
            assertCliFailure(cli(simulator.baseUrl(), "park-first", SECRET_KEY), 4, "outcome unknown");
            assertThat(simulator.requests.size()).isEqualTo(1);
        }
    }

    private static CliResult cli(String gateway, String parkingId, String secret) throws Exception {
        var javaExecutable = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        var command = new java.util.ArrayList<>(java.util.List.of(javaExecutable, "-cp",
                System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")),
                ArtemisParkingCli.class.getName(), DEFINITION.toAbsolutePath().normalize().toString(), gateway));
        if (parkingId != null) {
            // Windows process arguments need an escaped embedded quote.
            command.add(java.io.File.separatorChar == '\\' ? parkingId.replace("\"", "\\\"") : parkingId);
        }
        var builder = new ProcessBuilder(command);
        builder.environment().put("ARTEMIS_ACCESS_KEY", ACCESS_KEY);
        if (secret == null) {
            builder.environment().remove("ARTEMIS_SECRET_KEY");
        } else {
            builder.environment().put("ARTEMIS_SECRET_KEY", secret);
        }
        var process = builder.start();
        try {
            assertThat(process.waitFor(120, TimeUnit.SECONDS)).as("parking CLI finished").isTrue();
            return new CliResult(process.exitValue(), new String(process.getInputStream().readAllBytes(), UTF_8),
                    new String(process.getErrorStream().readAllBytes(), UTF_8));
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    private static void assertCliParking(CliResult result, String parkingId, int count) {
        assertThat(result.exitCode()).as("stderr: %s", result.stderr()).isZero();
        assertThat(result.stderr()).isEmpty();
        assertThat(RestrictedJsonPath.select(result.stdout(), "$.parkSyscode")).isEqualTo(JsonSelect.found(parkingId));
        var available = (JsonSelect.Found) RestrictedJsonPath.select(result.stdout(), "$.leftPlace");
        assertThat(((Number) available.value()).intValue()).isEqualTo(count);
    }

    private static void assertCliFailure(CliResult result, int code, String diagnostic) {
        assertThat(result.exitCode()).as("stderr: %s", result.stderr()).isEqualTo(code);
        assertThat(result.stdout()).isEmpty();
        assertThat(result.stderr()).contains(diagnostic)
                .doesNotContain(ACCESS_KEY, SECRET_KEY, "incorrect-secret", "POST\n*/*");
    }

    private record CliResult(int exitCode, String stdout, String stderr) {}

    private static ExecutionResult execute(Phase0ApiClient client, String baseUrl, String parkingId) throws Exception {
        if (baseUrl.isBlank()) {
            throw new IllegalArgumentException("Artemis gateway URL is required");
        }
        byte[] json = JsonBytes.utf8(new DataValue.ObjectValue(
                Map.of("parkSyscode", new DataValue.StringValue(parkingId))));
        var input = Map.<String, DataValue>of("baseUrl", new DataValue.StringValue(baseUrl),
                "bodyJson", new DataValue.StringValue(new String(json, UTF_8)));
        var command = new ExecuteCommand(API, "business", input, Optional.empty(),
                new ExecuteOptions(Duration.ofSeconds(10), false, Map.of()));
        return client.execute(command).result().toCompletableFuture().get(12, TimeUnit.SECONDS);
    }

    private static void assertParkingResult(ExecutionResult result, String parkingId, int remaining) {
        assertThat(result.outcome()).isEqualTo(StepOutcomeType.SUCCESS);
        var json = responseBody(result);
        assertThat(RestrictedJsonPath.select(json, "$.data[0].parkSyscode")).isEqualTo(JsonSelect.found(parkingId));
        var leftPlace = (JsonSelect.Found) RestrictedJsonPath.select(json, "$.data[0].leftPlace");
        assertThat(((Number) leftPlace.value()).intValue()).isEqualTo(remaining);
    }

    private static String responseBody(ExecutionResult result) {
        return new String(((ResponseBody.BytesBody) result.body()).bytes(), UTF_8);
    }

    private static final class ParkingSimulator implements AutoCloseable {
        private final HttpClient http = HttpClient.newHttpClient();
        private final HttpServer server;
        private final Duration requestTimeout;
        private final CountDownLatch release = new CountDownLatch(1);
        private final LinkedBlockingQueue<ArtemisHostSimulatorTest.Capture> requests = new LinkedBlockingQueue<>();

        ParkingSimulator(boolean holdResponse) throws IOException {
            requestTimeout = Duration.ofSeconds(holdResponse ? 3 : 8);
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext(PARKING_PATH, exchange -> {
                try (exchange) {
                    var request = new ArtemisHostSimulatorTest.Capture(exchange.getRequestMethod(),
                            exchange.getRequestURI().getRawPath(), exchange.getRequestURI().getRawQuery(),
                            new String(exchange.getRequestBody().readAllBytes(), UTF_8),
                            Map.copyOf(exchange.getRequestHeaders()));
                    requests.add(request);
                    String mismatch = ArtemisHostSimulatorTest.mismatch(request);
                    if (mismatch != null || request.header("Content-MD5") == null) {
                        byte[] error = (mismatch == null ? "body digest missing" : mismatch).getBytes(UTF_8);
                        exchange.sendResponseHeaders(401, error.length);
                        exchange.getResponseBody().write(error);
                        return;
                    }
                    if (holdResponse) {
                        release.await(10, TimeUnit.SECONDS);
                        return;
                    }
                    var id = RestrictedJsonPath.select(request.body(), "$.parkSyscode");
                    String response = switch (id) {
                        case JsonSelect.Found(var value) when "park-first".equals(value) ->
                                "{\"code\":\"0\",\"data\":[{\"parkSyscode\":\"park-first\",\"leftPlace\":17}]}";
                        case JsonSelect.Found(var value) when ESCAPED_PARKING_ID.equals(value) ->
                                "{\"code\":\"0\",\"data\":[{\"parkSyscode\":\"park-\\\"second\",\"leftPlace\":8}]}";
                        case JsonSelect.Found(var value) when "invalid-response".equals(value) -> "{";
                        default -> null;
                    };
                    if (response == null) {
                        exchange.sendResponseHeaders(400, -1);
                        return;
                    }
                    byte[] bytes = response.getBytes(UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, bytes.length);
                    exchange.getResponseBody().write(bytes);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            server.start();
        }

        String baseUrl() {
            return "http://127.0.0.1:" + server.getAddress().getPort();
        }

        Phase0ApiClient client(String secret) throws IOException {
            if (secret == null || secret.isBlank()) {
                throw new IllegalArgumentException("Artemis credentials are required");
            }
            var client = new Phase0ApiClient((request, context) -> {
                var outbound = HttpRequest.newBuilder(request.uri()).timeout(requestTimeout)
                        .method(request.method(), HttpRequest.BodyPublishers.ofByteArray(request.body().orElseThrow()));
                request.headers().forEach((name, values) -> values.forEach(value -> outbound.header(name, value)));
                try {
                    var response = http.send(outbound.build(), HttpResponse.BodyHandlers.ofByteArray());
                    return new RawHttpResponse(response.statusCode(), response.headers().map(),
                            new ResponseBody.BytesBody(response.body(), response.headers().firstValue("Content-Type")), true);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (IOException e) {
                    return new RawHttpResponse(0, Map.of(), new ResponseBody.EmptyBody(), false);
                }
                return new RawHttpResponse(0, Map.of(), new ResponseBody.EmptyBody(), false);
            });
            client.secrets().put(ACCESS_KEY_REF, ACCESS_KEY);
            client.secrets().put(SECRET_KEY_REF, secret);
            client.loadPublished(Files.readString(DEFINITION));
            return client;
        }

        @Override
        public void close() {
            release.countDown();
            server.stop(0);
            http.close();
        }
    }
}
