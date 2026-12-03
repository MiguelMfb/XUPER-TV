package com.xupertv.plus.tv;
import org.junit.Test;
import static org.junit.Assert.*;
public class ImagePolicyTest {
    @Test public void rejectsLocalAndNonHttpImages() {
        for (String value : new String[]{"http://127.0.0.1/a", "http://192.168.1.1/a", "http://[::1]/a", "file:///a", "https://user:password@example.com/a"}) {
            try { ImagePolicy.validate(value); fail(value); } catch (java.io.IOException expected) { }
        }
    }
    @Test public void detectsActualImageBytes() {
        assertEquals("image/jpeg", ImagePolicy.mime(new byte[]{(byte)255,(byte)216,(byte)255}));
        assertEquals("image/png", ImagePolicy.mime(new byte[]{(byte)137,80,78,71,13,10,26,10}));
        assertEquals("image/webp", ImagePolicy.mime(new byte[]{82,73,70,70,0,0,0,0,87,69,66,80}));
        assertNull(ImagePolicy.mime("<html>Server error</html>".getBytes()));
        assertNull(ImagePolicy.mime(new byte[0]));
    }
}
