package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.*;
import java.time.format.DateTimeFormatter;

final class DevicePage {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss");

    static void bind(RequestInputs inputs, ObjectMapper json) {
        var payload = inputs.objects().get("payload");
        if (payload == null || !payload.isObject()) throw new IllegalArgumentException();
        long current = payload.path("current").asLong();
        long size = payload.path("size").asLong();
        inputs.objects().put("payload",json.createObjectNode().put("current",current>0 ? current : 1)
                .put("size",size>0 ? size : 10));
    }

    static void map(RequestInputs inputs, JsonNode reply) {
        if (reply == null || !reply.path("success").isBoolean()) throw new IllegalArgumentException();
        if (!reply.path("success").booleanValue()) return;
        if (!(reply.path("data") instanceof ObjectNode data) || !data.path("records").isArray()
                || !data.path("total").isIntegralNumber() || !data.path("total").canConvertToLong()
                || data.path("total").longValue()<0) throw new IllegalArgumentException();
        data.setAll((ObjectNode)inputs.objects().get("payload"));
        data.put("pages",0);
        for (var item : data.path("records")) {
            if (!(item instanceof ObjectNode record)) throw new IllegalArgumentException();
            var time = record.path("updateTime");
            if (time.isIntegralNumber() && time.canConvertToLong())
                record.put("updateTime",Instant.ofEpochMilli(time.longValue()).atZone(ZoneId.of("Asia/Shanghai")).format(TIME));
        }
    }
}
