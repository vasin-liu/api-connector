package com.suntek.apiconnector.web;

import java.time.Clock;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class WebApplication {
    public static void main(String[] args) {
        SpringApplication.run(WebApplication.class, args);
    }

    @Bean
    OperationRegistry.Catalog catalog(com.fasterxml.jackson.databind.ObjectMapper mapper) throws java.io.IOException {
        return loadCatalog(mapper, "/operations.json", "/auth-profiles.json");
    }

    static OperationRegistry.Catalog loadCatalog(com.fasterxml.jackson.databind.ObjectMapper mapper,
                                                   String operations, String profiles) throws java.io.IOException {
        var reader = mapper.copy()
                .enable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .enable(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
        var catalog = (com.fasterxml.jackson.databind.node.ObjectNode)
                reader.readTree(WebApplication.class.getResource(operations));
        if (catalog.has("groups")) {
            var groups = catalog.remove("groups");
            if (!groups.isArray() || groups.isEmpty() || catalog.has("operations"))
                throw new IllegalArgumentException("Expected a nonempty operation group index");
            var merged = catalog.putArray("operations");
            for (var group : groups) {
                String path = group.asText();
                if (!path.matches("/operations/[a-z0-9-]+[.]json"))
                    throw new IllegalArgumentException("Invalid group path " + path);
                var entries = reader.readTree(WebApplication.class.getResource(path));
                if (!entries.isArray() || entries.isEmpty()) throw new IllegalArgumentException("Empty group " + path);
                entries.forEach(merged::add);
            }
        }
        var definitions = reader.readTree(WebApplication.class.getResource(profiles));
        for (var instance : catalog.required("instances")) {
            String name = instance.required("profile").asText();
            if (!definitions.hasNonNull(name)) throw new IllegalArgumentException("Unknown auth profile: " + name);
            ((com.fasterxml.jackson.databind.node.ObjectNode) instance).set("profile", definitions.get(name));
        }
        return reader.treeToValue(catalog, OperationRegistry.Catalog.class);
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

}
