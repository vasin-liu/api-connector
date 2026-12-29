package com.suntek.apiconnector.web;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OperationExecutorTest {
    @Test
    void interruptCancelsOutstandingExchangeBeforeDeadline() throws Exception {
        var env = new org.springframework.core.env.StandardEnvironment();
        env.getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource("fixture",
                java.util.Map.of("fixture.ak","local-test-key")));
        var profile = new WebApplication().catalog(new com.fasterxml.jackson.databind.ObjectMapper())
                .instances().get("BAIDU_MAP").profile();
        try (var server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             var engine = new OperationExecutor(URI.create("http://127.0.0.1:" + server.getLocalPort()),
                     Duration.ofSeconds(30), new AuthBinding(profile, env, "fixture.", "test"))) {
            engine.publish("/baidu-map-suggestion.yaml");
            server.setSoTimeout(5000);
            var result = new CompletableFuture<Exception>();
            var caller = Thread.startVirtualThread(() -> {
                try {
                    engine.execute("baidu-map.suggestion", java.util.Map.of("query","广州","region","广东"));
                    result.complete(null);
                } catch (Exception failure) {
                    result.complete(failure);
                }
            });
            try (var socket = server.accept()) {
                socket.setSoTimeout(5000);
                var reader = socket.getInputStream();
                var lines = new java.io.BufferedReader(new java.io.InputStreamReader(reader));
                assertTrue(lines.readLine().startsWith("GET /place/v2/suggestion?"));
                while (!lines.readLine().isEmpty()) {
                    // Consume request headers before interrupting the host.
                }
                caller.interrupt();
                assertInstanceOf(InterruptedException.class, result.get(5, TimeUnit.SECONDS));
                assertEquals(-1, lines.read());
            } finally {
                caller.interrupt();
            }
        }
    }
}
