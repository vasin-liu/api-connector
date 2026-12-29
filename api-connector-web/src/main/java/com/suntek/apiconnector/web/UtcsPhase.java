package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.Map;

final class UtcsPhase {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);

    static void bind(ObjectMapper json, RequestInputs inputs) {
        var body = inputs.objects().get("payload");
        if (!"xinKong".equals(body.path("code3rd").asText())) throw new IllegalArgumentException();
        var query = json.createObjectNode();
        for (var field : Map.of("siteCodes","siteCode","beginDateTime","begindatetime","endDateTime","enddatetime").entrySet()) {
            String value = body.path(field.getKey()).asText("");
            if (value.isBlank()) throw new IllegalArgumentException();
            query.put(field.getValue(),value);
        }
        inputs.objects().put("payload",query);
    }

    static void normalize(JsonNode rows, Map<String,String> aliases) {
        if (!rows.isArray()) throw new IllegalArgumentException();
        for (var item : rows) {
            if (!(item instanceof ObjectNode row) || !row.hasNonNull("siteCode")) throw new IllegalArgumentException();
            row.remove(aliases.values());
            row.remove(List.of("stageBeginTime","stageEndTime","statTime"));
            row.put("source","xinKong");
            for (String key : List.of("siteCode","phaseNos","direction","laneFun","laneNum","detectorNum","groupNo","dataSource"))
                if (row.path(key).isNumber()) row.put(key,row.path(key).asText());
            for (String key : List.of("stageKssj","stageJssj")) {
                if (!row.hasNonNull(key)) continue;
                String value = row.path(key).asText();
                try {
                    LocalDateTime.parse(value,TIME);
                } catch (DateTimeParseException invalid) {
                    throw new IllegalArgumentException("Invalid phase date");
                }
                if ("stageKssj".equals(key)) row.put("stageBeginTime",value);
                else {
                    row.put("stageEndTime",value);
                    row.put("statTime",Long.parseLong(value.replace("-","").replace(" ","").replace(":","")));
                }
            }
        }
    }
}
