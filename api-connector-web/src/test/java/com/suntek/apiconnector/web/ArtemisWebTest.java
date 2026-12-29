package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.StandardEnvironment;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.*;
import java.net.http.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static com.suntek.apiconnector.web.OperationRegistry.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class ArtemisWebTest {
    private static final String PATH = "/hikvision/park/remainSpaceNum";
    private static final String UPSTREAM = "/artemis/api/pms/v1/park/remainSpaceNum";
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private String base;

    static class TwoSites {
        @Bean @Primary
        Catalog sites(ObjectMapper json) throws Exception {
            Catalog source = new WebApplication().catalog(json);
            Operation op = source.operations().stream().filter(o -> PATH.equals(o.path())).findFirst().orElseThrow();
            Instance first = source.instances().get(op.instance());
            Instance second = new Instance("second", first.profile());
            return new Catalog(Map.of(op.instance(), first, "other", second), List.of(op,
                    new Operation("/other", "other", op.id(), op.protocol(), op.parameters(),
                            op.projection(), op.method(), op.response())));
        }
    }

    @Test
    void missingSecretStopsPublication() throws Exception {
        var env = new StandardEnvironment();
        env.getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource("test", Map.of(
                "artemis.enabled", "true", "artemis.token","test","artemis.base","http://127.0.0.1",
                "artemis.app-key","key","artemis.app-secret"," ","artemis.timeout-ms","1000")));
        assertThrows(IllegalArgumentException.class, () -> new OperationRegistry(json,
                java.time.Clock.systemUTC(),env,new TwoSites().sites(json)));
    }

    private HttpResponse<String> query(String path, String token, String park) throws Exception {
        String body = json.writeValueAsString(Map.of("parkSyscode",park,"appSecret","ignored"));
        return client.send(HttpRequest.newBuilder(URI.create(base + path))
                .header("Authorization","Bearer " + token).header("Content-Type","application/json")
                .header("X-Ca-Key","forged").header("X-Ca-Signature","forged")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(),HttpResponse.BodyHandlers.ofString());
    }

    record Call(String method, URI uri, Headers headers, byte[] body) {
        String verify(String key, String secret, String park) throws Exception {
            assertEquals("POST",method);
            assertEquals(UPSTREAM,uri.toString());
            assertEquals(Map.of("parkSyscode",park),new ObjectMapper().readValue(body,Map.class));
            assertNull(headers.getFirst("Authorization"));
            assertNull(headers.getFirst("X-Internal-Call"));
            assertEquals(key,headers.getFirst("X-Ca-Key"));
            assertEquals("*/*",headers.getFirst("Accept"));
            assertEquals("application/json;charset=UTF-8",headers.getFirst("Content-Type"));
            String digest = Base64.getEncoder().encodeToString(MessageDigest.getInstance("MD5").digest(body));
            assertEquals(digest,headers.getFirst("Content-MD5"));
            String nonce = headers.getFirst("X-Ca-Nonce");
            String timestamp = headers.getFirst("X-Ca-Timestamp");
            assertFalse(nonce.isBlank());
            assertTrue(Long.parseLong(timestamp) > 0);
            assertEquals("X-Ca-Key,X-Ca-Nonce,X-Ca-Timestamp",headers.getFirst("X-Ca-Signature-Headers"));
            String canonical = "POST\n*/*\n" + digest + "\napplication/json;charset=UTF-8\nX-Ca-Key:" + key
                    + "\nX-Ca-Nonce:" + nonce + "\nX-Ca-Timestamp:" + timestamp + "\n" + UPSTREAM;
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(UTF_8),"HmacSHA256"));
            assertEquals(Base64.getEncoder().encodeToString(mac.doFinal(canonical.getBytes(UTF_8))),
                    headers.getFirst("X-Ca-Signature"));
            return nonce;
        }
    }

    @Test
    void signedCalls() throws Exception {
        var calls = new CopyOnWriteArrayList<Call>();
        var status = new AtomicInteger(200);
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/", e -> {
            try (e) {
                calls.add(new Call(e.getRequestMethod(),e.getRequestURI(),e.getRequestHeaders(),
                        e.getRequestBody().readAllBytes()));
                if (status.get() == 504) {
                    try { Thread.sleep(3200); } catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
                }
                String echo = "{\"code\":\"1\",\"msg\":\"" + e.getRequestHeaders().getFirst("X-Ca-Signature") + "\"}";
                byte[] bytes = (status.get() == 201 ? echo : status.get() == 200 ? """
                        {"code":"0","msg":"ok","data":[{"leftPlace":2,"extra":1}]}
                        """ : "secret-one").getBytes(UTF_8);
                e.sendResponseHeaders(status.get() == 201 ? 200 : status.get(),bytes.length);
                e.getResponseBody().write(bytes);
            }
        });
        server.start();
        String upstream = "http://127.0.0.1:" + server.getAddress().getPort();
        try (client; var ctx = new SpringApplicationBuilder(WebApplication.class,TwoSites.class)
                .run("--server.port=0","--artemis.enabled=true","--artemis.base="+upstream,
                        "--artemis.token=first","--artemis.app-key=key+one","--artemis.app-secret=secret-one",
                        "--artemis.timeout-ms=1800","--second.base="+upstream,"--second.token=other",
                        "--second.app-key=key-two","--second.app-secret=secret-two","--second.timeout-ms=1800")) {
            base = "http://127.0.0.1:" + ((ServletWebServerApplicationContext)ctx).getWebServer().getPort();
            assertEquals(401,query(PATH,"other","a").statusCode());
            assertTrue(calls.isEmpty());
            String park = "中文\" +";
            var result = query(PATH,"first",park);
            assertEquals(200,result.statusCode());
            assertEquals(json.readTree("[{\"leftPlace\":2}]"),json.readTree(result.body()).get("data"));
            String nonce = calls.getFirst().verify("key+one","secret-one",park);
            assertEquals(200,query("/other","other","b").statusCode());
            calls.get(1).verify("key-two","secret-two","b");
            assertEquals(200,query(PATH,"first",park).statusCode());
            assertNotEquals(nonce,calls.get(2).verify("key+one","secret-one",park));
            for (int code : List.of(201,401,503,504)) {
                status.set(code);
                int before = calls.size();
                var failure = query(PATH,"first","z");
                assertEquals(code == 504 ? 504 : 502, failure.statusCode());
                assertFalse(failure.body().contains("secret-one"));
                assertEquals(before+1,calls.size());
            }
        } finally {
            server.stop(0);
        }
    }
}
