package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.*;
import java.time.format.*;
import java.util.*;

enum EventRequest {
    LIST("listEvent","list"), PAGE("page","pageList"), COMPLETE("complete","complete");

    private final String route, endpoint;
    EventRequest(String route,String endpoint) { this.route = route; this.endpoint = endpoint; }

    boolean valid(OperationRegistry.Operation op, JsonNode root) {
        return ("/shuyun/event/"+route).equals(op.path())
                && ("/sznszhddpt/rest/event/"+endpoint).equals(root.at("/variables/uriPath/value").asText())
                && op.inputProjection() != null && "payload".equals(op.parameters().getFirst().variable())
                && (this == COMPLETE ? "SHUYUN_WRITE" : "SHUYUN_READ").equals(op.instance());
    }

    private static long number(ObjectNode node,String field,long fallback) {
        if (!node.hasNonNull(field)) return fallback;
        long value = Long.parseLong(node.get(field).asText());
        return value > 0 ? value : fallback;
    }

    void prepare(RequestInputs inputs,ObjectMapper json) {
        var filter = (ObjectNode)inputs.objects().get("payload");
        for (var entry : filter.properties()) {
            String key = entry.getKey();
            var value = entry.getValue();
            if (value.isArray() && this == COMPLETE && Set.of("fileIds","imageIds","loginNames").contains(key)) {
                for (var item : value) if (!item.isTextual()) throw new IllegalArgumentException();
            } else if (value.isContainerNode()) throw new IllegalArgumentException();
            else if (Set.of("verified","eventTypeIncludeSub","isEmergencyEvent").contains(key)) {
                if (!Set.of("true","false").contains(value.asText())) throw new IllegalArgumentException();
                filter.put(key,Boolean.parseBoolean(value.asText()));
            } else if (key.equals("state")) filter.put(key,Integer.parseInt(value.asText()));
            else if (key.endsWith("TimeStart") || key.endsWith("TimeEnd")) {
                try {
                    LocalDateTime.parse(value.asText(),DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
                            .withResolverStyle(ResolverStyle.STRICT));
                } catch (DateTimeException invalid) {
                    throw new IllegalArgumentException("Invalid event date");
                }
            }
        }
        if (this == COMPLETE) return;
        long current = number(filter,"current",1), size = number(filter,"size",10);
        filter.put("current",current).put("size",size);
        if (this == PAGE) {
            var page = json.createObjectNode().put("pageNum",current).put("pageSize",size);
            page.set("condition",filter);
            inputs.objects().put("payload",page);
        }
    }

    static JsonNode page(JsonNode response,RequestInputs inputs,ObjectMapper json) {
        if (!Set.of("0","200").contains(response.path("code").asText())) return response;
        var nested = response.path("data");
        if (nested.hasNonNull("code") && !Set.of("0","200").contains(nested.path("code").asText())) return nested;
        var rows = nested.path("data");
        var total = nested.path("total");
        if (!rows.isArray() || !total.isIntegralNumber() || total.longValue() < 0)
            throw new IllegalArgumentException("Missing page");
        var payload = inputs.objects().get("payload");
        var result = json.createObjectNode().put("code","200").put("message","处理成功");
        var data = result.putObject("data").put("total",total.longValue()).put("pages",0)
                .put("current",payload.path("pageNum").longValue()).put("size",payload.path("pageSize").longValue());
        data.set("records",rows);
        return result;
    }
}
