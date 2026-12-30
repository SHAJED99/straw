// JNI wrapper around libopus for io.github.shajed99.straw.media.OpusDecoder: mono, stereo and surround.
#include <jni.h>
#include <stdint.h>
#include <opus.h>
#include <opus_multistream.h>

#define EXPORT __attribute__((visibility("default")))

EXPORT JNIEXPORT jlong JNICALL
Java_io_github_shajed99_straw_media_OpusDecoder_nativeCreate(
        JNIEnv *env, jclass cls, jint sampleRate, jint channels, jint streams, jint coupled, jbyteArray mapping) {
    int err = 0;
    unsigned char map[8];
    if (channels < 1 || channels > 8 || (*env)->GetArrayLength(env, mapping) != channels) return 0;
    (*env)->GetByteArrayRegion(env, mapping, 0, channels, (jbyte *) map);
    OpusMSDecoder *d = opus_multistream_decoder_create(sampleRate, channels, streams, coupled, map, &err);
    return err == OPUS_OK ? (jlong) (intptr_t) d : 0;
}

// packet: a direct ByteBuffer holding one Opus packet of len bytes. Returns frames per channel, or <0.
EXPORT JNIEXPORT jint JNICALL
Java_io_github_shajed99_straw_media_OpusDecoder_nativeDecode(
        JNIEnv *env, jclass cls, jlong h, jobject packet, jint len, jshortArray out, jint maxFrames) {
    const unsigned char *in = (*env)->GetDirectBufferAddress(env, packet);
    if (!in) return -100;
    jshort *o = (*env)->GetPrimitiveArrayCritical(env, out, NULL);
    int n = opus_multistream_decode((OpusMSDecoder *) (intptr_t) h, in, len, o, maxFrames, 0);
    (*env)->ReleasePrimitiveArrayCritical(env, out, o, 0);
    return n;
}

EXPORT JNIEXPORT void JNICALL
Java_io_github_shajed99_straw_media_OpusDecoder_nativeDestroy(JNIEnv *env, jclass cls, jlong h) {
    opus_multistream_decoder_destroy((OpusMSDecoder *) (intptr_t) h);
}
