package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.List;

final class ViewReads {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);

    static void bind(OperationRegistry.Operation op, RequestInputs inputs) {
        if ("viewdetail.person".equals(op.id())) return;
        var body = (ObjectNode)inputs.objects().get("payload");
        if ("viewreads.archive".equals(op.id())) {
            if (!body.has("searchTag")) body.put("searchTag",false);
            for (String key : List.of("enginePersonIdList","personIdList","dbIdList"))
                for (var id : body.path(key))
                    if (!id.isTextual() && !id.isIntegralNumber()) throw new IllegalArgumentException();
        } else {
            for (String key : List.of("algorithmVersion","pageNum","pageSize"))
                if (!body.has(key)) body.put(key,0);
            for (String key : List.of("beginTime","endTime")) {
                if (!body.has(key)) continue;
                try {
                    LocalDateTime.parse(body.path(key).asText(),TIME);
                } catch (DateTimeParseException invalid) {
                    throw new IllegalArgumentException("Invalid archive time");
                }
            }
        }
    }

    static void defaults(OperationRegistry.Operation op, JsonNode data) {
        if ("viewdetail.person".equals(op.id())) {
            if (!(data instanceof ObjectNode object) || object.isEmpty()) throw new IllegalArgumentException();
            aliases(object,op.projection());
            return;
        }
        if ("viewreads.count".equals(op.id())) {
            if (!data.isIntegralNumber() || !data.canConvertToInt() || data.intValue()<0)
                throw new IllegalArgumentException();
            return;
        }
        if (!data.isArray()) throw new IllegalArgumentException();
        for (var entry : data) {
            if (!(entry instanceof ObjectNode row)) throw new IllegalArgumentException();
            op.projection().get(0).fields().forEachRemaining(field -> {
                if ("$integer".equals(field.getValue().asText()) && !row.has(field.getKey()))
                    row.put(field.getKey(),0);
            });
        }
    }

    private static void aliases(JsonNode value, JsonNode schema) {
        if (value.isArray() && schema.isArray()) {
            for (var row : value) aliases(row,schema.get(0));
        } else if (value instanceof ObjectNode object && schema.isObject()) {
            schema.fields().forEachRemaining(field -> {
                String key = field.getKey();
                String source = key.equals("imageId") ? "ImageID" : Character.toUpperCase(key.charAt(0))+key.substring(1);
                if (object.has(source)) object.set(key,object.remove(source));
                if (object.hasNonNull(key)) aliases(object.path(key),field.getValue());
            });
        } else if (value instanceof ObjectNode object && "$object".equals(schema.asText())) {
            object.removeAll();
        } else if (schema.isBoolean() && value.isContainerNode()) {
            throw new IllegalArgumentException();
        }
    }
}
