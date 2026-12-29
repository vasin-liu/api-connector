package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.io.IOException;
import java.io.StringReader;
import java.time.*;
import java.time.format.*;
import java.util.*;
import javax.xml.stream.*;
import org.springframework.web.servlet.function.ServerRequest;

final class GzGateway {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final String SERVICE = "http://service.whole.qx.com";
    private static final String MODEL = "http://model.whole.qx.com/xsd";
    private static final Map<String,String> TYPES = Map.ofEntries(
            Map.entry("00","晴"),
            Map.entry("01","多云"),
            Map.entry("02","阴"),
            Map.entry("03","阵雨"),
            Map.entry("04","雷阵雨"),
            Map.entry("05","冰雹"),
            Map.entry("06","雨夹雪"),
            Map.entry("07","小雨"),
            Map.entry("08","中雨"),
            Map.entry("09","大雨"),
            Map.entry("10","暴雨"),
            Map.entry("11","大暴雨"),
            Map.entry("12","特大暴雨"),
            Map.entry("13","阵雪"),
            Map.entry("14","小雪"),
            Map.entry("15","中雪"),
            Map.entry("16","大雪"),
            Map.entry("17","暴雪"),
            Map.entry("18","雾"),
            Map.entry("19","冻雨"),
            Map.entry("20","沙尘暴"),
            Map.entry("21","小到中雨"),
            Map.entry("22","中到大雨"),
            Map.entry("23","大到暴雨"),
            Map.entry("24","暴雨到大暴雨"),
            Map.entry("25","大暴雨到特大暴雨"),
            Map.entry("26","小到中雪"),
            Map.entry("27","中到大雪"),
            Map.entry("28","大到暴雪"),
            Map.entry("29","浮尘"),
            Map.entry("30","扬沙"),
            Map.entry("31","强沙尘暴"),
            Map.entry("53","霾"));
    private final boolean login;
    private final String account, password;

    GzGateway(String prefix, java.util.function.Function<String,String> config) {
        login = "gzgwlogin.".equals(prefix);
        account = config.apply("account");
        password = config.apply("password");
    }

    void bind(RequestInputs inputs, ServerRequest request) {
        if (!login) {
            String date = request.param("date").orElse("");
            try {
                if (!date.isBlank()) LocalDate.parse(date);
            } catch (DateTimeException invalid) {
                throw new IllegalArgumentException("Invalid forecast day");
            }
        }
        var root = JsonNodeFactory.instance.objectNode().put("senderID",login ? "C10-00000020" : "C10-00000011")
                .put("serviceID",login ? "S10-00000144" : "S10-00000069");
        var outer = root.putObject("serviceDescript");
        var nested = outer.putObject("data").put("senderID","C10-00000003")
                .put("serviceID",login ? "S10-00001289" : "S10-00001277");
        var inner = nested.putObject("serviceDescript");
        if (login) {
            nested.put("sign","");
            for (var layer : List.of(outer,inner))
                layer.put("serviceName","").put("serviceMethod","POST").putObject("header").put("Content-Type","application/json");
            inner.putObject("data").put("userNameOrEmailAddress",account).put("passWord",password);
        } else {
            var query = JsonNodeFactory.instance.objectNode().put("interfaceId","SEVENDAYSFORECAST")
                    .put("account",account).put("pwd",password);
            inner.putObject("data").put("param","json="+query);
        }
        inputs.objects().put("payload",root);
    }

    private static String content(String wire) throws IOException {
        var factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD,false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES,false);
        try {
            var reader = factory.createXMLStreamReader(new StringReader(wire));
            try {
                String code = null, content = null;
                int depth = 0;
                while (reader.hasNext()) {
                    int event = reader.next();
                    if (event==XMLStreamConstants.DTD) throw new IOException("DTD prohibited");
                    if (event==XMLStreamConstants.END_ELEMENT) depth--;
                    if (event!=XMLStreamConstants.START_ELEMENT) continue;
                    depth++;
                    if (depth<3) reader.require(event,SERVICE,depth==1 ? "getDataResponse" : "return");
                    else {
                        reader.require(event,MODEL,null);
                        String key = reader.getLocalName();
                        String value = reader.getElementText();
                        depth--;
                        if ("code".equals(key)) code = value;
                        if ("content".equals(key)) content = value;
                    }
                }
                if (!"0000".equals(code) || content==null) throw new IOException("Invalid forecast");
                return content;
            } finally {
                reader.close();
            }
        } catch (XMLStreamException invalid) {
            throw new IOException("Invalid forecast XML");
        }
    }

    static JsonNode forecast(ObjectMapper json,String wire,ServerRequest request,Clock clock,JsonNode schema) throws IOException {
        var rows = json.readTree(content(wire));
        if (rows==null || !rows.isArray()) throw new IOException("Missing forecast");
        String date = request.param("date").orElse("");
        String time = request.param("ftime").orElse("");
        String area = request.param("area").orElse("");
        String icon = LocalTime.now(clock.withZone(ZONE)).getHour()<=12 ? "f12icon" : "l12icon";
        var output = json.createArrayNode();
        for (var source : rows) {
            if (!source.isObject()) throw new IOException("Invalid forecast row");
            var item = json.createObjectNode();
            schema.fieldNames().forEachRemaining(key -> {
                var value = source.path(key.toUpperCase(Locale.ROOT));
                if (value.isTextual() || value.isNumber()) item.put(key,value.asText());
            });
            if (item.isEmpty()) throw new IOException("Empty forecast row");
            if (item.has("rtime")) {
                try {
                    var raw = source.path("RTIME");
                    var stamp = raw.isIntegralNumber() ? LocalDateTime.ofInstant(Instant.ofEpochMilli(raw.asLong()),ZONE)
                            : LocalDateTime.parse(raw.asText(),TIME);
                    item.put("rtime",stamp.format(TIME));
                } catch (DateTimeException invalid) {
                    throw new IOException("Invalid forecast date");
                }
            }
            if (!date.isBlank() && !item.path("rtime").asText().startsWith(date)
                    || !time.isBlank() && !item.path("ftime").asText().equals(time)
                    || !area.isBlank() && !item.path("area").asText().contains(area)) continue;
            if (item.has(icon)) {
                String code = item.path(icon).asText();
                item.put("weatherType",code);
                if (TYPES.containsKey(code)) item.put("weatherTypeView",TYPES.get(code));
            }
            output.add(item);
        }
        return output;
    }
}
