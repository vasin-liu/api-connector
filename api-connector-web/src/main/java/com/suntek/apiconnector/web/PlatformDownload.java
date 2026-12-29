package com.suntek.apiconnector.web;

import java.io.IOException;
import java.net.URLEncoder;
import java.net.http.HttpHeaders;
import java.util.*;
import org.springframework.http.ContentDisposition;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.function.ServerResponse;
import static java.nio.charset.StandardCharsets.UTF_8;

final class PlatformDownload {
    static final String PATH = "/mdiap-app/DataAsset/Traffic/DownloadResTableData";

    static void rejectEcho(Map<String,List<String>> request, HttpHeaders headers, byte[] bytes) {
        String token = SupportGps.header(request,"x_auth_token");
        if (token.isBlank() || headers.firstValue("Content-Disposition").orElse("").contains(token)
                || headers.firstValue("Content-Type").orElse("").contains(token))
            throw new IllegalArgumentException();
        byte[] secret = token.getBytes(UTF_8);
        for (int i=0; i<=bytes.length-secret.length; i++)
            if (bytes[i]==secret[0] && Arrays.equals(bytes,i,i+secret.length,secret,0,secret.length))
                throw new IllegalArgumentException();
    }

    static ServerResponse response(OperationExecutor.ExecutedResponse file) throws IOException {
        var headers = file.headers();
        var type = MediaType.parseMediaType(headers.firstValue("Content-Type").orElseThrow(IOException::new));
        var name = ContentDisposition.parse(headers.firstValue("Content-Disposition").orElseThrow(IOException::new))
                .getFilename();
        if (name==null || name.isBlank() || name.contains("/") || name.contains("\\")
                || name.chars().anyMatch(Character::isISOControl) || !type.isConcrete()
                || type.getSubtype().endsWith("json") || type.isCompatibleWith(MediaType.TEXT_HTML))
            throw new IOException();
        return ServerResponse.ok().contentType(type).header("Content-Disposition",
                "attachment;fileName=\""+URLEncoder.encode(name,UTF_8)+"\"").body(file.bytes());
    }
}
