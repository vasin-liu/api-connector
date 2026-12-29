package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;

import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.util.Base64;

import static java.nio.charset.StandardCharsets.UTF_8;

/** Decode only. The signed image location must never be fetched or logged by this host. */
final class ScreenshotUrl {
    private ScreenshotUrl() {}

    static String decode(JsonNode data) {
        try {
            if (!data.isTextual()) throw new IllegalArgumentException();
            String query = URI.create(data.textValue()).getRawQuery();
            if (query == null) throw new IllegalArgumentException();
            String encoded = null;
            for (String pair : query.split("&")) {
                if (!pair.startsWith("i=")) continue;
                if (encoded != null) throw new IllegalArgumentException();
                encoded = pair.substring(2);
            }
            if (encoded == null || encoded.isEmpty()) throw new IllegalArgumentException();
            var bytes = Base64.getDecoder().decode(encoded);
            String location = UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            URI target = URI.create(location);
            if (target.getHost() == null || target.getRawUserInfo() != null
                    || !("https".equalsIgnoreCase(target.getScheme()) || "http".equalsIgnoreCase(target.getScheme())))
                throw new IllegalArgumentException();
            return location;
        } catch (IllegalArgumentException | CharacterCodingException invalid) {
            throw new IllegalArgumentException("Invalid screenshot location");
        }
    }
}
