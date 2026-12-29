package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.suntek.apiconnector.web.OperationRegistry.*;
import static org.junit.jupiter.api.Assertions.*;

class CatalogTest {
    @Test
    void rejectsProtocolDrift() throws Exception {
        var json = new ObjectMapper();
        var catalog = new WebApplication().catalog(json);
        var op = catalog.operations().stream().filter(o -> o.id().equals("fangwei.schedule")).findFirst().orElseThrow();
        var instance = catalog.instances().get(op.instance());
        try (var stream = getClass().getResourceAsStream(op.protocol())) {
            Object yaml = new org.yaml.snakeyaml.Yaml().load(stream);
            com.fasterxml.jackson.databind.JsonNode root = json.valueToTree(yaml);
            ProtocolCheck.check(op, instance, root);
            for (String path : List.of("/definition/id", "/variables/payload/type",
                    "/requests/schedule/method", "/flows/business/steps/0/input/object")) {
                var changed = root.deepCopy();
                int split = path.lastIndexOf('/');
                ((com.fasterxml.jackson.databind.node.ObjectNode) changed.at(path.substring(0, split)))
                        .put(path.substring(split + 1), "invalid");
                assertThrows(IllegalArgumentException.class, () -> ProtocolCheck.check(op, instance, changed));
            }
        }
    }

    private final Map<String, Instance> instances = Map.of("local", new Instance("pilot", new AuthProfile(Map.of(), java.util.Set.of(), null, null)));

    private Operation operation(String id, String instance, String variable) {
        return new Operation("/sample", instance, id, "/sample.yaml",
                List.of(new Parameter("input", variable, "输入")), new ObjectMapper().createObjectNode(),
                "GET", new Response("/status", List.of(new ObjectMapper().getNodeFactory().numberNode(0)),
                "/message", "/data", null, null, null, null, null, false, null, false, null, null, null, null, null));
    }

    @Test
    void rejectsAmbiguousOrUnsafeBindings() {
        Operation valid = operation("first", "local", "text");
        assertDoesNotThrow(() -> new Catalog(instances, List.of(valid)).validate());
        assertThrows(IllegalArgumentException.class, () -> new Catalog(instances,
                List.of(valid, operation("second", "local", "text"))).validate());
        assertThrows(IllegalArgumentException.class, () -> new Catalog(instances,
                List.of(operation("first", "missing", "text"))).validate());
        for (String key : List.of("baseUrl", "accessKey", "callId")) {
            assertThrows(IllegalArgumentException.class, () -> new Catalog(instances,
                    List.of(operation("first", "local", key))).validate());
        }
    }
}
