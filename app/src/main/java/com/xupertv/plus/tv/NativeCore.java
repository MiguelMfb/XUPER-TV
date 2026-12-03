package com.xupertv.plus.tv;
/** Small Rust library shared by catalog ingestion and UI search. */
final class NativeCore {
    static { System.loadLibrary("xuper_core"); }
    static native String mapAssets(String kind,String payload,String category);
    static native String normalize(String value);
    static native String contentId(String value);
}
