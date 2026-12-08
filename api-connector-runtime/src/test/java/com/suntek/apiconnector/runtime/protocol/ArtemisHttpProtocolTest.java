package com.suntek.apiconnector.runtime.protocol;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import com.suntek.apiconnector.core.api.ExecuteCommand;
import com.suntek.apiconnector.core.api.ExecuteOptions;
import com.suntek.apiconnector.core.api.ExecutionHandle;
import com.suntek.apiconnector.core.api.ExecutionResult;
import com.suntek.apiconnector.core.flow.StepOutcomeType;
import com.suntek.apiconnector.core.http.ResponseBody;
import com.suntek.apiconnector.runtime.client.Phase0ApiClient;
import com.suntek.apiconnector.runtime.time.ScriptedClock;
import com.suntek.apiconnector.runtime.time.ScriptedNonce;
import com.suntek.apiconnector.transport.RawHttpRequest;
import com.suntek.apiconnector.transport.RawHttpResponse;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

class ArtemisHttpProtocolTest {
    private static final String GET = "hikvision-artemis";
    private static final String POST = "hikvision-artemis-post";
    private static final byte[] BODY = "{\"pageNo\":1,\"pageSize\":20}".getBytes(UTF_8);
    private static final String POST_SIGNATURE = "3Cct0Tx+S72OvWBlot3ziFhqIoCmaqQM75kvVHUEI0U=";

    @Test
    void getAndPostReachTheServerWithExpectedBytes() throws Exception {
        try (var server = new Loopback(200)) {
            assertThat(await(server.client(GET).execute(command(GET))).outcome()).isEqualTo(StepOutcomeType.SUCCESS);
            assertWire(server.onlyRequest(), "GET", 1, "8vM5Z2n43HSpDRpHRbKJNQVgHbgWP9E+1ocZIzjhE0o=");
        }
        try (var server = new Loopback(200)) {
            assertThat(await(server.client(POST).execute(command(POST))).outcome()).isEqualTo(StepOutcomeType.SUCCESS);
            assertWire(server.onlyRequest(), "POST", 1, POST_SIGNATURE);
        }
    }

    @Test
    void explicitRetryRebuildsSignatureButPreservesPayload() throws Exception {
        try (var server = new Loopback(503, 200)) {
            assertThat(await(server.client(POST).execute(command(POST))).outcome()).isEqualTo(StepOutcomeType.SUCCESS);
            assertThat(server.requests).hasSize(2);
            assertWire(server.requests.get(0), "POST", 1, POST_SIGNATURE);
            assertWire(server.requests.get(1), "POST", 2, "E/91FfyK4t2MvNyRAS4C9S7yN1MsnQgbknFxA91kfxo=");
        }
    }

    @Test
    void timeoutAfterReceiptDoesNotReplayUnsafePost() throws Exception {
        try (var server = new Loopback()) {
            var result = await(server.client(POST, true).execute(command(POST)));
            assertThat(result.outcome()).isEqualTo(StepOutcomeType.UNKNOWN_OUTCOME);
            assertThat(result.httpStatus()).isEmpty();
            assertWire(server.onlyRequest(), "POST", 1, POST_SIGNATURE);
        }
    }

    @Test
    void cancellationAfterReceiptPreventsRetry() throws Exception {
        try (var server = new Loopback()) {
            var client = server.client(POST);
            var handle = client.execute(command(POST));
            assertThat(server.received.await(5, TimeUnit.SECONDS)).isTrue();
            client.cancel(handle.executionId());
            server.release.countDown();
            assertThat(await(handle).outcome()).isEqualTo(StepOutcomeType.CANCELLED);
            assertWire(server.onlyRequest(), "POST", 1, POST_SIGNATURE);
        }
    }

    private static void assertWire(Captured request, String method, int attempt, String signature) {
        assertThat(request.method()).isEqualTo(method);
        assertThat(request.uri().getRawPath()).isEqualTo("/artemis/api/demo");
        assertThat(request.uri().getRawQuery().split("&")).containsExactlyInAnyOrder("start=0", "size=20");
        var headers = request.headers();
        assertThat(headers.getFirst("X-Ca-Key")).isEqualTo("test-ak");
        assertThat(headers.getFirst("X-Ca-Nonce")).isEqualTo(Integer.toString(attempt));
        assertThat(headers.getFirst("X-Ca-Timestamp")).isEqualTo(Integer.toString(attempt * 1000));
        assertThat(headers.getFirst("X-Ca-Signature-Headers")).isEqualTo("X-Ca-Key,X-Ca-Nonce,X-Ca-Timestamp");
        assertThat(headers.getFirst("Accept")).isEqualTo("*/*");
        assertThat(signature.equals(headers.getFirst("X-Ca-Signature")))
                .as("Artemis %s attempt %s signature checkpoint", method, attempt).isTrue();
        if (method.equals("POST")) {
            assertThat(headers.getFirst("Content-Type")).isEqualTo("application/json;charset=UTF-8");
            assertThat(headers.getFirst("Content-MD5")).isEqualTo("jiion4rNY0nKP5xj4NxZ2w==");
            assertThat(request.body()).containsExactly(BODY);
        } else {
            assertThat(headers.getFirst("Content-Type")).isEqualTo("application/text;charset=UTF-8");
            assertThat(request.body()).isEmpty();
        }
    }

    private static ExecuteCommand command(String id) {
        return new ExecuteCommand(id, "business", Map.of(), Optional.empty(),
                new ExecuteOptions(Duration.ofSeconds(15), false, Map.of()));
    }

    private static ExecutionResult await(ExecutionHandle handle) throws Exception {
        return handle.result().toCompletableFuture().get(12, TimeUnit.SECONDS);
    }

    private record Captured(String method, URI uri, Headers headers, byte[] body) {}

    private static final class Loopback implements AutoCloseable {
        private final HttpServer server;
        private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
        private final List<Captured> requests = new CopyOnWriteArrayList<>();
        private final CountDownLatch received = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);
        private final Duration timeout;

        Loopback(int... statuses) throws IOException {
            timeout = Duration.ofSeconds(statuses.length == 0 ? 3 : 10);
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                try (exchange) {
                    var headers = new Headers();
                    headers.putAll(exchange.getRequestHeaders());
                    requests.add(new Captured(exchange.getRequestMethod(), exchange.getRequestURI(),
                            headers, exchange.getRequestBody().readAllBytes()));
                    received.countDown();
                    int index = requests.size() - 1;
                    if (statuses.length == 0) {
                        release.await(12, TimeUnit.SECONDS);
                        exchange.sendResponseHeaders(503, -1);
                    } else {
                        exchange.sendResponseHeaders(statuses[index], -1);
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            server.start();
        }

        Phase0ApiClient client(String id) {
            return client(id, false);
        }

        Phase0ApiClient client(String id, boolean unsafe) {
            var client = new Phase0ApiClient((request, context) -> send(request,
                    Duration.ofMillis(Math.min(context.timeoutMillis(), timeout.toMillis()))),
                    new ScriptedClock(1000L, 2000L, 3000L), new ScriptedNonce("1", "2", "3"));
            client.secrets().put("secret/" + id + "/access-key", "test-ak");
            client.secrets().put("secret/" + id + "/secret-key", "test-sk");
            String yaml = id.equals(GET) ? ProtocolDefinitions.hikvisionArtemis() : ProtocolDefinitions.hikvisionArtemisPost();
            if (unsafe) {
                yaml = yaml.replace("allowAutomaticReplay: true", "allowAutomaticReplay: false");
            }
            client.loadPublished(yaml.replace("https://hikvision.example",
                    "http://127.0.0.1:" + server.getAddress().getPort()));
            return client;
        }

        private RawHttpResponse send(RawHttpRequest request, Duration deadline) {
            var builder = HttpRequest.newBuilder(request.uri()).timeout(deadline)
                    .method(request.method(), request.body().map(HttpRequest.BodyPublishers::ofByteArray)
                            .orElseGet(HttpRequest.BodyPublishers::noBody));
            request.headers().forEach((name, values) -> values.forEach(value -> builder.header(name, value)));
            try {
                var response = http.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
                return new RawHttpResponse(response.statusCode(), response.headers().map(),
                        new ResponseBody.BytesBody(response.body(), response.headers().firstValue("Content-Type")), true);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IOException e) {
                return new RawHttpResponse(0, Map.of(), new ResponseBody.EmptyBody(), false);
            }
            return new RawHttpResponse(0, Map.of(), new ResponseBody.EmptyBody(), false);
        }

        Captured onlyRequest() {
            assertThat(requests.size()).isEqualTo(1);
            return requests.getFirst();
        }

        @Override
        public void close() {
            release.countDown();
            server.stop(0);
            http.close();
        }
    }
}
