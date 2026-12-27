#include <jni.h>
#include <stddef.h>
#include <stdint.h>
#include "skydive_core.h"

/*
 * Thin JNI adapter. The Blood function accepts a UTF-8 byte slice as
 * (pointer, length); Java owns the string and this bridge releases its view
 * before returning.
 */
JNIEXPORT jboolean JNICALL
Java_com_dalecorex_skydive_NativeCore_nativeValidateQuestion(
        JNIEnv *env, jclass clazz, jstring question) {
    (void) clazz;
    if (question == NULL) return JNI_FALSE;

    const char *utf8 = (*env)->GetStringUTFChars(env, question, NULL);
    if (utf8 == NULL) return JNI_FALSE;

    jsize length = (*env)->GetStringUTFLength(env, question);
    uint8_t valid = skydive_validate_question(
            (const uint8_t *) utf8, (size_t) length);

    (*env)->ReleaseStringUTFChars(env, question, utf8);
    return valid != 0 ? JNI_TRUE : JNI_FALSE;
}
