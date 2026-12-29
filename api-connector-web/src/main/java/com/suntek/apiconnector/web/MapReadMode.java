package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.zip.GZIPInputStream;

enum MapReadMode {
    RECTANGLE("/v3/traffic/status/rectangle"),
    AROUND("/v5/place/around"),
    EVENTS("/event/queryByAdcode"),
    STATE("/state/areaJSONPub"),
    LINKS("/state/areaLinkPub");

    private static final int MAX_STATE_BYTES = 32 * 1024 * 1024;
    private final String endpoint;

    MapReadMode(String endpoint) {
        this.endpoint = endpoint;
    }

    boolean compressed() {
        return this == STATE || this == LINKS;
    }

    boolean valid(OperationRegistry.Operation op, AuthProfile profile, JsonNode request, JsonNode steps) {
        if (!("{execution.baseUrl}" + endpoint).equals(request.path("url").asText())
                || request.has("body") || !"GET".equals(request.path("method").asText())
                || !(this == RECTANGLE ? "GET" : "POST").equals(op.method())) return false;
        if (compressed() || this == EVENTS) return profile.signedQuery() != null;
        return profile.credentials().size() == 1 && profile.credentials().containsKey("accessKey")
                && profile.credentials().get("accessKey").queryEncoded()
                && "execution.accessKey".equals(request.at("/query/key/secretVar").asText())
                && "QUERY".equals(request.at("/query/key/sink").asText())
                && "accessKey.value".equals(steps.at("/0/assign/execution.accessKey/credential").asText());
    }

    void prepare(Map<String,String> values) {
        if (this == AROUND) {
            values.values().removeIf(String::isEmpty);
            if (Integer.parseInt(values.getOrDefault("radius","0")) <= 0) values.remove("radius");
        } else if (this == RECTANGLE) {
            if (values.get("level").isBlank()) values.put("level","6");
            if (values.get("extensions").isBlank()) values.put("extensions","all");
            if (values.get("rectangle").isBlank()) throw new IllegalArgumentException("Missing rectangle");
        }
    }

    static String decode(byte[] bytes) throws IOException {
        try (var gzip = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
            byte[] raw = gzip.readNBytes(MAX_STATE_BYTES + 1);
            if (raw.length > MAX_STATE_BYTES) throw new IOException("Traffic state too large");
            return StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(raw)).toString();
        }
    }

    JsonNode state(JsonNode upstream, JsonNode projection, ObjectMapper json) {
        if (!upstream.path(this == STATE ? "linkStates" : "linkCoordList").isArray())
            throw new IllegalArgumentException("Missing state rows");
        return OperationRegistry.project(json, upstream, projection, true);
    }

    void transform(JsonNode output) {
        if (this == RECTANGLE) {
            if (!(output instanceof ObjectNode result) || !result.path("trafficinfo").isObject())
                throw new IllegalArgumentException("Missing traffic info");
            result.put("success", true);
            return;
        }
        if (output == null || !output.isArray()) throw new IllegalArgumentException("Missing result list");
        if (this != EVENTS) return;
        for (var item : output) {
            if (!(item instanceof ObjectNode event)) throw new IllegalArgumentException("Invalid event");
            var type = event.path("eventType");
            if (type.isNull() || type.isMissingNode()) continue;
            int code = Integer.parseInt(type.asText());
            event.put("eventType", code);
            String label = TYPES.get(code);
            if (label != null) event.put("eventTypeView",label);
        }
    }

    // Legacy GaodeEventTypeEnum, keyed by the provider's numeric type.
    private static final Map<Integer,String> TYPES = Map.ofEntries(
            Map.entry(2, "畅通"),
            Map.entry(3, "缓行"),
            Map.entry(4, "拥堵"),
            Map.entry(5, "堵塞"),
            Map.entry(101, "一般交通事故"),
            Map.entry(102, "严重交通事故"),
            Map.entry(103, "故障车"),
            Map.entry(201, "道路施工"),
            Map.entry(202, "施工影响出行"),
            Map.entry(203, "施工不建议穿行"),
            Map.entry(301, "交通管制"),
            Map.entry(302, "道路关闭"),
            Map.entry(303, "出口匝道关闭"),
            Map.entry(304, "入口匝道关闭"),
            Map.entry(309, "禁止左转"),
            Map.entry(310, "禁止右转"),
            Map.entry(311, "禁止左右转"),
            Map.entry(312, "禁止直行"),
            Map.entry(313, "禁止掉头"),
            Map.entry(316, "禁止停车"),
            Map.entry(401, "大风"),
            Map.entry(402, "飓风"),
            Map.entry(403, "雾"),
            Map.entry(404, "大雾"),
            Map.entry(405, "雨"),
            Map.entry(406, "大雨"),
            Map.entry(407, "雨夹雪"),
            Map.entry(408, "雪"),
            Map.entry(409, "大雪"),
            Map.entry(410, "冰雹"),
            Map.entry(411, "破坏性冰雹"),
            Map.entry(412, "寒潮"),
            Map.entry(413, "沙尘暴"),
            Map.entry(414, "高温"),
            Map.entry(415, "干旱"),
            Map.entry(416, "雷电"),
            Map.entry(417, "霜冻"),
            Map.entry(418, "霾"),
            Map.entry(419, "台风"),
            Map.entry(420, "雷雨大风"),
            Map.entry(421, "森林火灾"),
            Map.entry(501, "路面积水"),
            Map.entry(502, "路面积雪"),
            Map.entry(503, "路面薄冰"),
            Map.entry(504, "路面沉陷"),
            Map.entry(505, "路面有障碍物"),
            Map.entry(506, "路面火灾"),
            Map.entry(507, "路滑"),
            Map.entry(508, "路面有油"),
            Map.entry(509, "路面有汽油"),
            Map.entry(510, "路面状况较差"),
            Map.entry(511, "危险的行驶条件"),
            Map.entry(512, "极端危险的行驶条件"),
            Map.entry(601, "博览会"),
            Map.entry(602, "国家重大活动"),
            Map.entry(603, "集会"),
            Map.entry(604, "大型会议"),
            Map.entry(605, "体育活动"),
            Map.entry(606, "文艺活动"),
            Map.entry(607, "节假日"),
            Map.entry(701, "洪水"),
            Map.entry(702, "地震"),
            Map.entry(703, "岩崩"),
            Map.entry(704, "坍坡"),
            Map.entry(705, "泥石流"),
            Map.entry(901, "公告"),
            Map.entry(902, "通车"),
            Map.entry(903, "完成改建"),
            Map.entry(904, "实景路况"),
            Map.entry(907, "定制播报"),
            Map.entry(908, "事件众验"),
            Map.entry(909, "预测拥堵"),
            Map.entry(399, "道路建设中"),
            Map.entry(931, "极度拥堵"),
            Map.entry(932, "路权惩罚"),
            Map.entry(933, "路权奖励"),
            Map.entry(934, "排序上升"),
            Map.entry(935, "排序下降"));
}
