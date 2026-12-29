package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.*;

final class Timetable {
    static ArrayNode daily(ObjectMapper json, String cross, JsonNode reply) {
        if (reply == null || !reply.path("obj").isArray()
                || reply.has("code") && !"200".equals(reply.path("code").asText())) throw new IllegalArgumentException();
        var output = json.createArrayNode();
        for (var plan : reply.path("obj")) {
            if (!(plan instanceof ObjectNode schedule) || !plan.path("dayPlanList").isArray())
                throw new IllegalArgumentException();
            schedule.put("crossId",cross).put("source","xinKong").put("status","S0A");
            for (String period : List.of("Week","Day","Month")) {
                if (!schedule.path("schedule"+period+"s").asText("").isBlank()) {
                    schedule.put("scheduleType",period.toUpperCase(Locale.ROOT));
                    break;
                }
            }
            for (var entry : plan.path("dayPlanList")) {
                String[] interval = entry.path("dayPlanTime").asText("").split("~",-1);
                if (interval.length!=2 || interval[0].isBlank() || interval[1].isBlank())
                    throw new IllegalArgumentException();
                ((ObjectNode)entry).put("startTime",interval[0]).put("endTime",interval[1]);
            }
            var row = output.addObject();
            row.set("details",schedule.remove("dayPlanList"));
            row.set("signalPlanSchedule",schedule);
        }
        return output;
    }

    static ArrayNode weekly(ObjectMapper json, String cross, JsonNode reply) {
        if (reply==null || !"1000".equals(reply.path("code").asText()) || !reply.at("/data/timetables").isArray())
            throw new IllegalArgumentException();
        var days = new HashMap<String,List<JsonNode>>();
        for (var entry : reply.at("/data/timetables")) {
            if (entry.path("param").asText("").isBlank()) throw new IllegalArgumentException();
            for (String day : entry.path("week").asText("").split(",",-1)) {
                if (!day.matches("(星期|周)[一二三四五六日]")) throw new IllegalArgumentException();
                days.computeIfAbsent(day,k -> new ArrayList<>()).add(entry);
            }
        }
        var output = json.createArrayNode();
        days.forEach((day,entries) -> {
            var row = output.addObject();
            int number = "一二三四五六日".indexOf(day.charAt(day.length()-1))+1;
            row.putObject("signalPlanSchedule").put("crossId",cross).put("source","yunChuang").put("status","S0A")
                    .put("seqNo",0).put("scheduleName",day).put("scheduleWeeks",Integer.toString(number))
                    .put("scheduleType","WEEK");
            var details = row.putArray("details");
            boolean single = entries.size()==1;
            if (!single && entries.stream().anyMatch(e -> e.path("timePoint").asText("").isBlank()))
                throw new IllegalArgumentException();
            entries.sort(Comparator.comparing(e -> e.path("timePoint").asText()));
            for (int i=0;i<entries.size();i++) {
                var start = entries.get(i);
                var end = entries.get((i+1)%entries.size());
                details.addObject().put("planCode",start.path("param").asText())
                        .put("startTime",single ? "00:00:00" : start.path("timePoint").asText())
                        .put("endTime",single ? "23:59:59" : end.path("timePoint").asText());
            }
        });
        return output;
    }
}
