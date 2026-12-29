package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

final class PublicLog implements AutoCloseable {
    private static final System.Logger LOGGER = System.getLogger(PublicLog.class.getName());
    private final AtomicLong failures = new AtomicLong();
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(3,3,0,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(128),Thread.ofPlatform().name("public-log-",0).factory());
    private final OperationExecutor executor;

    PublicLog(OperationExecutor executor) {
        this.executor = executor;
    }

    boolean submit(ObjectMapper json,JsonNode input) {
        if (input.path("userCode").asText("").isBlank() || input.path("reqDesc").asText("").isBlank()) return false;
        var body = json.createObjectNode().put("OpCode","200".equals(input.path("resultCode").asText()) ? 0 : 1);
        Map.of("UserCode","userCode","FuncId","reqModule","FuncDesc","reqDesc","OpDesc","reqUrl",
                "IpAddress","userIp","OpType","reqDesc","Models","models","ExtraDetail","respResult")
                .forEach((target,source) -> {
                    if (input.hasNonNull(source)) body.set(target,input.get(source));
                });
        workers.execute(() -> {
            try {
                var result = json.readTree(executor.execute("publiclog.submit",Map.of(),Set.of(),Map.of("payload",body)));
                if (PublicPassword.response(json,result).booleanValue()) return;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (Exception failure) {
                // Never log the request, response or vendor exception.
            }
            LOGGER.log(System.Logger.Level.WARNING,"Operation log delivery failed, total {0}",failures.incrementAndGet());
        });
        return true;
    }

    @Override public void close() {
        workers.close();
    }
}
