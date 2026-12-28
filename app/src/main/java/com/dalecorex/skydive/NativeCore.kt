package com.dalecorex.skydive

import android.os.Build
import java.nio.charset.StandardCharsets

class NativeCore private constructor() {
    companion object {
        private val nativeAvailable: Boolean = loadNative()

        @JvmStatic
        fun isNativeAvailable(): Boolean = nativeAvailable

        @JvmStatic
        fun isValidQuestion(question: String?): Boolean {
            if (question == null) return false
            if (nativeAvailable) return nativeValidateQuestion(question)
            val utf8 = question.toByteArray(StandardCharsets.UTF_8)
            if (utf8.isEmpty() || utf8.size > 4000) return false
            return question.any { !it.isWhitespace() }
        }

        @JvmStatic
        external fun nativeValidateQuestion(question: String): Boolean

        private fun loadNative(): Boolean {
            if (Build.VERSION.SDK_INT < 28) return false
            return try {
                System.loadLibrary("skydive_core")
                System.loadLibrary("skydive_jni")
                true
            } catch (error: UnsatisfiedLinkError) {
                false
            } catch (error: SecurityException) {
                false
            }
        }
    }
}
