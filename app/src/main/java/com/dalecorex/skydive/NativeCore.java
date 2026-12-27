package com.dalecorex.skydive;

import android.os.Build;
import java.nio.charset.StandardCharsets;

/** Optional Blood-native validation with a Java fallback for API 26-27 and builds without the NDK output. */
final class NativeCore {
    private static final boolean NATIVE_AVAILABLE;

    static {
        boolean loaded = false;
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                // The JNI bridge depends on the Blood shared library, so load Blood first.
                System.loadLibrary("skydive_core");
                System.loadLibrary("skydive_jni");
                loaded = true;
            } catch (UnsatisfiedLinkError | SecurityException ignored) {
                // A normal debug build without the optional Blood cross-build remains usable.
            }
        }
        NATIVE_AVAILABLE = loaded;
    }

    private NativeCore() {}

    static boolean isNativeAvailable() {
        return NATIVE_AVAILABLE;
    }

    static boolean isValidQuestion(String question) {
        if (question == null) return false;
        if (NATIVE_AVAILABLE) return nativeValidateQuestion(question);

        byte[] utf8 = question.getBytes(StandardCharsets.UTF_8);
        if (utf8.length == 0 || utf8.length > 4000) return false;
        for (int i = 0; i < question.length(); i++) {
            if (!Character.isWhitespace(question.charAt(i))) return true;
        }
        return false;
    }

    private static native boolean nativeValidateQuestion(String question);
}
