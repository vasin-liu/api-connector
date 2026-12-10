package com.suntek.apiconnector.runtime.example;

import com.suntek.apiconnector.core.api.ExecuteCommand;
import com.suntek.apiconnector.core.api.ExecuteOptions;
import com.suntek.apiconnector.core.api.ExecutionResult;
import com.suntek.apiconnector.core.flow.StepOutcomeType;
import com.suntek.apiconnector.core.http.ResponseBody;
import com.suntek.apiconnector.core.jsonpath.RestrictedJsonPath;
import com.suntek.apiconnector.core.jsonpath.RestrictedJsonPath.JsonSelect;
import com.suntek.apiconnector.core.value.DataValue;
import com.suntek.apiconnector.runtime.client.Phase0ApiClient;
import com.suntek.apiconnector.runtime.pipeline.JsonBytes;
import com.suntek.apiconnector.transport.HttpTransport;
import com.suntek.apiconnector.transport.RawHttpResponse;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static java.nio.charset.StandardCharsets.UTF_8;

/** Standalone example for the published Artemis parking definition. */
public final class ArtemisParkingCli {
    private static final String API = "hikvision-artemis-parking";
    private static final String ACCESS_KEY_ENV = "ARTEMIS_ACCESS_KEY";
    private static final String SECRET_KEY_ENV = "ARTEMIS_SECRET_KEY";
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(8);

    private ArtemisParkingCli() {}

    public static void main(String[] args) {
        System.exit(run(args));
    }

    private static int run(String[] args) {
        String accessKey = System.getenv(ACCESS_KEY_ENV);
        String secretKey = System.getenv(SECRET_KEY_ENV);
        if (args.length != 3 || args[2].isBlank() || accessKey == null || accessKey.isBlank()
                || secretKey == null || secretKey.isBlank()) {
            return fail(2, "Usage: ArtemisParkingCli <definition.yaml> <gateway-url> <parkSyscode>; "
                    + "set ARTEMIS_ACCESS_KEY and ARTEMIS_SECRET_KEY");
        }

        String yaml;
        String gateway;
        try {
            gateway = gatewayUrl(args[1]);
            yaml = Files.readString(Path.of(args[0]));
        } catch (RuntimeException | IOException ex) {
            return fail(2, "Invalid gateway URL or unreadable parking definition");
        }

        try (var http = HttpClient.newBuilder().connectTimeout(REQUEST_TIMEOUT).build()) {
            var client = new Phase0ApiClient(transport(http));
            client.secrets().put("secret/" + API + "/access-key", accessKey);
            client.secrets().put("secret/" + API + "/secret-key", secretKey);
            try {
                if (!API.equals(client.loadPublished(yaml).definitionId())) {
                    return fail(2, "Expected the Artemis parking definition");
                }
            } catch (RuntimeException ex) {
                return fail(2, "Invalid Artemis parking definition");
            }

            var result = client.execute(command(gateway, args[2])).result().toCompletableFuture()
                    .get(12, TimeUnit.SECONDS);
            return report(result, args[2]);
        } catch (TimeoutException ex) {
            return fail(4, "Artemis parking outcome unknown");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return fail(1, "Artemis parking execution interrupted");
        } catch (RuntimeException | ExecutionException ex) {
            return fail(1, "Artemis parking execution failed");
        }
    }

    private static String gatewayUrl(String raw) {
        URI uri = URI.create(raw);
        if ((!"http".equalsIgnoreCase(uri.getScheme()) && !"https".equalsIgnoreCase(uri.getScheme()))
                || uri.getHost() == null || uri.getUserInfo() != null || uri.getRawQuery() != null
                || uri.getRawFragment() != null) {
            throw new IllegalArgumentException("Invalid HTTP gateway");
        }
        return uri.toString().replaceFirst("/+$", "");
    }

    private static ExecuteCommand command(String gateway, String parkingId) {
        var body = new DataValue.ObjectValue(Map.of("parkSyscode", new DataValue.StringValue(parkingId)));
        var input = Map.<String, DataValue>of("baseUrl", new DataValue.StringValue(gateway),
                "bodyJson", new DataValue.StringValue(new String(JsonBytes.utf8(body), UTF_8)));
        return new ExecuteCommand(API, "business", input, Optional.empty(),
                new ExecuteOptions(Duration.ofSeconds(10), false, Map.of()));
    }

    private static HttpTransport transport(HttpClient http) {
        return (request, context) -> {
            var outbound = HttpRequest.newBuilder(request.uri())
                    .timeout(Duration.ofMillis(Math.min(REQUEST_TIMEOUT.toMillis(), context.timeoutMillis())))
                    .method(request.method(), HttpRequest.BodyPublishers.ofByteArray(request.body().orElseThrow()));
            request.headers().forEach((name, values) -> values.forEach(value -> outbound.header(name, value)));
            try {
                var response = http.send(outbound.build(), HttpResponse.BodyHandlers.ofByteArray());
                return new RawHttpResponse(response.statusCode(), response.headers().map(),
                        new ResponseBody.BytesBody(response.body(), response.headers().firstValue("Content-Type")), true);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            } catch (IOException ex) {
                return new RawHttpResponse(0, Map.of(), new ResponseBody.EmptyBody(), false);
            }
            return new RawHttpResponse(0, Map.of(), new ResponseBody.EmptyBody(), false);
        };
    }

    private static int report(ExecutionResult result, String parkingId) {
        if (result.outcome() == StepOutcomeType.UNKNOWN_OUTCOME || result.outcome() == StepOutcomeType.TIMEOUT) {
            return fail(4, "Artemis parking outcome unknown");
        }
        if (result.httpStatus().filter(status -> status == 401 || status == 403).isPresent()) {
            return fail(3, "Artemis gateway rejected request authorization");
        }
        if (result.outcome() != StepOutcomeType.SUCCESS || !(result.body() instanceof ResponseBody.BytesBody body)) {
            return fail(1, "Artemis parking request failed");
        }
        String json = new String(body.bytes(), UTF_8);
        if (!JsonSelect.found("0").equals(RestrictedJsonPath.select(json, "$.code"))
                || !JsonSelect.found(parkingId).equals(RestrictedJsonPath.select(json, "$.data[0].parkSyscode"))
                || !(RestrictedJsonPath.select(json, "$.data[0].leftPlace") instanceof JsonSelect.Found(Number count))) {
            return fail(1, "Invalid Artemis parking response");
        }
        var output = new DataValue.ObjectValue(Map.of("parkSyscode", new DataValue.StringValue(parkingId),
                "leftPlace", new DataValue.NumberValue(count)));
        System.out.println(new String(JsonBytes.utf8(output), UTF_8));
        return 0;
    }

    private static int fail(int exitCode, String message) {
        System.err.println(message);
        return exitCode;
    }
}
