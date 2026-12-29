package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.*;
import java.math.BigDecimal;
import java.util.*;

final class PlatformDevices {
    static final Set<String> KEYS = Set.of("deviceAlias","ljxy","pageNum","sxjgnlx","ts");
    private static final Map<String,String> TYPES = Map.of("camera","1","kakou","2","semaforo","5",
            "semaforogp","6","rfid","7","edgeBox","8","rayVision","9");

    static void bind(RequestInputs inputs) {
        var input = inputs.objects().remove("payload");
        if (!TYPES.containsKey(input.path("deviceAlias").asText())) throw new IllegalArgumentException();
        for (String key : KEYS) inputs.values().put(key,input.path(key).asText(""));
    }

    static JsonNode rows(ObjectMapper json,String alias,JsonNode data) {
        if (!data.isArray()) throw new IllegalArgumentException();
        var rows = json.createArrayNode();
        for (var record : data) {
            if (!record.isObject()) throw new IllegalArgumentException();
            var row = rows.addObject();
            var fields = new LinkedHashMap<>(Map.of("JD","longitude","WD","latitude","XZQH","districtCode",
                    "GLDW","deptName","remark","remark","CREATE_TIME","createTime","UPDATE_TIME","updateTime",
                    "SBZT","deviceStatus","IS_ONLINE","isOnline"));
            fields.putAll(switch (alias) {
                case "kakou" -> Map.of("KKBH","code","KKMC","name","KKDZ","site","ZDIP","deviceIp",
                        "KKYYLX","appType","SPSXJSBBM","panoCameraCode","ZPSXJBMJH","cameraCodes");
                case "semaforo" -> Map.of("DEVICE_ID","code","DEVICE_NAME","name","ADDRESS","site",
                        "deviceIp","deviceIp","parentCode","parentCode");
                case "semaforogp" -> Map.of("UUID","code","GROUP_NAME","name","ADDRESS","site",
                        "deviceIp","deviceIp","DEVICE_ID","parentCode");
                default -> Map.of("SBBM","code","SBMC","name","AZDZ","site","IPV6","deviceIp");
            });
            if (alias.equals("camera")) fields.put("SXJLX","sxjlx");
            fields.forEach((source,key) -> {
                var v = record.path(source);
                if (v.isMissingNode() || v.isNull()) return;
                if (v.isContainerNode()) throw new IllegalArgumentException();
                switch (key) {
                    case "latitude","longitude" -> row.put(key,new BigDecimal(v.asText()));
                    case "deviceStatus","isOnline" -> row.put(key,Integer.parseInt(v.asText()));
                    case "createTime","updateTime" -> row.set(key,v);
                    default -> row.put(key,v.asText());
                }
            });
            if (alias.equals("semaforo") && !row.has("parentCode")) row.put("parentCode","0");
            row.put("type","9".equals(row.path("sxjlx").asText()) ? "9" : TYPES.get(alias));
            row.put("status",switch (row.path("isOnline").asInt(-1)) {
                case 1 -> "S0A";
                case 0 -> "S0X";
                default -> "S0W";
            });
        }
        return rows;
    }
}
