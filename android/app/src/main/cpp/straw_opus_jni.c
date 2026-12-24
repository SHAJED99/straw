// JNI wrapper around libopus for io.github.shajed99.straw.media.OpusDecoder (mono or stereo only).
#include <jni.h>
#include <stdint.h>
#include <opus.h>

#define EXPORT __attribute__((visibility("default")))

EXPORT JNIEXPORT jlong JNICALL
Java_io_github_shajed99_straw_media_OpusDecoder_nativeCreate(
        JNIEnv *env, jclass cls, jint sampleRate, jint channels) {
    int err = 0;
    OpusDecoder *d = opus_decoder_create(sampleRate, channels, &err);
    return err == OPUS_OK ? (jlong) (intptr_t) d : 0;
}

// packet: a direct ByteBuffer holding one Opus packet of len bytes. Returns frames per channel, or <0.
EXPORT JNIEXPORT jint JNICALL
Java_io_github_shajed99_straw_media_OpusDecoder_nativeDecode(
        JNIEnv *env, jclass cls, jlong h, jobject packet, jint len, jshortArray out, jint maxFrames) {
    const unsigned char *in = (*env)->GetDirectBufferAddress(env, packet);
    if (!in) return -100;
    jshort *o = (*env)->GetPrimitiveArrayCritical(env, out, NULL);
    int n = opus_decode((OpusDecoder *) (intptr_t) h, in, len, o, maxFrames, 0);
    (*env)->ReleasePrimitiveArrayCritical(env, out, o, 0);
    return n;
}

EXPORT JNIEXPORT void JNICALL
Java_io_github_shajed99_straw_media_OpusDecoder_nativeDestroy(JNIEnv *env, jclass cls, jlong h) {
    opus_decoder_destroy((OpusDecoder *) (intptr_t) h);
}
