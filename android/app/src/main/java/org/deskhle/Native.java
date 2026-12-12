package org.deskhle;

/** JNI entry points of the DeskHLE core (see core/hlew.h). */
final class Native {
    static {
        System.loadLibrary("deskhle");
    }

    private Native() {}

    static native long open(byte[] exe);
    static native int run(long h, int maxSteps);
    static native void screen(long h, int[] out);
    static native int width(long h);
    static native int height(long h);
    static native void mouse(long h, int x, int y, int buttons);
    static native void key(long h, int vk, int down);
    static native int dirty(long h);
    static native void close(long h);
}
