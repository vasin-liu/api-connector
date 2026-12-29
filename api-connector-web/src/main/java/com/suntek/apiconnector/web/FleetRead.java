package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.time.Clock;
import java.util.*;

final class FleetRead {
    static final String LOGIN = "/lsm/tokens/";
    private static final String API = "/lsm/external/nansha_public_security/";
    private static final Map<String,String> PATHS = Map.of(
            "/pony/vehicleBasicInfoList",API+"vehicle_basic_info",
            "/pony/vehicleStatusInfoList",API+"vehicle_status_info",
            "/pony/safetyOfficerInfoList",API+"safety_officer_info",
            "/pony/enterpriseInfo",API+"enterprise_info",
            "/pony/vehicleOverview",API+"vehicle_overview",
            "/pony/violationParkingEventInfoList",API+"violation_parking_event_info",
            "/pony/station",API+"station",
            "/pony/construction","/lsm/construction_area/",
            "/pony/trafficLight","/lsm/traffic_light/");

    static boolean direct(String path) {
        return path.equals("/pony/construction") || path.equals("/pony/trafficLight");
    }

    static boolean allows(URI target,String name) {
        if (LOGIN.equals(target.getRawPath()) && target.getRawQuery() == null)
            return "Content-Type".equalsIgnoreCase(name);
        if (!PATHS.containsValue(target.getRawPath())) throw new IllegalArgumentException("Unexpected fleet endpoint");
        return "token".equalsIgnoreCase(name);
    }

    static boolean valid(OperationRegistry.Operation op,JsonNode root) {
        var login = root.at("/requests/login");
        var business = root.at("/requests/track");
        return PATHS.containsKey(op.path()) && (direct(op.path()) ? "POST" : "GET").equals(op.method())
                && root.at("/session/loginBeforeBusiness").asBoolean() && root.path("requests").size() == 2
                && "POST".equals(login.path("method").asText()) && !login.has("query")
                && "{execution.baseUrl}{execution.loginPath}".equals(login.path("url").asText())
                && "{execution.loginBody}".equals(root.at("/flows/authentication/steps/0/input/object").asText())
                && "$.token".equals(root.at("/flows/authentication/steps/1/extract/from/jsonpath").asText())
                && "GET".equals(business.path("method").asText()) && !business.has("body")
                && ("{execution.baseUrl}"+PATHS.get(op.path())).equals(business.path("url").asText())
                && "session.token".equals(business.at("/headers/token/secretVar").asText());
    }

    static void prepare(RequestInputs inputs,String path,Clock clock) {
        if (!direct(path)) return;
        var body = inputs.objects().remove("payload");
        if (!path.equals("/pony/construction")) return;
        var values = inputs.values();
        values.put("region_name",body.path("region_name").asText("nansha"));
        values.put("current_timestamp",body.path("current_timestamp").asText(Long.toString(clock.millis())));
        values.put("from_id",body.path("from_id").asText("1"));
        values.put("limit",body.path("limit").asText("20"));
        for (String name : List.of("min_area","min_hours")) {
            if (!body.hasNonNull(name)) values.put(name,"");
            else {
                float value = body.get(name).floatValue();
                if (!Float.isFinite(value)) throw new IllegalArgumentException("Invalid filter");
                values.put(name,Float.toString(value));
            }
        }
    }
}
