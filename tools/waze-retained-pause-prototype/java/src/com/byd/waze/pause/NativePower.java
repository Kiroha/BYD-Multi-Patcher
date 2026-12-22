package com.byd.waze.pause;

/** The native component validates the pinned Waze image and binds to its actual dispatcher thread. */
public final class NativePower {
    private static final boolean AVAILABLE;
    static {
        boolean available;
        try { System.loadLibrary("bydwazepause"); available = true; }
        catch (LinkageError | SecurityException unavailable) { available = false; }
        AVAILABLE = available;
    }
    private NativePower() {}
    private static native String diagnosticNative();
    public static String diagnostic() {
        try { return AVAILABLE ? diagnosticNative() : "unavailable"; } catch (LinkageError unavailable) { return "unavailable"; }
    }
    private static native boolean bindCurrentThreadNative();
    private static native boolean pauseNative();
    private static native boolean resumeNative(boolean rearmBackground);
    public static boolean bindCurrentThread() {
        try { return AVAILABLE && bindCurrentThreadNative(); } catch (LinkageError unavailable) { return false; }
    }
    public static boolean pause() {
        try { return AVAILABLE && pauseNative(); } catch (LinkageError unavailable) { return false; }
    }
    public static boolean resume(boolean rearmBackground) {
        try { return AVAILABLE && resumeNative(rearmBackground); } catch (LinkageError unavailable) { return false; }
    }
}
