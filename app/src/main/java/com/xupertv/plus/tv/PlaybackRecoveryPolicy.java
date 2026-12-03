package com.xupertv.plus.tv;
final class PlaybackRecoveryPolicy {
 static boolean black(String state,boolean firstFrame,long elapsed,long stalled,int buffer){return "playing".equals(state)&&(!firstFrame?elapsed>12000:stalled>Math.max(15000,buffer+5000));}
 static boolean opening(String state,long elapsed,int buffer){return ("connecting".equals(state)||"buffering".equals(state))&&elapsed>Math.max(18000,buffer+8000);}
}
