package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.*;
import org.springframework.web.servlet.function.ServerRequest;

import java.io.IOException;
import java.util.*;

record RequestInputs(Map<String,String> values, Set<String> raw, Map<String,JsonNode> objects) {
    static RequestInputs read(ServerRequest request, OperationRegistry.Operation op, ObjectMapper json)
            throws IOException {
        var inputs = new RequestInputs(new HashMap<>(), new HashSet<>(), new HashMap<>());
        if ("TRAFFIC_MEIYA".equals(op.instance())) {
            CheckpointRead.bind(request,op,inputs,json);
            return inputs;
        }
        if (op.overview() != null) {
            op.overview().bind(request, op.parameters(), inputs, json);
            return inputs;
        }
        if (op.parameters().size() == 1) {
            var parameter = op.parameters().getFirst();
            if (parameter.source() == OperationRegistry.Source.EMPTY_BODY) {
                inputs.objects.put(parameter.variable(),json.createObjectNode());
                return inputs;
            }
            if (parameter.source() == OperationRegistry.Source.PARAM_BODY) {
                String[] values = request.servletRequest().getParameterValues(parameter.name());
                if (values == null || values.length != 1 || values[0].isBlank()) throw new IllegalArgumentException();
                inputs.objects.put(parameter.variable(),json.createObjectNode().put(parameter.name(),values[0]));
                return inputs;
            }
            if (parameter.source() == OperationRegistry.Source.PATH_BODY) {
                String value = request.pathVariable(parameter.name());
                if (value.isBlank() || value.equals(".") || value.equals("..")) throw new IllegalArgumentException();
                inputs.objects.put(parameter.variable(),json.createObjectNode().put(parameter.name(),value));
                return inputs;
            }
        }
        if (op.event() == EventRequest.LIST) {
            var filter = json.createObjectNode();
            op.inputProjection().fieldNames().forEachRemaining(name -> {
                String value = request.servletRequest().getParameter(name);
                if (value != null) filter.put(name,value);
            });
            inputs.objects.put("payload",filter);
            return inputs;
        }
        if ("viewdetail.person".equals(op.id())) {
            String id = request.pathVariable("personId");
            if (id.isBlank() || id.equals(".") || id.equals("..") || id.contains("/") || id.contains("\\"))
                throw new IllegalArgumentException();
            inputs.values.put("personId",id);
            inputs.values.put("supplierCode",request.param("supplierCode").orElse(""));
            return inputs;
        }
        JsonNode body = null;
        if ("POST".equals(op.method()) && (op.parameters().isEmpty()
                || op.parameters().stream().anyMatch(p -> p.source()!=OperationRegistry.Source.POST_QUERY))) {
            if (!request.headers().contentType().map(org.springframework.http.MediaType.APPLICATION_JSON::isCompatibleWith)
                    .orElse(false)) throw new IllegalArgumentException();
            byte[] bytes = request.servletRequest().getInputStream().readNBytes(1048577);
            if (bytes.length > 1048576) throw new IllegalArgumentException();
            body = json.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY).readTree(bytes);
            if (body == null || !body.isObject()) throw new IllegalArgumentException();
        }
        if (FieldMapping.applies(op)) {
            inputs.objects.put("filters",body);
            return inputs;
        }
        for (var p : op.parameters()) {
            if (p.source() == OperationRegistry.Source.GEO_BODY) {
                if (body == null) throw new IllegalArgumentException();
                var geom = body.path("geomJson");
                if (geom.isMissingNode() || geom.isNull() || geom.isTextual() && geom.asText().isBlank()) continue;
                if (!geom.isTextual()) throw new IllegalArgumentException();
                var feature = json.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(geom.asText());
                if (!"Feature".equals(feature.path("type").asText())) throw new IllegalArgumentException();
                var route = json.createObjectNode();
                var coords = route.putArray("coordList");
                coordinates(feature.at("/geometry/coordinates"),coords,0);
                if (coords.isEmpty()) continue;
                if (body.hasNonNull("crossList")) {
                    var ids = body.get("crossList");
                    if (!ids.isArray()) throw new IllegalArgumentException();
                    for (var id : ids) if (!id.isTextual()) throw new IllegalArgumentException();
                    route.set("cross_list",ids);
                }
                inputs.objects.put(p.variable(),route);
                continue;
            }
            if (p.source() == OperationRegistry.Source.BODY) {
                JsonNode selected = body.at(p.name());
                if (!selected.isObject()) throw new IllegalArgumentException();
                if (p.fields() != null) {
                    var filtered = json.createObjectNode();
                    for (String field : p.fields()) {
                        if (selected.hasNonNull(field)) {
                            if (!selected.get(field).isTextual()) throw new IllegalArgumentException();
                            filtered.set(p.rename() == null ? field : p.rename().getOrDefault(field, field), selected.get(field));
                        }
                    }
                    selected = filtered;
                }
                if (p.required() != null) {
                    for (String field : p.required()) {
                        if (!selected.hasNonNull(field)) throw new IllegalArgumentException();
                    }
                }
                if (op.inputProjection() != null)
                    selected = OperationRegistry.project(json,selected,op.inputProjection(),true);
                if (op.resourcePath() != null && !"IDENTITY_SEARCH".equals(op.instance())) {
                    boolean gps = op.resourcePath().startsWith("/search/");
                    var envelope = gps ? json.createObjectNode() : (com.fasterxml.jackson.databind.node.ObjectNode) selected;
                    if (gps) envelope.set("params",selected);
                    String method = envelope.path("methods").asText("").trim().toUpperCase(Locale.ROOT);
                    if (!Set.of("","GET","POST").contains(method)) throw new IllegalArgumentException();
                    envelope.put("methods",method.isEmpty() ? "POST" : method);
                    var config = envelope.withObject("/config");
                    for (String key : List.of("schema","data","total")) {
                        if (!config.has(key)) config.put(key,!gps || !key.equals("schema"));
                        if (!config.get(key).isBoolean()) throw new IllegalArgumentException();
                    }
                    if (envelope.path("params") instanceof com.fasterxml.jackson.databind.node.ObjectNode params
                            && params.path("bjdhs").isContainerNode() && params.path("bjdhs").isEmpty())
                        params.remove("bjdhs");
                    selected = envelope;
                }
                if (op.dataset() != null) selected = op.dataset().request(selected, json);
                inputs.objects.put(p.variable(), selected);
                continue;
            }
            if (p.source() == OperationRegistry.Source.SERVER_KEY) continue;
            if (p.source().jsonScalar()) {
                var parent = body.at(p.name().substring(0, p.name().lastIndexOf('/')));
                if (!parent.isObject()) throw new IllegalArgumentException();
                var field = body.at(p.name());
                if (p.source() == OperationRegistry.Source.JSON_POSITIVE_LONG) {
                    long number = field.isMissingNode() || field.isNull() ? 0 : Long.parseLong(field.asText().trim());
                    inputs.values.put(p.variable(), number > 0 ? Long.toString(number) : p.query().defaultValue());
                    continue;
                }
                if (field.isMissingNode() || field.isNull()) continue;
                if (p.source() == OperationRegistry.Source.JSON_STRING_LIST) {
                    if (!field.isArray()) throw new IllegalArgumentException();
                    for (var item : field) if (!item.isTextual()) throw new IllegalArgumentException();
                    inputs.values.put(p.variable(),field.toString());
                    continue;
                }
                if (!field.isValueNode()) throw new IllegalArgumentException();
                String scalar = field.asText();
                switch (p.source()) {
                    case JSON_INTEGER -> scalar = Integer.toString(Integer.parseInt(scalar.trim()));
                    case JSON_BOOLEAN -> {
                        if (!"true".equalsIgnoreCase(scalar) && !"false".equalsIgnoreCase(scalar))
                            throw new IllegalArgumentException();
                        scalar = Boolean.toString(Boolean.parseBoolean(scalar));
                    }
                    default -> { }
                }
                inputs.values.put(p.variable(), scalar);
                continue;
            }
            String value = switch (p.source()) {
                case QUERY, POST_QUERY -> request.servletRequest().getParameter(p.name());
                case PATH -> request.pathVariable(p.name());
                case HEADER -> request.headers().firstHeader(p.name());
                default -> throw new IllegalArgumentException();
            };
            if (p.query() != null) {
                if (value == null || value.isEmpty() && p.query().defaultValue() != null) value = p.query().defaultValue();
                if (p.query().optional() && (value == null || p.query().integer() && value.isEmpty())) continue;
                if (p.query().integer() && value != null) value = Integer.toString(Integer.parseInt(value.trim()));
            }
            if (value == null || (p.source() == OperationRegistry.Source.PATH
                    && (value.equals(".") || value.equals("..")))) {
                throw new IllegalArgumentException();
            }
            if (p.source() == OperationRegistry.Source.HEADER) inputs.raw.add(p.variable());
            inputs.values.put(p.variable(), value);
        }
        if (op.mapRead() != null) op.mapRead().prepare(inputs.values());
        return inputs;
    }

    private static void coordinates(JsonNode input, com.fasterxml.jackson.databind.node.ArrayNode output, int depth) {
        if (!input.isArray() || depth > 4) throw new IllegalArgumentException();
        if (input.path(0).isNumber()) {
            if (!input.path(1).isNumber()) throw new IllegalArgumentException();
            output.addObject().put("longitude",input.get(0).asDouble()).put("latitude",input.get(1).asDouble());
        } else {
            for (var item : input) coordinates(item,output,depth+1);
        }
    }
}
