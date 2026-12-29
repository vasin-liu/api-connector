package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.util.function.Function;

final class GzPark {
    private enum Service {
        INSIDE("C10-00000009","S10-00000226","C10-00000329","S10-00001342"),
        OUTSIDE("C10-00000009","S10-00000227","C10-00000329","S10-00001343"),
        GAMES("C10-00000003","S10-00000261","C10-00000333","S10-00001372");
        final String outer, outerId, inner, innerId;
        Service(String outer,String outerId,String inner,String innerId) {
            this.outer=outer;
            this.outerId=outerId;
            this.inner=inner;
            this.innerId=innerId;
        }
    }

    private final Service service;
    private final String url, key, secret;

    GzPark(String prefix, Function<String,String> config) {
        service = switch(prefix) {
            case "gzparkinside." -> Service.INSIDE;
            case "gzparkoutside." -> Service.OUTSIDE;
            case "gzparkgames." -> Service.GAMES;
            default -> throw new IllegalArgumentException();
        };
        url = config.apply("target-url");
        URI target = URI.create(url);
        if (target.getHost()==null || target.getUserInfo()!=null || target.getFragment()!=null
                || !"https".equals(target.getScheme())) throw new IllegalArgumentException("Invalid parking target");
        key = service == Service.GAMES ? null : config.apply("app-key");
        secret = service == Service.GAMES ? null : config.apply("app-secret");
    }

    void bind(RequestInputs inputs) {
        var query = (ObjectNode)inputs.objects().get("payload");
        boolean games = service == Service.GAMES;
        String page = games ? "page" : "pageNum";
        if (!query.has(page)) query.put(page,1);
        if (!query.has("pageSize")) query.put("pageSize",games ? 100 : 100000);
        if (games) {
            if (!query.has("businessID")) query.put("businessID","zhtc_jgpt_qyh_tcc");
        } else query.put("method","queryPage").put("appKey",key).put("appSecret",secret);
        var header = JsonNodeFactory.instance.objectNode().put("Content-Type","application/json");
        var root = JsonNodeFactory.instance.objectNode().put("senderID",service.outer).put("serviceID",service.outerId);
        var outer = root.putObject("serviceDescript");
        outer.set("header",header);
        var inner = outer.putObject("data").put("senderID",service.inner).put("serviceID",service.innerId)
                .put("sign","").putObject("serviceDescript");
        inner.set("header",header);
        inner.putObject("data").put("header",header.toString()).put("body",query.toString()).put("url",url);
        inputs.objects().put("payload",root);
    }
}
