package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.math.*;
import java.time.LocalDateTime;
import java.time.format.*;
import java.util.*;
import java.util.concurrent.TimeoutException;

final class TrafficIndex {
    private record Metric(String id, String source, String output, boolean districtOnly) {}
    private static final List<Metric> ROAD = List.of(
            new Metric("idps.roadIndex","value","speeds",false),
            new Metric("idps.road-aware-congestion-indexes","congestionIndexe","congestionIndexe",false),
            new Metric("idps.road-aware-congestion-miles","congestionMiles","congestionMiles",false));
    private static final List<Metric> DISTRICT = List.of(
            new Metric("idps.macro-aware-road-speeds","roadSpeed","speeds",true),
            new Metric("idps.districtIndex","congestionMiles","congestionMiles",false),
            new Metric("idps.macro-aware-congestion-indexes","congestionIndexe","congestionIndexe",true));

    static boolean applies(OperationRegistry.Operation op) {
        return "IDPS".equals(op.instance()) && Set.of("/idps/roadIndex","/idps/districtIndex").contains(op.path());
    }

    static String protocolPath(OperationRegistry.Operation op) {
        if (!applies(op)) return op.path().substring(op.path().indexOf('/',1));
        return "/api/v2/traffic-aware/"+(op.path().equals("/idps/roadIndex")
                ? "road-aware/speeds" : "macro-aware/congestion-miles");
    }

    static JsonNode fetch(ObjectMapper json, OperationRegistry.Operation op, RequestInputs original,
                          AuthBinding auth, OperationExecutor executor)
            throws IOException, InterruptedException, TimeoutException {
        var rows = new TreeMap<LocalDateTime,ObjectNode>();
        for (Metric metric : op.path().equals("/idps/roadIndex") ? ROAD : DISTRICT) {
            var args = new HashMap<>(original.values());
            if (metric.districtOnly) {
                args.put("district",args.remove("domain_code"));
                args.remove("domain_type");
            }
            var input = new RequestInputs(args,new HashSet<>(),new HashMap<>());
            auth.bind(input,op);
            var body = json.readTree(executor.execute(metric.id,args,input.raw(),input.objects()));
            if (body == null || !body.path("success").isBoolean() || !body.path("success").booleanValue()
                    || !body.path("obj").isArray() || auth.echoed(body))
                throw new IOException("Incomplete traffic index");
            for (var item : body.path("obj")) {
                String time = item.path("time").asText("");
                LocalDateTime instant;
                try {
                    instant = LocalDateTime.parse(time.replace(' ','T'));
                } catch (DateTimeParseException invalid) {
                    throw new IOException("Invalid traffic index time");
                }
                var row = rows.computeIfAbsent(instant,key -> json.createObjectNode().put("time",time)
                        .put("pureHhMmTime",key.format(DateTimeFormatter.ofPattern("HH:mm",Locale.ROOT))));
                var field = item.path(metric.source);
                if (field.isMissingNode() || field.isNull()) continue;
                var value = new BigDecimal(field.asText());
                row.put(metric.output,value);
                if ("congestionMiles".equals(metric.output))
                    row.put("congestionMilesKm",value.divide(BigDecimal.valueOf(1000),3,RoundingMode.HALF_UP));
            }
        }
        return json.createArrayNode().addAll(rows.values());
    }
}
