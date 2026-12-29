package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import static org.junit.jupiter.api.Assertions.*;

class LocalHealthTest {
    @Test void localProbeWithoutVendorCredentials() throws Exception {
        try (var app = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--server.address=127.0.0.1","--pilot.enabled=false");
             var client = HttpClient.newHttpClient()) {
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+app.getWebServer().getPort()+"/healthz"))
                    .timeout(Duration.ofSeconds(10));
            long start = System.currentTimeMillis();
            var response = client.send(request.GET().build(),HttpResponse.BodyHandlers.ofString());
            assertEquals(200,response.statusCode());
            var body = new ObjectMapper().readTree(response.body());
            assertEquals("200",body.path("code").textValue());
            assertEquals("处理成功",body.path("message").textValue());
            assertTrue(body.path("timestamp").longValue() >= start);
            assertEquals(3,body.size());
            assertFalse(body.has("data"));
            var disabled = HttpRequest.newBuilder(request.build().uri().resolve("/huawei/getCode3rdList")).build();
            assertEquals(404,client.send(disabled,HttpResponse.BodyHandlers.discarding()).statusCode());
            var post = client.send(request.POST(HttpRequest.BodyPublishers.noBody()).build(),HttpResponse.BodyHandlers.discarding());
            assertTrue(post.statusCode() == 404 || post.statusCode() == 405);
        }
    }
}
