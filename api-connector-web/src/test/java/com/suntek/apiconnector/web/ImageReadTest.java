package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;

import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ImageReadTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private HttpServer stub;
    private ServletWebServerApplicationContext app;
    private String base;
    private volatile byte[] reply,body;
    private volatile String method;
    private volatile com.sun.net.httpserver.Headers headers;
    private final List<URI> calls = new CopyOnWriteArrayList<>();

    @BeforeAll void start() throws Exception {
        stub = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        stub.createContext("/",exchange -> {
            try (exchange) {
                calls.add(exchange.getRequestURI());
                headers = exchange.getRequestHeaders();
                body = exchange.getRequestBody().readAllBytes();
                method = exchange.getRequestMethod();
                exchange.sendResponseHeaders(200,reply.length);
                exchange.getResponseBody().write(reply);
            }
        });
        stub.start();
        String origin = "http://127.0.0.1:"+stub.getAddress().getPort();
        app = (ServletWebServerApplicationContext)new SpringApplicationBuilder(WebApplication.class)
                .run("--server.port=0","--pilot.enabled=false","--hikimage.enabled=true","--hikimage.token=event",
                        "--hikimage.app-key=local-key","--hikimage.app-secret=local-secret","--hikimage.base="+origin,
                        "--pmsimage.enabled=true","--pmsimage.token=vehicle","--pmsimage.app-key=local-key",
                        "--pmsimage.app-secret=local-secret","--pmsimage.base="+origin);
        base = "http://127.0.0.1:"+app.getWebServer().getPort()+"/hikvision/";
    }

    @AfterAll void stop() {
        if (app!=null) app.close();
        if (stub!=null) stub.stop(0);
        client.close();
    }

    private HttpResponse<byte[]> send(String route,String token,String input) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create(base+route)).timeout(Duration.ofSeconds(20))
                .header("Authorization","Bearer "+token).header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(input)).build(),HttpResponse.BodyHandlers.ofByteArray());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "eventService/getEventImage,event,/artemis/api/mpc/v1/events/image",
        "pms/getVehicleImage,vehicle,/ImageServer/camera/demo.jpg",
        "pms/getVehicleImageV35,vehicle,/ImageServerV35"
    })
    void read(String route,String token,String path) throws Exception {
        boolean event = token.equals("event"), file = path.endsWith(".jpg");
        calls.clear();
        String input = event ? "{\"aswSyscode\":\"demo\",\"picUri\":\"/pic/1\"}" :
                file ? "{\"filePath\":\"camera/demo.jpg\"}" : "{\"uniqueNo\":\"demo\",\"picType\":2}";
        assertEquals(401,send(route,"bad",input).statusCode());
        assertEquals(400,send(route,token,"{}").statusCode());
        if (file) for (var attack : List.of("../demo.jpg","%2e%2e/pic","//example.invalid/pic","a?token=test"))
            assertEquals(400,send(route,token,"{\"filePath\":\""+attack+"\"}").statusCode());
        assertTrue(calls.isEmpty());
        var bytes = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2,2,java.awt.image.BufferedImage.TYPE_INT_RGB),
                event?"png":"jpg",bytes);
        reply = bytes.toByteArray();
        var response = send(route,token,input);
        assertEquals(200,response.statusCode());
        assertArrayEquals(reply,response.body());
        assertEquals(event?"image/png":"image/jpeg",response.headers().firstValue("Content-Type").orElseThrow());
        assertEquals("no-store",response.headers().firstValue("Cache-Control").orElseThrow());
        assertEquals(1,calls.size());
        assertEquals(path,calls.getFirst().getPath());
        assertEquals(file?"GET":"POST",method);
        assertNull(headers.getFirst("Authorization"));
        var digest = java.security.MessageDigest.getInstance("MD5");
        if (event) {
            assertEquals(json.readTree(input),json.readTree(body));
            String canonical = "POST\n*/*\n"+Base64.getEncoder().encodeToString(digest.digest(body))
                    +"\napplication/json;charset=UTF-8\nX-Ca-Key:local-key\nX-Ca-Nonce:"+headers.getFirst("X-Ca-Nonce")
                    +"\nX-Ca-Timestamp:"+headers.getFirst("X-Ca-Timestamp")+"\n"+path;
            var mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec("local-secret".getBytes(UTF_8),"HmacSHA256"));
            assertEquals(Base64.getEncoder().encodeToString(mac.doFinal(canonical.getBytes(UTF_8))),headers.getFirst("X-Ca-Signature"));
        } else {
            String signed = file ? "{\"appkey\":\"local-key\"}" : "{\"appkey\":\"local-key\",\"uniqueNo\":\"demo\",\"picType\":2}";
            assertEquals(file?"":signed,new String(body,UTF_8));
            assertEquals("token="+HexFormat.of().withUpperCase().formatHex(digest.digest((path+signed+"local-secret").getBytes(UTF_8))),
                    calls.getFirst().getRawQuery());
        }
        reply = "{\"error\":\"not an image\"}".getBytes(UTF_8);
        assertEquals(502,send(route,token,input).statusCode());
        assertEquals(2,calls.size());
    }
}
