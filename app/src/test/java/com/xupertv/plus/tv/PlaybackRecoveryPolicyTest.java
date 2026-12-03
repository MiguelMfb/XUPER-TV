package com.xupertv.plus.tv;
import org.junit.Test;import static org.junit.Assert.*;
public class PlaybackRecoveryPolicyTest {
 @Test public void audioOnlyPlayingWithoutFirstVideoFrameRecovers(){assertFalse(PlaybackRecoveryPolicy.black("playing",false,11000,11000,10000));assertTrue(PlaybackRecoveryPolicy.black("playing",false,13000,13000,10000));}
 @Test public void healthyFramesAndUserPauseDoNotReconnect(){assertFalse(PlaybackRecoveryPolicy.black("playing",true,60000,500,10000));assertFalse(PlaybackRecoveryPolicy.black("paused",false,60000,60000,10000));assertFalse(PlaybackRecoveryPolicy.opening("paused",60000,10000));}
 @Test public void startupTimeoutAndAdaptiveBufferAreBounded(){assertTrue(PlaybackRecoveryPolicy.opening("buffering",20000,10000));assertFalse(PlaybackRecoveryPolicy.opening("buffering",20000,30000));assertTrue(PlaybackRecoveryPolicy.opening("connecting",40000,30000));}
}
