package com.xupertv.plus.tv;
import org.junit.Test;
import static org.junit.Assert.*;
public class XuperProxyTest {
    @Test public void realHttpProxyCarriesAuthorizationAndRangeToMediaSegments() throws Exception {
        java.util.concurrent.atomic.AtomicInteger authorized=new java.util.concurrent.atomic.AtomicInteger();
        java.net.ServerSocket upstream=new java.net.ServerSocket(0,4,java.net.InetAddress.getByName("127.0.0.1"));
        java.util.concurrent.atomic.AtomicReference<Throwable> failure=new java.util.concurrent.atomic.AtomicReference<>();
        Thread fixture=new Thread(()->{try{for(int i=0;i<2;i++)try(java.net.Socket request=upstream.accept()){
            java.io.BufferedReader in=new java.io.BufferedReader(new java.io.InputStreamReader(request.getInputStream(),"UTF-8"));String first=in.readLine();StringBuilder headers=new StringBuilder();String line;while((line=in.readLine())!=null&&!line.isEmpty())headers.append(line).append('\n');
            if(headers.toString().contains("Content-License: fixture-license"))authorized.incrementAndGet();
            boolean manifest=first.contains("index.m3u8");byte[] bytes=manifest?"#EXTM3U\n#EXTINF:4,\nsegment.ts\n".getBytes("UTF-8"):new byte[]{1,2};
            int status=manifest?200:headers.toString().contains("Range: bytes=0-1")?206:400;
            String response="HTTP/1.1 "+status+" OK\r\nConnection: close\r\nContent-Length: "+bytes.length+"\r\n"+(manifest?"Content-Type: application/vnd.apple.mpegurl\r\n":"Content-Range: bytes 0-1/4\r\n")+"\r\n";
            request.getOutputStream().write(response.getBytes("UTF-8"));request.getOutputStream().write(bytes);
        }}catch(Throwable error){failure.set(error);}},"fixture-origin");fixture.setDaemon(true);fixture.start();XuperMediaProxy proxy=new XuperMediaProxy();
        try {
            String root=proxy.register("http://127.0.0.1:"+upstream.getLocalPort()+"/live/index.m3u8",java.util.Collections.singletonMap("Content-License","fixture-license"));
            String manifest;try(java.io.InputStream in=new java.net.URL(root).openStream()){manifest=new String(in.readAllBytes(),"UTF-8");}
            String segment=java.util.Arrays.stream(manifest.split("\n")).filter(line->line.startsWith("http")).findFirst().get();
            java.net.HttpURLConnection conn=(java.net.HttpURLConnection)new java.net.URL(segment).openConnection();conn.setRequestProperty("Range","bytes=0-1");
            assertEquals(206,conn.getResponseCode());assertEquals("bytes 0-1/4",conn.getHeaderField("Content-Range"));assertArrayEquals(new byte[]{1,2},conn.getInputStream().readAllBytes());conn.disconnect();
            assertEquals(2,authorized.get());
            assertNull(failure.get());
        } finally { proxy.close();upstream.close();fixture.join(1000); }
    }
    @Test public void resolvesRelativeMediaAndKeyUrisAgainstThePlaylist() throws Exception {
        String source="#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"../keys/key.bin\"\n#EXTINF:4,\nsegment.ts\n";
        String actual=XuperMediaProxy.rewrite(source,"https://cdn.example/live/channel/index.m3u8",url->"LOCAL/"+url);
        assertTrue(actual.contains("URI=\"LOCAL/https://cdn.example/live/keys/key.bin\""));
        assertTrue(actual.contains("LOCAL/https://cdn.example/live/channel/segment.ts"));
        assertTrue(actual.contains("#EXTINF:4,"));
    }
    @Test public void leavesSequenceAndTimingTagsUnchanged() throws Exception {
        String source="#EXTM3U\n#EXT-X-MEDIA-SEQUENCE:29400\n#EXT-X-DISCONTINUITY\n#EXT-X-PROGRAM-DATE-TIME:2026-11-29T10:00:00Z\n";
        assertEquals(source,XuperMediaProxy.rewrite(source,"https://cdn.example/index.m3u8",url->"LOCAL/"+url));
    }
}
