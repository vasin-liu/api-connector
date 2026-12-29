package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;

import static com.suntek.apiconnector.web.CrossingOverview.Shape;

/** Traffic event endpoints use different DTOs from the overview of the same upstream data. */
record CrossingEvents(String code, String message, JsonNode data) {
    static CrossingEvents read(JsonNode body, Shape shape, JsonNode projection, ObjectMapper json) {
        if (body == null || !body.isObject()) throw new IllegalArgumentException("Missing event response");
        String code = body.path("StatusCode").asText("");
        if (!code.matches("-?[0-9]+")) throw new IllegalArgumentException("Missing event status");
        String message = body.path("OpDesc").asText("");
        boolean success = code.equals("200");
        if (success && (message.isEmpty() || shape == Shape.EVENT_PAGE)) message = "处理成功";
        var data = body.path("Data");
        if (!success && (shape == Shape.EVENT_PAGE || data.isMissingNode() || data.isNull()))
            return new CrossingEvents(code, message, null);
        if (shape == Shape.EVENT_STAT)
            return new CrossingEvents(code, message, project(data, projection, json));
        var rows = rows(data, projection, json);
        if (shape == Shape.EVENT_TOP) return new CrossingEvents(code, message, rows);
        var page = json.createObjectNode().put("pages", 0);
        page.set("records", rows);
        if (rows.isEmpty()) page.put("current", 1).put("size", 10).put("total", 0);
        else page.put("current", number(body,"PageNum")).put("size", number(body,"PageSize"))
                .put("total", number(body,"Total"));
        return new CrossingEvents(code, message, page);
    }

    private static long number(JsonNode body, String name) {
        return Long.parseLong(body.path(name).asText(""));
    }

    private static ArrayNode rows(JsonNode data, JsonNode projection, ObjectMapper json) {
        if (!data.isArray()) throw new IllegalArgumentException("Expected event list");
        var result = json.createArrayNode();
        for (var row : data) result.add(project(row, projection, json));
        return result;
    }

    private static JsonNode project(JsonNode row, JsonNode projection, ObjectMapper json) {
        if (!row.isObject()) throw new IllegalArgumentException("Expected event object");
        var result = json.createObjectNode();
        projection.fieldNames().forEachRemaining(field -> {
            String source = field.equals("crossingCode") ? "CrossingId"
                    : Character.toUpperCase(field.charAt(0)) + field.substring(1);
            JsonNode value = row.has(source) ? row.path(source) : row.path(field);
            if (value.isMissingNode() || value.isNull()) return;
            switch (field) {
                case "count", "total" -> result.put(field, Integer.parseInt(value.asText()));
                case "rate", "allFlowRate" -> result.put(field, new java.math.BigDecimal(value.asText()));
                case "crossingEventVoList" -> result.set(field, rows(value, projection.path(field).get(0), json));
                default -> result.put(field, value.asText());
            }
        });
        return result;
    }
}
