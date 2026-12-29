package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.util.Base64;

final class DocOcr {
    static URI origin(String value) {
        URI uri = URI.create(value);
        if (!"https".equals(uri.getScheme()) || uri.getHost()==null || uri.getUserInfo()!=null
                || !uri.getRawPath().isEmpty() || uri.getRawQuery()!=null || uri.getRawFragment()!=null)
            throw new IllegalArgumentException("Invalid file origin");
        return uri;
    }

    static void bind(ObjectMapper json, RequestInputs inputs, URI origin) {
        var data = inputs.objects().get("payload").path("data");
        var payload = json.createObjectNode();
        if (origin!=null) {
            URI file = URI.create(data.asText(""));
            if (!"https".equals(file.getScheme()) || !origin.getRawAuthority().equalsIgnoreCase(file.getRawAuthority())
                    || file.getRawPath().isEmpty() || file.getRawFragment()!=null) throw new IllegalArgumentException();
            payload.put("attachments",data.textValue());
        } else {
            String name = data.path("fileName").asText("");
            String encoded = data.path("fileBase64").asText("");
            if (name.isBlank() || name.equals(".") || name.equals("..") || name.contains("/") || name.contains("\\")
                    || name.contains(":") || name.chars().anyMatch(Character::isISOControl)
                    || Base64.getDecoder().decode(encoded).length==0) throw new IllegalArgumentException();
            payload.put("file_name",name).put("file_base64",encoded);
        }
        inputs.objects().put("payload",payload);
    }
}
