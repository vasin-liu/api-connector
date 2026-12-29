package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.web.servlet.function.ServerRequest;
import java.time.LocalDateTime;
import java.time.format.*;
import java.util.*;

final class UnitRead {
    private static final Map<String,String> TARGETS = Map.of("/jingyi/unitinfo","Unitinfo",
            "/jingyi/policeinfo","Policeinfo","/jingyi/videoinfo","Videoinfo");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final Map<String,String> VIDEO = Map.of("jyXm","jy_xm","pssjStart","pssj_start",
            "pssjEnd","pssj_end","scsjStart","scsj_start","scsjEnd","scsj_end");

    static boolean valid(OperationRegistry.Operation op,JsonNode root) {
        var request = root.at("/requests/schedule");
        return "JINGYI".equals(op.instance()) && TARGETS.containsKey(op.path()) && "POST".equals(op.method())
                && root.path("requests").size()==1 && "POST".equals(request.path("method").asText())
                && ("{execution.baseUrl}/joinApi/"+TARGETS.get(op.path())+".php").equals(request.path("url").asText())
                && request.path("query").size()==2 && request.path("headers").size()==2
                && "execution.unitSecret".equals(request.at("/query/authKey/secretVar").asText())
                && "QUERY".equals(request.at("/query/authKey/sink").asText())
                && "{execution.unitcode}".equals(request.at("/query/unitcode/template").asText())
                && "unitSecret.value".equals(root.at("/flows/business/steps/0/assign/execution.unitSecret/credential").asText())
                && "{execution.payload}".equals(root.at("/flows/business/steps/1/input/object").asText())
                && !request.at("/replay/allowAutomaticReplay").asBoolean(true)
                && request.at("/replay/maxAttempts").asInt()==1;
    }

    static void bind(OperationRegistry.Operation op,RequestInputs inputs,ServerRequest request) {
        String unit = request.servletRequest().getParameter("unitcode");
        if (unit==null || unit.isBlank()) throw new IllegalArgumentException();
        inputs.values().put("unitcode",unit);
        if (!op.path().equals("/jingyi/videoinfo")) return;
        var body = (ObjectNode)inputs.objects().get("payload");
        VIDEO.forEach((key,wire) -> {
            if (!body.has(key)) return;
            if (!key.equals("jyXm")) {
                try { LocalDateTime.parse(body.get(key).asText(),DATE); }
                catch (DateTimeParseException invalid) { throw new IllegalArgumentException("Invalid event date"); }
            }
            body.set(wire,body.remove(key));
        });
    }
}
