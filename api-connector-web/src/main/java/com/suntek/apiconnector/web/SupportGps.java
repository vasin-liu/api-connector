package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

final class SupportGps {
    static final String ROOT = "/zhjt/sportservice/basic-api/gzqyh/open/api/";
    static final String LOGIN = ROOT + "getToken";
    static final String QUERY = ROOT + "queryGps";
    private final String system;
    private final Map<String,String> queries;
    private final ObjectMapper json = new ObjectMapper();

    SupportGps(Function<String,String> config) {
        system = config.apply("sys-id");
        if (!system.matches("[A-Za-z0-9_.-]+")) throw new IllegalArgumentException("Invalid system ID");
        queries = Map.of(LOGIN, pair(config,"token"), QUERY, pair(config,"gps"));
    }

    private static String pair(Function<String,String> config, String role) {
        return "?app_id=" + OperationExecutor.encode(config.apply(role+"-app-id"))
                + "&api_key=" + OperationExecutor.encode(config.apply(role+"-api-key"));
    }

    void bind(RequestInputs inputs) {
        String plate = inputs.values().remove("plateNo");
        if (plate == null || plate.isBlank()) throw new IllegalArgumentException();
        inputs.values().put("plateBody", json.createObjectNode().put("plateNo",plate).toString());
        inputs.values().put("sysId",system);
        inputs.raw().addAll(inputs.values().keySet());
    }

    URI endpoint(URI target) {
        String query = queries.get(target.getRawPath());
        if (query == null || target.getRawQuery()!=null) throw new IllegalArgumentException();
        return URI.create(target.toASCIIString()+query);
    }

    static String header(Map<String,List<String>> headers, String key) {
        return headers.entrySet().stream().filter(e -> key.equalsIgnoreCase(e.getKey()))
                .flatMap(e -> e.getValue().stream()).findFirst().orElse("");
    }

    void check(URI target, Map<String,List<String>> headers, byte[] bytes) {
        try {
            var body = json.readTree(bytes);
            if (LOGIN.equals(target.getRawPath())) {
                var token = body.at("/result/token");
                if (!token.isTextual() || token.asText().isBlank() || body.at("/result/str").asText().isBlank()
                        || body.at("/result/timeOut").asLong() < 60) throw new IllegalArgumentException();
            } else {
                for (String key : List.of("X-Access-Token","X-Sign")) {
                    String value = header(headers,key);
                    if (value.isBlank() || body.toString().contains(value)) throw new IllegalArgumentException();
                }
            }
        } catch (java.io.IOException invalid) {
            throw new IllegalArgumentException("Invalid GPS reply");
        }
    }

    static JsonNode records(ObjectMapper json, JsonNode rows, JsonNode projection) {
        if (!rows.isArray()) throw new IllegalArgumentException();
        var output = json.createArrayNode();
        for (var row : rows) {
            if (!row.isObject()) throw new IllegalArgumentException();
            var item = json.createObjectNode();
            projection.get(0).fieldNames().forEachRemaining(name -> {
                String key = Character.toUpperCase(name.charAt(0))+name.substring(1);
                if (row.hasNonNull(key)) item.set(name,row.get(key));
                else if (row.hasNonNull(name)) item.set(name,row.get(name));
            });
            if (item.isEmpty()) throw new IllegalArgumentException();
            output.add(item);
        }
        return OperationRegistry.project(json,output,projection,true);
    }
}
