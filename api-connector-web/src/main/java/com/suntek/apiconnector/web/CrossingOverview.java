package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.web.servlet.function.ServerRequest;

import java.util.List;
import java.util.Map;

record CrossingOverview(boolean post, Shape shape, String pointer, boolean crossIdFallback) {
    enum Shape { OBJECT, LIST, COUNT, PAGE, EVENT_STAT, EVENT_TOP, EVENT_PAGE }

    boolean event() {
        return shape == Shape.EVENT_STAT || shape == Shape.EVENT_TOP || shape == Shape.EVENT_PAGE;
    }

    void bind(ServerRequest request, List<OperationRegistry.Parameter> params, RequestInputs inputs, ObjectMapper json) {
        var payload = json.createObjectNode();
        for (var p : params) {
            String value = request.servletRequest().getParameter(p.name());
            if (event() && (value == null || value.isBlank())) value = p.query().defaultValue();
            if (crossIdFallback && p.name().equals("crossingId") && (value == null || value.isEmpty()))
                value = request.servletRequest().getParameter("crossId");
            if (value == null || value.isEmpty()) {
                if (!p.query().optional()) throw new IllegalArgumentException();
                continue;
            }
            if (p.query().integer()) value = Integer.toString(Integer.parseInt(value));
            if (post) payload.put(p.variable(), value);
            else inputs.values().put(p.variable(), value);
        }
        if (post) inputs.objects().put("payload",payload);
    }

    JsonNode read(JsonNode upstream, JsonNode projection, Map<String,String> values, ObjectMapper json) {
        var data = upstream.at(pointer);
        if (data.isMissingNode() || data.isNull()) throw new IllegalArgumentException("Missing Data");
        if (shape == Shape.COUNT) return json.getNodeFactory().textNode(text(data));
        if (shape == Shape.OBJECT) return project(data,projection,json);
        if (!data.isArray()) throw new IllegalArgumentException("Expected an array");
        var rows = json.createArrayNode();
        data.forEach(item -> rows.add(project(item,projection,json)));
        if (shape == Shape.LIST) return rows;
        var page = json.createObjectNode().put("total",number(upstream,"Total","0"))
                .put("size",number(upstream,"PageSize",values.get("pageSize")))
                .put("pages",number(upstream,"PageNum",values.get("pageNo")))
                .put("current",number(upstream,"Pages",values.get("pageNo")));
        page.set("records", rows);
        return page;
    }

    private static long number(JsonNode root, String name, String fallback) {
        String raw = root.path(name).asText("");
        return Long.parseLong(raw.isEmpty() ? fallback : raw);
    }

    private static String text(JsonNode node) {
        return node.isContainerNode() ? node.toString() : node.asText();
    }

    private static JsonNode project(JsonNode item, JsonNode projection, ObjectMapper json) {
        if (!item.isObject()) throw new IllegalArgumentException("Expected an object");
        var out = json.createObjectNode();
        projection.fieldNames().forEachRemaining(name -> {
            var child = item.get(name);
            if (child == null) child = item.get(Character.toUpperCase(name.charAt(0)) + name.substring(1));
            if (child == null || child.isNull()) return;
            switch (name) {
                case "laneList" -> {
                    if (!child.isArray()) throw new IllegalArgumentException("Invalid lane list");
                    out.set(name,child);
                }
                case "count" -> {
                    if (projection.has("eventType")) out.put(name,Integer.parseInt(child.asText()));
                    else out.put(name,text(child));
                }
                default -> out.put(name,text(child));
            }
        });
        return out;
    }
}
