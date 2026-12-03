package com.xupertv.plus.tv;
import org.junit.Test;
import static org.junit.Assert.*;
public class XuperSignatureTest {
    @Test public void matchesTheExistingPortalClientSigningVector()throws Exception {
        assertEquals("5e74d227af4ad880c2e18355eee1b9f6",XuperStreams.sign("0123456789abcdef0123456789abcdef",1795942800000L));
    }
}
