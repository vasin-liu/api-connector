package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;

import java.net.URI;

enum SubscriptionWrite {
    SUBSCRIBE("eventSubscriptionByEventTypes"), UNSUBSCRIBE("eventUnSubscriptionByEventTypes");

    private final String action;

    SubscriptionWrite(String action) {
        this.action = action;
    }

    boolean valid(OperationRegistry.Operation op, JsonNode root, JsonNode request) {
        return op.path().equals("/hikvision/eventService/" + action)
                && ("/artemis/api/eventService/v1/" + action).equals(root.at("/variables/uriPath/value").asText())
                && "UNSAFE".equals(request.at("/replay/replayability").asText())
                && root.at("/limits/maxAuthAttempts").asInt(-1) == 0
                && op.parameters().size() == 1 && op.parameters().getFirst().source() == OperationRegistry.Source.BODY
                && "bodyJson".equals(op.parameters().getFirst().variable())
                && op.inputProjection() != null && op.inputProjection().path("eventTypes").isArray()
                && op.inputProjection().size() == (this == SUBSCRIBE ? 4 : 1);
    }

    static void validateDestination(String value) {
        try {
            URI uri = URI.create(value == null ? "" : value);
            if (uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawFragment() != null
                    || !("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme())))
                throw new IllegalArgumentException();
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("Invalid event destination");
        }
    }

    void validate(JsonNode body, String destination) {
        var types = body.path("eventTypes");
        if (!types.isArray() || types.isEmpty()) throw new IllegalArgumentException();
        for (var type : types) {
            if (!type.isIntegralNumber() || !type.canConvertToInt()) throw new IllegalArgumentException();
        }
        if (this == SUBSCRIBE) {
            if (!destination.equals(body.path("eventDest").textValue())) throw new IllegalArgumentException();
            bounded(body.path("subType"), 2);
            for (var level : body.path("eventLvl")) bounded(level, 3);
        }
    }

    private static void bounded(JsonNode value, int max) {
        if (!value.isIntegralNumber() || !value.canConvertToInt() || value.intValue() < 0 || value.intValue() > max)
            throw new IllegalArgumentException();
    }

    static boolean accepted(JsonNode upstream) {
        var code = upstream.path("code");
        if (!(code.isTextual() || code.isIntegralNumber()) || code.asText().isBlank())
            throw new IllegalArgumentException("Missing subscription outcome");
        return "0".equals(code.asText());
    }
}
