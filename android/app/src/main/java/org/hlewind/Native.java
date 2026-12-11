package org.hlewind;

/** JNI entry points of the HLEWind core (see core/hlew.h). */
final class Native {
    static {
        System.loadLibrary("hlew");
    }

    private Native() {}

    static native long open(byte[] exe);
    static native int run(long h, int maxSteps);
    static native void screen(long h, int[] out);
    static native int width(long h);
    static native int height(long h);
    static native void mouse(long h, int x, int y, int buttons);
    static native int dirty(long h);
    static native void close(long h);
}
