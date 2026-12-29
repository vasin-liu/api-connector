package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.TextNode;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import static com.suntek.apiconnector.web.OperationRegistry.*;

/** Rebuild feature paths from validated components before attaching the map-service token. */
final class FeatureRead {
    private static final String ROOT = "/iserver/services/data-HDJTLH/rest/data/datasources/";
    private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{N}_ -]+");
    private static final Pattern ITEM = Pattern.compile(Pattern.quote(ROOT)
            + "([^/]+)/datasets/([^/]+)/features/([0-9]+(?:\\.json)?)");
    private static final List<String> RANGE = List.of("bigType", "smallType", "fromIndex", "toIndex");

    static boolean enabled(AuthProfile profile) {
        return profile.credentials().containsKey("featureToken");
    }

    static boolean valid(Operation op, AuthProfile profile, JsonNode root) {
        var steps = root.at("/flows/business/steps");
        var request = root.at("/requests/read");
        var query = request.path("query");
        var names = op.parameters().stream().map(Parameter::name).toList();
        boolean range = names.equals(RANGE);
        if (!range && !names.equals(List.of("url"))) return false;
        for (var p : op.parameters()) {
            if (p.source() != Source.QUERY || !p.name().equals(p.variable()) || p.query() == null
                    || p.query().optional() || p.query().defaultValue() != null
                    || p.query().integer() != p.name().endsWith("Index")) return false;
        }
        return profile.credentials().size() == 1 && profile.credentials().get("featureToken").queryEncoded()
                && profile.headers().isEmpty() && profile.signature() == null && profile.session() == null
                && op.method().equals("GET") && !root.has("authentication")
                && steps.size() == 2 && root.path("requests").size() == 1
                && "featureToken.value".equals(steps.at("/0/assign/execution.featureToken/credential").asText())
                && "read".equals(steps.at("/1/request").asText())
                && "GET".equals(request.path("method").asText()) && !request.has("body")
                && "{execution.baseUrl}{execution.featurePath}".equals(request.path("url").asText())
                && request.path("headers").size() == 1
                && "{execution.callId}".equals(request.at("/headers/X-Internal-Call").asText())
                && "execution.featureToken".equals(query.at("/token/secretVar").asText())
                && "QUERY".equals(query.at("/token/sink").asText())
                && query.size() == (range ? 3 : 1)
                && (!range || "{execution.fromIndex}".equals(query.path("fromIndex").asText())
                        && "{execution.toIndex}".equals(query.path("toIndex").asText()))
                && request.at("/replay/maxAttempts").asInt() == 1
                && !request.at("/replay/allowAutomaticReplay").asBoolean(true);
    }

    private static String segment(String value) {
        if (value == null || value.isBlank() || !NAME.matcher(value).matches())
            throw new IllegalArgumentException("Invalid dataset");
        return OperationExecutor.encode(value);
    }

    private static String dataset(String source, String name) {
        return ROOT + segment(source) + "/datasets/" + segment(name);
    }

    private static String item(URI origin, String link) {
        if (link == null) throw new IllegalArgumentException("Missing feature URI");
        URI uri = URI.create(link);
        if (uri.isOpaque() || uri.getRawQuery() != null || uri.getRawFragment() != null
                || uri.getRawUserInfo() != null || link.startsWith("//")
                || uri.isAbsolute() && (!origin.getScheme().equalsIgnoreCase(uri.getScheme())
                    || !origin.getHost().equalsIgnoreCase(uri.getHost()) || origin.getPort() != uri.getPort())
                || !uri.isAbsolute() && uri.getRawAuthority() != null
                || uri.getRawPath().matches("(?i).*%2f.*"))
            throw new IllegalArgumentException("Invalid feature URI");
        var match = ITEM.matcher(uri.getPath());
        if (!match.matches()) throw new IllegalArgumentException("Invalid feature path");
        return dataset(match.group(1), match.group(2)) + "/features/" + match.group(3);
    }

    static void bind(URI origin, RequestInputs inputs) {
        var values = inputs.values();
        String path;
        if (values.containsKey("url")) {
            path = item(origin, values.remove("url"));
        } else {
            int from = Integer.parseInt(values.get("fromIndex"));
            int to = Integer.parseInt(values.get("toIndex"));
            if (from < 0 || to < from) throw new IllegalArgumentException("Invalid feature range");
            path = dataset(values.remove("bigType"), values.remove("smallType")) + "/features.json";
        }
        values.put("featurePath", path);
        inputs.raw().add("featurePath");
    }

    static JsonNode response(ObjectMapper json, URI origin, AuthBinding auth, RequestInputs inputs, JsonNode body) {
        if (body == null || !body.isObject() || body.hasNonNull("error") || body.path("succeed").isBoolean()
                && !body.path("succeed").asBoolean() || auth.echoed(body))
            throw new IllegalArgumentException("Invalid feature result");
        // The service can include the escaped query string in attributes as well as in links.
        String wire = body.toString();
        if (wire.indexOf('%') >= 0) {
            String encoded = wire.replace("+", "%2B").replaceAll("%(?![0-9A-Fa-f]{2})", "%25");
            if (auth.echoed(TextNode.valueOf(URLDecoder.decode(encoded, StandardCharsets.UTF_8))))
                throw new IllegalArgumentException("Encoded credential in feature response");
        }
        if (inputs.values().containsKey("fromIndex")) {
            var children = body.path("childUriList");
            if (!children.isArray() || !body.path("featureCount").isIntegralNumber()
                    || body.path("featureCount").asLong() < children.size()
                    || !body.path("startIndex").isIntegralNumber() || body.path("startIndex").asLong() < 0)
                throw new IllegalArgumentException("Invalid feature list");
            for (var child : children) item(origin, child.textValue());
        } else if (!body.path("ID").isIntegralNumber() || !body.path("fieldNames").isArray()
                || !body.path("fieldValues").isArray()
                || body.path("fieldNames").size() != body.path("fieldValues").size()) {
            throw new IllegalArgumentException("Invalid feature attributes");
        }
        return json.createObjectNode().put("ok", true).set("data", body);
    }
}
