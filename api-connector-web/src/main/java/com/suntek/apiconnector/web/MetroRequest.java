package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

record MetroRequest(String passId, String path) {
    private static final java.security.SecureRandom RANDOM = new java.security.SecureRandom();
    private static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    void bind(RequestInputs inputs,Clock clock) {
        var now = ZonedDateTime.now(clock.withZone(ZoneId.of("Asia/Shanghai")));
        var values = inputs.values();
        if (values.getOrDefault("startTime","").isBlank()) values.put("startTime",FORMAT.format(now.minusMinutes(40)));
        if (values.getOrDefault("endTime","").isBlank()) values.put("endTime",FORMAT.format(now.minusMinutes(30)));
        values.put("passId",passId);
        values.put("metroPath",path);
        values.put("nonce",Long.toString(RANDOM.nextLong(1000000000000000L,10000000000000000L)));
        inputs.raw().addAll(Set.of("passId","metroPath","nonce"));
    }

    static boolean valid(OperationRegistry.Operation op,AuthProfile.Signature signature,JsonNode root,JsonNode request) {
        var headers = request.path("headers");
        return op.method().equals("GET") && op.path().equals("/qyh/metro/inOutRecord")
                && request.path("method").asText().equals("GET") && !request.has("body")
                && request.path("url").asText().equals("{execution.baseUrl}{execution.metroPath}")
                && request.at("/replay/maxAttempts").asInt() == 1 && !request.at("/replay/allowAutomaticReplay").asBoolean(true)
                && headers.size() == signature.bindings().size()+1
                && headers.path("X-Internal-Call").asText().equals("{execution.callId}")
                && signature.bindings().entrySet().stream().allMatch(e -> e.getValue().equals(headers.path(e.getKey()).asText()))
                && signature.checks().entrySet().stream().allMatch(e -> e.getValue().equals(root.at(e.getKey()).asText()))
                && request.path("query").size() == 2
                && request.at("/query/start_time").asText().equals("{execution.startTime}")
                && request.at("/query/end_time").asText().equals("{execution.endTime}");
    }
}
