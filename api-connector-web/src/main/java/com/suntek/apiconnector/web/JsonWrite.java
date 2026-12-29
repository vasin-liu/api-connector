package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

enum JsonWrite {
    DIKE("DIKE","/wf/wfxr"),
    SHARE("RES_SHARE_WRITE","/traffic-data-serv/sysPlatformShare/updateSysPlatformShare"),
    LEARNING("NVLEARNING","/learningClearing/handleLearningClearing"),
    VIOLATION("NVSYNC","/nonVehicleIllegalMi/handleNonVehicleIllegalMi"),
    AREA("AREA_CREATE","/gzjj-qyh/dashboard/aoti/addDefineArea"),
    CONTROL("SIGNAL_CONTROL","/utcs/thirdapi/changeStatusControl");

    private final String instance, path;

    JsonWrite(String instance,String path) {
        this.instance = instance;
        this.path = path;
    }

    boolean valid(OperationRegistry.Operation op,JsonNode request) {
        return instance.equals(op.instance()) && "POST".equals(op.method()) && op.inputProjection() != null
                && ("{execution.baseUrl}"+path).equals(request.path("url").asText())
                && "UNSAFE".equals(request.at("/replay/replayability").asText());
    }

    void prepare(RequestInputs inputs) {
        var body = (ObjectNode)inputs.objects().get("payload");
        if (this == DIKE) {
            for (String key : java.util.List.of("sbbh","clfl","hpys","fxfs","wfxw","picture","wfsp"))
                if (body.path(key).asText("").isBlank()) throw new IllegalArgumentException();
            if (body.has("iddm") && body.has("Iddm")) throw new IllegalArgumentException();
            if (body.has("iddm")) body.set("Iddm",body.remove("iddm"));
            if (body.has("pictureFace")) body.set("picture_face",body.remove("pictureFace"));
        }
        if (this == SHARE && body.isEmpty()) throw new IllegalArgumentException();
        if (this == LEARNING || this == VIOLATION) {
            var records = body.path("data");
            if (!records.isArray() || records.isEmpty()) throw new IllegalArgumentException();
            for (var record : records) {
                if (!(record instanceof ObjectNode row) || row.isEmpty()) throw new IllegalArgumentException();
                for (String field : java.util.List.of("learningStartTime","learningEndTime","createTime",
                        "processTime","illegalTime","updateTime")) {
                    if (!row.hasNonNull(field)) continue;
                    try {
                        var date = java.time.LocalDateTime.parse(row.get(field).asText(),
                                java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
                                        .withResolverStyle(java.time.format.ResolverStyle.STRICT));
                        if (this == LEARNING) row.put(field,date.toLocalDate().format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE));
                    } catch (java.time.DateTimeException invalid) {
                        throw new IllegalArgumentException("Invalid record date");
                    }
                }
            }
        }
        if (this == AREA && !body.has("subjectId")) body.put("subjectId","qyh-zhongdianquyu");
    }

    void finish(JsonNode data) {
        if (this == CONTROL && data instanceof ObjectNode result) {
            var flag = result.path("flag");
            result.put("flagView",flag.isBoolean() && !flag.booleanValue() ? "成功" : "失败");
        }
    }
}
