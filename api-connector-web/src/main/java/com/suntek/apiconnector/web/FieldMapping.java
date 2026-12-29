package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import java.net.URLEncoder;
import static java.nio.charset.StandardCharsets.UTF_8;
import static com.suntek.apiconnector.web.OperationRegistry.*;

final class FieldMapping {
    static boolean applies(Operation op) {
        return op.parameters().size() == 1 && Set.of(Source.FORM,Source.FIELD_QUERY)
                .contains(op.parameters().getFirst().source());
    }

    static boolean valid(Parameter p, JsonNode request, JsonNode root) {
        if (p.fields() == null || p.fields().isEmpty() || p.dateFields() != null && !p.fields().containsAll(p.dateFields())
                || p.integerFields() == null || !p.fields().containsAll(p.integerFields())) return false;
        if (p.source() == Source.FORM)
            return "application/x-www-form-urlencoded".equals(request.at("/headers/Content-Type").asText())
                    && !request.has("query") && "wireBody".equals(request.at("/body/pipeline").asText())
                    && "execution.form".equals(root.at("/pipelines/wireBody/nodes/0/config/parts/0/var").asText());
        return !request.has("body") && request.path("query").size() == p.fields().size()
                && p.fields().stream().allMatch(key -> ("{execution."+key+"}").equals(
                    request.path("query").path(key).path("template").asText()));
    }

    static void bind(RequestInputs inputs, Parameter parameter, String category) {
        var filters = inputs.objects().remove("filters");
        var form = new StringJoiner("&");
        for (String name : parameter.fields()) {
            var node = filters.path(name);
            if (node.isContainerNode() || node.isBoolean()) throw new IllegalArgumentException();
            String value = node.asText("");
            if (name.equals("catId") && value.isEmpty()) value = category;
            if (!value.isEmpty() && parameter.dateFields() != null && parameter.dateFields().contains(name)) {
                try {
                    if (!value.matches("[0-9]{8}")) throw new IllegalArgumentException();
                    java.time.LocalDate.parse(value,java.time.format.DateTimeFormatter.BASIC_ISO_DATE);
                } catch (java.time.DateTimeException invalid) {
                    throw new IllegalArgumentException("Invalid calendar date");
                }
            }
            if (!value.isEmpty() && parameter.integerFields().contains(name))
                value = Integer.toString(Integer.parseInt(value.trim()));
            if (parameter.source() == Source.FIELD_QUERY) inputs.values().put(name,value);
            else if (!value.isEmpty()) form.add(name+"="+URLEncoder.encode(value,UTF_8));
        }
        if (parameter.source() == Source.FORM) {
            inputs.values().put("form",form.toString());
            inputs.raw().add("form");
        }
    }
}
