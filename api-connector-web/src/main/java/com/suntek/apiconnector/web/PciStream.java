package com.suntek.apiconnector.web;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.suntek.apiconnector.core.http.ResponseBody;
import com.suntek.apiconnector.transport.RawHttpResponse;
import org.springframework.web.servlet.function.ServerResponse;
import java.io.*;
import java.net.http.*;
import java.nio.channels.Channels;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import static java.nio.charset.StandardCharsets.UTF_8;

final class PciStream implements AutoCloseable {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final String authorization;
    private final Map<String,CompletableFuture<HttpResponse<InputStream>>> calls = new ConcurrentHashMap<>();

    PciStream(String authorization) {
        this.authorization = authorization;
    }

    static JsonNode prepare(JsonNode input) {
        var body = (ObjectNode)input;
        Map.of("maxTokens","max_tokens","majorName","major_name","questionId","question_id")
                .forEach((source,target) -> {
                    if (body.has(source)) body.set(target,body.remove(source));
                });
        var defaults = JSON.createObjectNode().put("max_tokens",2048).put("topP",0.8).put("topK",30)
                .put("temperature",0.2).put("repetitionPenalty",1.2).put("qaThreshold",0.82)
                .put("isIntentRecognition",true);
        defaults.fields().forEachRemaining(f -> { if (!body.has(f.getKey())) body.set(f.getKey(),f.getValue()); });
        return body;
    }

    void reserve(String id) {
        calls.put(id,new CompletableFuture<>());
    }

    RawHttpResponse send(HttpClient client,HttpRequest raw,String id) {
        if (!"/api/gpt/retrieve/stream".equals(raw.uri().getRawPath()) || raw.uri().getRawQuery()!=null
                || !"POST".equals(raw.method())) throw new IllegalArgumentException();
        var request = HttpRequest.newBuilder(raw,(k,v) -> true).setHeader("Authorization",authorization)
                .setHeader("Accept","text/event-stream").build();
        var future = calls.computeIfPresent(id,(key,old) -> client.sendAsync(request,HttpResponse.BodyHandlers.ofInputStream()));
        if (future==null) throw new CancellationException();
        try {
            var response = future.get();
            var type = response.headers().firstValue("Content-Type");
            if (response.statusCode()!=200 || !"text/event-stream".equalsIgnoreCase(type.orElse("").split(";")[0].trim()))
                throw new IllegalArgumentException("Invalid upstream event stream");
            return new RawHttpResponse(200,Map.of(),new ResponseBody.StreamBody(Channels.newChannel(response.body()),type),true);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new CancellationException();
        } catch (ExecutionException failure) {
            throw new UncheckedIOException(new IOException("Stream unavailable"));
        }
    }

    ServerResponse forward(String id,ResponseBody.StreamBody body) {
        return ServerResponse.sse(sink -> {
            sink.onComplete(() -> release(id)).onTimeout(() -> release(id)).onError(error -> release(id));
            Thread.startVirtualThread(() -> {
                try (var reader = new BufferedReader(Channels.newReader(body.channel(),UTF_8.newDecoder(),8192))) {
                    var event = new StringBuilder();
                    var line = new StringBuilder();
                    for (int c; (c=reader.read())!=-1;) {
                        if (c=='\r') continue;
                        if (c!='\n') {
                            if (line.length()+event.length()>=1048576) throw new IOException();
                            line.append((char)c);
                            continue;
                        }
                        if (line.isEmpty() && !event.isEmpty()) {
                            String data = event.toString().strip();
                            if ("[DONE]".equals(data)) { event.setLength(0); break; }
                            if (!data.isEmpty()) sink.send(map(data).toString());
                            event.setLength(0);
                        } else if (line.toString().startsWith("data:")) {
                            event.append(line.substring(5)).append('\n');
                        }
                        line.setLength(0);
                    }
                    if (!line.isEmpty() || !event.isEmpty()) throw new IOException();
                    sink.complete();
                } catch (Exception error) {
                    sink.error(new IOException("Retrieval stream interrupted"));
                } finally {
                    release(id);
                }
            });
        },Duration.ofMinutes(5));
    }

    private JsonNode map(String data) throws IOException {
        var chunk = JSON.readTree(data);
        if (chunk==null || !chunk.isObject() || chunk.hasNonNull("error")) throw new IOException();
        var output = JSON.createObjectNode();
        for (String key : List.of("uuid","suggestion_question","reference_context")) {
            if (!chunk.hasNonNull(key)) continue;
            var field = chunk.get(key);
            String target = switch (key) {
                case "reference_context" -> "referenceContent";
                case "suggestion_question" -> "suggestionQuestion";
                default -> key;
            };
            if (key.equals("reference_context")) {
                if (!field.isArray()) throw new IOException();
                for (var item : field) if (!item.isTextual()) throw new IOException();
            } else if (!field.isTextual()) throw new IOException();
            output.set(target,field);
        }
        var content = chunk.at("/choices/0/message/content");
        if (content.isTextual()) output.set("content",content);
        if (output.isEmpty() || output.toString().contains(authorization)
                || output.toString().contains(authorization.substring(authorization.indexOf(' ')+1))) throw new IOException();
        return output;
    }

    void release(String id) {
        var future = calls.remove(id);
        if (future==null) return;
        future.thenAccept(response -> {
            try { response.body().close(); } catch (IOException ignored) { }
        });
        future.cancel(true);
    }

    @Override public void close() {
        calls.keySet().forEach(this::release);
    }
}
