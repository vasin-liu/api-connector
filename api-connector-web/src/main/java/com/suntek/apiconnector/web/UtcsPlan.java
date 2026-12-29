package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

final class UtcsPlan {
    private static JsonNode rows(JsonNode reply) {
        if (reply == null || !reply.path("obj").isArray()
                || reply.has("code") && !"200".equals(reply.path("code").asText()))
            throw new IllegalArgumentException("Invalid UTCS reply");
        return reply.path("obj");
    }

    private static void text(ObjectNode out, String name, JsonNode source, String key) {
        if (!source.hasNonNull(key)) return;
        var value = source.path(key);
        if (!value.isTextual() && !value.isNumber()) throw new IllegalArgumentException();
        out.put(name,value.asText());
    }

    static ArrayNode plans(ObjectMapper json, JsonNode reply) {
        var plans = json.createArrayNode();
        for (var item : rows(reply)) {
            if (!(item instanceof ObjectNode plan) || !plan.path("stageList").isArray())
                throw new IllegalArgumentException();
            var stages = json.createArrayNode();
            for (var raw : plan.path("stageList")) {
                if (!raw.isObject()) throw new IllegalArgumentException();
                var stage = stages.addObject();
                text(stage,"stageCode",raw,"stageNo");
                text(stage,"phaseCode",raw,"phaseNo");
                for (var key : new String[]{"greenTimeMode","stageFuns","lanes"}) text(stage,key,raw,key);
                for (var key : new String[]{"isHostStage","greenTime","yellowTime"}) stage.set(key,raw.get(key));
                stage.set("seqIndex",raw.get("seqNo"));
                stage.set("redFullTime",raw.get("redTime"));
                stage.set("greenMinTime",raw.get("minGreenTime"));
                stage.set("greenMaxTime",raw.get("maxGreenTime"));
            }
            plan.set("stageList",stages);
            plans.add(plan);
        }
        return plans;
    }

    static ArrayNode lanes(ObjectMapper json, JsonNode reply) {
        var phases = json.createArrayNode();
        for (var stage : rows(reply)) {
            if (!stage.path("laneInfoList").isArray()) throw new IllegalArgumentException();
            for (var lane : stage.path("laneInfoList")) {
                if (!lane.isObject()) throw new IllegalArgumentException();
                var phase = phases.addObject();
                text(phase,"crossId",stage,"siteCode");
                text(phase,"stageNo",stage,"stageNo");
                text(phase,"phaseName",stage,"phaseNo");
                text(phase,"phaseCode",stage,"phaseNo");
                text(phase,"laneIdList",lane,"laneNum");
                for (var key : new String[]{"laneDirection","laneMovement","laneLightCodes","laneDetectorCodes"})
                    text(phase,key,lane,key);
            }
        }
        return phases;
    }
}
