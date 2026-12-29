package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Map;

/** DCP uses server-owned dataset identifiers and request-based pagination. */
record DatasetPage(String appName, String businessId, boolean parking, boolean includePageInData, Map<String, Filter> filters) {
    enum Type { String, LocalDate, LocalDateTime }
    record Filter(String wire, Type type) {}

    DatasetPage {
        if (appName.isBlank() || businessId.isBlank()) throw new IllegalArgumentException("Missing dataset");
        filters = Map.copyOf(filters);
    }

    private long number(JsonNode input, String name, int fallback) {
        if (!input.has(name)) return fallback;
        String text = input.get(name).asText();
        if (!parking) return Integer.parseInt(text);
        long n = Long.parseLong(text);
        return n > 0 ? n : fallback;
    }

    ObjectNode request(JsonNode input, ObjectMapper json) {
        var body = json.createObjectNode().put("appName", appName).put("businessID", businessId);
        if (parking) {
            body.put("page", Long.toString(number(input,"current",1)));
            body.put("pageSize", Long.toString(number(input,"size",10)));
        } else {
            body.put("page", number(input,"page",1));
            body.put("pageSize", number(input,"pageSize",1000));
        }
        JsonNode source = parking ? input : input.path("data");
        if (!source.isMissingNode() && !source.isNull() && !filters.isEmpty()) {
            if (!source.isObject()) throw new IllegalArgumentException("Invalid filters");
            var data = body.putObject("data");
            if (includePageInData) {
                data.put("current",body.path("page").asLong());
                data.put("size",body.path("pageSize").asLong());
            }
            filters.forEach((name, field) -> {
                if (!source.hasNonNull(name)) return;
                var value = source.get(name);
                if (!value.isTextual()) throw new IllegalArgumentException("Invalid filter");
                String text = value.textValue();
                try {
                    switch (field.type()) {
                        case LocalDate -> LocalDate.parse(text);
                        case LocalDateTime -> LocalDateTime.parse(text.replace(' ', 'T'));
                        case String -> { }
                    }
                } catch (DateTimeParseException e) {
                    throw new IllegalArgumentException("Invalid date filter");
                }
                data.put(field.wire(), text);
            });
        }
        return body;
    }

    ObjectNode response(JsonNode input, JsonNode upstream, JsonNode rows, ObjectMapper json) {
        if (!rows.isArray()) throw new IllegalArgumentException("Invalid records");
        var page = json.createObjectNode().put("current",input.path("page").asLong())
                .put("size",input.path("pageSize").asLong()).put("pages",0)
                .put("total",Long.parseLong(upstream.path("countTotal").asText()));
        page.set("records", rows);
        return page;
    }
}
