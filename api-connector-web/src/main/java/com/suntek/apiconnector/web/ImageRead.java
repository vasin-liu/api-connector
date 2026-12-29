package com.suntek.apiconnector.web;

import java.util.Arrays;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.function.ServerResponse;

final class ImageRead {
    private static final byte[] PNG = {(byte)137,80,78,71,13,10,26,10};
    static ServerResponse response(byte[] bytes,boolean event) {
        if (bytes.length<12 || bytes.length>16*1024*1024) return ServerResponse.status(502).build();
        MediaType type;
        if (bytes[0]==-1 && bytes[1]==-40 && bytes[2]==-1 && bytes[bytes.length-2]==-1 && bytes[bytes.length-1]==-39)
            type = MediaType.IMAGE_JPEG;
        else if (event && Arrays.equals(bytes,0,8,PNG,0,8)) type = MediaType.IMAGE_PNG;
        else return ServerResponse.status(502).build();
        return ServerResponse.ok().contentType(type).header("Cache-Control","no-store")
                .header("X-Content-Type-Options","nosniff").body(bytes);
    }
}
