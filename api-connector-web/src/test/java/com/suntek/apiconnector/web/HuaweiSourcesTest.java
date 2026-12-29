package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import static org.junit.jupiter.api.Assertions.*;

class HuaweiSourcesTest {
    @Test void configuredCodesOnly() throws Exception {
        try (var app = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--server.address=127.0.0.1","--pilot.enabled=false",
                        "--huawei-sources.enabled=true","--huawei-sources.token=local-reader","--huawei-sources.codes=H2,H1");
             var client = HttpClient.newHttpClient()) {
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+app.getWebServer().getPort()
                    +"/huawei/getCode3rdList?codes=override")).timeout(Duration.ofSeconds(10));
            assertEquals(401,client.send(request.build(),HttpResponse.BodyHandlers.discarding()).statusCode());
            var response = client.send(request.header("Authorization","Bearer local-reader").build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200,response.statusCode());
            assertEquals("[\"H2\",\"H1\"]",response.body());
        }
    }

    @Test void refusesInvalidConfiguration() {
        var env = new org.springframework.core.env.StandardEnvironment();
        env.getPropertySources().remove("systemProperties");
        env.getPropertySources().remove("systemEnvironment");
        var config = new java.util.HashMap<String,Object>();
        config.put("huawei-sources.enabled","true");
        env.getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource("fixture",config));
        assertThrows(IllegalStateException.class,() -> HuaweiSources.load(env));
        config.put("huawei-sources.token","reader");
        for (String codes : new String[]{"","A,,B","reader","https://invalid.example"})
            assertThrows(IllegalArgumentException.class,() -> {
                config.put("huawei-sources.codes",codes);
                HuaweiSources.load(env);
            });
    }
}
