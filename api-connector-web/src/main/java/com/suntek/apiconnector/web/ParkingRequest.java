package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.*;
import java.time.*;
import java.time.format.*;
import java.util.*;

final class ParkingRequest {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final Map<String,String> PATHS = Map.of(
            "getFreeSpaceNum","/api/wec/GetFreeSpaceNum","getCarInoutInfo","/api/wec/GetCarInoutInfo");

    static boolean enabled(AuthProfile profile) {
        return profile.parkingDigest();
    }

    static boolean valid(OperationRegistry.Operation op, JsonNode root) {
        String service = op.parkingService();
        if (service == null || !PATHS.containsKey(service) || !op.method().equals("GET")
                || !op.path().equals("/parking-lot/keytop/"+service)) return false;
        var request = root.at("/requests/demoPost");
        var names = new HashSet<>(Set.of("parkId","ts","reqId","appId","serviceCode"));
        if (service.equals("getCarInoutInfo")) names.addAll(Set.of("pageIndex","pageSize","startTime","endTime"));
        var params = root.at("/pipelines/signMaterial/nodes/0/config/params");
        return root.path("requests").size() == 1 && "POST".equals(request.path("method").asText())
                && "{execution.baseUrl}{global.uriPath}".equals(request.path("url").asText())
                && PATHS.get(service).equals(root.at("/variables/uriPath/value").asText())
                && request.at("/replay/maxAttempts").asInt() == 1 && !request.at("/replay/allowAutomaticReplay").asBoolean(true)
                && params.size() == names.size() && names.stream().allMatch(k ->
                    ("execution."+k).equals(params.path(k).path("var").asText()))
                && "HASH".equals(root.at("/pipelines/digestKey/nodes/0/config/parts/1/sink").asText());
    }

    static void bind(RequestInputs inputs, String service, int appId, ObjectMapper json) {
        var values = inputs.values();
        var body = json.createObjectNode().put("appId",appId).put("parkId",Integer.parseInt(values.get("parkId")))
                .put("serviceCode",service).put("ts",Long.toString(System.currentTimeMillis()))
                .put("reqId",AuthBinding.nextRequestId());
        if (service.equals("getCarInoutInfo")) {
            body.put("pageIndex",1).put("pageSize",Integer.parseInt(values.remove("maxNum")));
            for (String name : List.of("startTime","endTime")) {
                try {
                    body.put(name,LocalDateTime.parse(values.get(name),TIME).format(TIME));
                } catch (DateTimeException invalid) {
                    throw new IllegalArgumentException("Invalid parking date");
                }
            }
        }
        body.fields().forEachRemaining(field -> values.put(field.getKey(),field.getValue().asText()));
        String serialized = body.toString();
        values.put("bodyPrefix",serialized.substring(0,serialized.length()-1)+",\"key\":\"");
        inputs.raw().addAll(values.keySet());
    }


}
