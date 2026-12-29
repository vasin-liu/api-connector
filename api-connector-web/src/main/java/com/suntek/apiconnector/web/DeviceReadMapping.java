package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;

/** Converts signed device queries to the legacy row and page shapes. */
enum DeviceReadMapping {
    PAGE, DEFAULTED_PAGE, RESOURCE_PAGE, RESOURCE_LIST, SCREENSHOT_URL;

    private static final Set<String> TYPES = Set.of("camera", "guideLed");
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter LOCAL = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss");

    private boolean typed() {
        return this == RESOURCE_PAGE || this == RESOURCE_LIST;
    }

    boolean valid(JsonNode schema) {
        if (this == SCREENSHOT_URL) return schema.isBoolean() && schema.booleanValue();
        if (!typed()) return schema.isArray() && schema.path(0).isObject();
        return schema.size() == TYPES.size() && TYPES.stream().allMatch(key ->
                schema.path(key).isArray() && schema.path(key).path(0).isObject());
    }

    boolean accepts(JsonNode request) {
        return !typed() || TYPES.contains(request.path("resourceType").asText());
    }

    JsonNode map(ObjectMapper json, JsonNode request, JsonNode data, JsonNode schema) {
        if (this == SCREENSHOT_URL) return json.getNodeFactory().textNode(ScreenshotUrl.decode(data));
        if (typed()) schema = schema.path(request.path("resourceType").asText());
        var rows = OperationRegistry.project(json, data.path("list"), schema, true);
        for (var row : rows) {
            if (!(row instanceof ObjectNode object)) throw new IllegalArgumentException("Expected device row");
            if (typed()) for (String key : List.of("createTime","updateTime"))
                if (object.hasNonNull(key)) object.put(key, localTime(object.get(key)));
        }
        if (this == RESOURCE_LIST) return rows;
        int total = number(data,"total",0);
        int size = number(data,"pageSize",10);
        int current = number(data,"pageNo",1);
        if (total < 0 || size < 1 || current < 1) throw new IllegalArgumentException("Invalid device page");
        return json.createObjectNode().put("total",total).put("current",current).put("size",size)
                .put("pages",Math.ceilDiv(total,size)).set("records",rows);
    }

    private int number(JsonNode data, String key, int fallback) {
        if (this == DEFAULTED_PAGE && !data.hasNonNull(key)) return fallback;
        return Integer.parseInt(data.path(key).asText());
    }

    private static String localTime(JsonNode value) {
        try {
            if (value.isIntegralNumber()) return LOCAL.format(Instant.ofEpochMilli(value.longValue()).atZone(SHANGHAI));
            String time = value.asText();
            if (time.length() == 19) return LOCAL.format(LocalDateTime.parse(time.replace('T',' '),LOCAL));
            return LOCAL.format(OffsetDateTime.parse(time).atZoneSameInstant(SHANGHAI));
        } catch (DateTimeException invalid) {
            throw new IllegalArgumentException("Invalid device timestamp");
        }
    }
}
