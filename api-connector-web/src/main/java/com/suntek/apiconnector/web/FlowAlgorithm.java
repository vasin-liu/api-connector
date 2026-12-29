package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.*;
import java.time.format.*;
import java.util.*;

final class FlowAlgorithm {
    private record Endpoint(String route,String target) {}
    private static final Map<String,Endpoint> TARGETS = Map.of(
            "PCITIME",new Endpoint("getTrafficSignalTimingDivision","traffic_signal_timing_division"),
            "PCISHORT",new Endpoint("flow/indicatorPrediction","short_term_prediction"),
            "PCIPEAK",new Endpoint("flow/peakPrediction","peak_traffic_flow"));
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);

    static boolean applies(OperationRegistry.Operation op) { return TARGETS.containsKey(op.instance()); }

    static boolean valid(OperationRegistry.Operation op,AuthProfile profile,JsonNode root) {
        var target = TARGETS.get(op.instance());
        boolean peak = op.instance().equals("PCIPEAK");
        var request = root.at("/requests/schedule");
        var steps = root.at("/flows/business/steps");
        return target!=null && op.path().equals("/pciAlgorithm/"+target.route) && op.method().equals("POST")
                && root.path("requests").size()==1 && !request.has("query") && op.inputProjection()!=null
                && ("{execution.baseUrl}/opt/svr/"+target.target).equals(request.path("url").asText())
                && "POST".equals(request.path("method").asText()) && steps.size()==(peak?2:1)
                && "{execution.payload}".equals(steps.get(steps.size()-1).at("/input/object").asText())
                && request.path("headers").size()==(peak?3:2)
                && "application/json".equals(request.at("/headers/Content-Type").asText())
                && !request.at("/replay/allowAutomaticReplay").asBoolean(true)
                && request.at("/replay/maxAttempts").asInt()==1
                && (peak ? profile.credentials().containsKey("peakToken")
                    && "peakToken.value".equals(steps.at("/0/assign/execution.peakToken/credential").asText())
                    && "execution.peakToken".equals(request.at("/headers/Authorization/secretVar").asText())
                    && "HEADER".equals(request.at("/headers/Authorization/sink").asText()) : profile.credentials().isEmpty());
    }

    static void bind(OperationRegistry.Operation op,RequestInputs inputs,ObjectMapper json) {
        var in = inputs.objects().get("payload");
        var out = json.createObjectNode();
        try {
            if (op.instance().equals("PCITIME")) {
                var data = out.putObject("data");
                in.fields().forEachRemaining(e -> data.set(e.getKey().replaceAll("([A-Z])","_$1")
                        .toLowerCase(Locale.ROOT),e.getValue()));
                data.put("time_step",in.path("timeStep").asInt(5));
                data.put("split_time_threshold",in.path("splitTimeThreshold").asInt(60));
                var start = in.has("startDate") ? LocalDate.parse(in.get("startDate").asText()) : null;
                var end = in.has("endDate") ? LocalDate.parse(in.get("endDate").asText()) : null;
                data.put("num_of_days",start==null || end==null ? 0 : Period.between(start,end).getDays()+1);
                for (var item : in.path("flowData"))
                    if (item.has("time")) LocalDateTime.parse(item.path("time").asText(),DATE);
            } else {
                if (in.path("crossId").asText("").isBlank() || in.path("quotaCode").asText("").isBlank())
                    throw new IllegalArgumentException();
                var start = LocalDateTime.parse(in.path("statBeginTime").asText(),DATE);
                out.put("cross_id",in.path("crossId").asText()).put("start_date",DATE.format(start))
                        .put("predictor",in.path("quotaCode").asText().toLowerCase(Locale.ROOT));
                if (op.instance().equals("PCIPEAK")) {
                    var end = LocalDateTime.parse(in.path("statEndTime").asText(),DATE);
                    boolean same = start.toLocalDate().equals(end.toLocalDate());
                    if (!same && in.path("evaluateDateType").asText("").isBlank()) throw new IllegalArgumentException();
                    out.put("is_workday",same && start.getDayOfWeek().getValue()>5 ? 0 : 1)
                            .put("is_commercial",1).put("end_date",DATE.format(end));
                }
            }
        } catch (DateTimeException invalid) {
            throw new IllegalArgumentException("Invalid algorithm date");
        }
        inputs.objects().put("payload",out);
    }

    static JsonNode data(OperationRegistry.Operation op,RequestInputs inputs,JsonNode data,ObjectMapper json) {
        if (op.instance().equals("PCIPEAK")) {
            if (!data.isArray()) throw new IllegalArgumentException();
            return data;
        }
        if (!data.isObject()) throw new IllegalArgumentException();
        if (op.instance().equals("PCITIME")) return ranges(data,json);
        var groups = json.createObjectNode();
        for (String k : List.of("1","2","3")) groups.putArray(k);
        data.fields().forEachRemaining(e -> {
            String k = e.getKey();
            var row = json.createObjectNode().put("crossId",inputs.objects().get("payload").path("cross_id").asText());
            int level = 3;
            if (k.contains("level1_")) {
                level = 1;
                row.put("laneId",k.replace("level1_",""));
            } else if (k.contains("level2_")) {
                level = 2;
                String[] parts = k.split("_");
                if (parts.length<3) throw new IllegalArgumentException();
                row.put("trafficFlow",parts[1]+parts[2]).put("laneDirection",parts[1]).put("tuenType",Integer.parseInt(parts[2]));
            }
            row.put("statLevel",level).set("value",e.getValue());
            groups.withArray(Integer.toString(level)).add(row);
        });
        return groups;
    }

    private static ObjectNode ranges(JsonNode data,ObjectMapper json) {
        var out = json.createObjectNode();
        if (data.has("cross_id")) out.set("crossId",data.get("cross_id"));
        var ranges = out.putArray("timeDivisionResultRangeData");
        String last = "00:00:00";
        if (data.hasNonNull("time_division_result_data")) {
            var points = data.get("time_division_result_data");
            if (!points.isArray()) throw new IllegalArgumentException();
            var splits = out.putArray("timeDivisionResultData");
            for (var point : points) {
                String time = point.path("split_time").asText();
                try { LocalTime.parse(time); } catch (DateTimeException invalid) { throw new IllegalArgumentException(); }
                splits.addObject().put("splitTime",time).set("splitIndex",point.get("split_index"));
                ranges.addObject().put("startTime",last).put("endTime",time);
                last = time;
            }
            if (!points.isEmpty()) ranges.addObject().put("startTime",last).put("endTime","00:00:00");
        }
        if (data.hasNonNull("flow_time_class_data")) {
            if (!data.path("flow_time_class_data").isArray()) throw new IllegalArgumentException();
            var rows = out.putArray("flowTimeClassData");
            for (var item : data.get("flow_time_class_data")) {
                if (!item.isObject()) throw new IllegalArgumentException();
                var row = rows.addObject();
                for (var k : List.of("period","time","class","flow"))
                    if (item.has(k)) row.set(k.equals("class")?"zlass":k,item.get(k));
            }
        }
        return out;
    }
}
