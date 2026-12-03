package com.xupertv.plus.tv;
import java.net.*;
import java.io.IOException;
final class ImagePolicy {
    static URL validate(String source) throws IOException {
        if (source == null || source.length() > 4096) throw new IOException("Invalid URL");
        URL url = new URL(source);
        if (!(url.getProtocol().equals("https") || url.getProtocol().equals("http")) || url.getUserInfo() != null) throw new IOException("Invalid URL");
        for (InetAddress address : InetAddress.getAllByName(url.getHost())) {
            byte[] bytes = address.getAddress();
            boolean ipv4Private = bytes.length == 4 && ((bytes[0] & 0xFF) == 0 || ((bytes[0] & 0xFF) == 100 && (bytes[1] & 0xC0) == 64));
            boolean ipv6Ula = bytes.length == 16 && (bytes[0] & 254) == 252;
            if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress() || address.isSiteLocalAddress() || address.isMulticastAddress() || ipv4Private || ipv6Ula) throw new IOException("Private address");
        }
        return url;
    }
    static String mime(byte[] b) {
        if (b.length >= 8 && b[0] == (byte)137 && b[1] == 80 && b[2] == 78 && b[3] == 71 && b[4] == 13 && b[5] == 10 && b[6] == 26 && b[7] == 10) return "image/png";
        if (b.length >= 3 && b[0] == (byte)255 && b[1] == (byte)216 && b[2] == (byte)255) return "image/jpeg";
        if (b.length >= 6 && b[0] == 71 && b[1] == 73 && b[2] == 70) return "image/gif";
        if (b.length >= 12 && b[0] == 82 && b[1] == 73 && b[2] == 70 && b[3] == 70 && b[8] == 87 && b[9] == 69 && b[10] == 66 && b[11] == 80) return "image/webp";
        if (b.length >= 12 && b[4] == 102 && b[5] == 116 && b[6] == 121 && b[7] == 112 && ((b[8] == 97 && b[9] == 118 && b[10] == 105 && (b[11] == 102 || b[11] == 115)) || (b[8] == 109 && b[9] == 105 && b[10] == 102 && b[11] == 49))) return "image/avif";
        return null;
    }
}
