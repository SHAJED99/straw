// JNI wrapper around the LAME MP3 encoder for io.github.shajed99.straw.media.LameEncoder.
#include <jni.h>
#include <stdlib.h>
#include "lame.h"

#define EXPORT __attribute__((visibility("default")))

EXPORT JNIEXPORT jlong JNICALL
Java_io_github_shajed99_straw_media_LameEncoder_nativeInit(
        JNIEnv *env, jclass cls, jint sampleRate, jint channels, jint kbps, jint quality) {
    lame_t l = lame_init();
    if (!l) return 0;
    lame_set_in_samplerate(l, sampleRate);
    lame_set_num_channels(l, channels);
    lame_set_out_samplerate(l, sampleRate);
    lame_set_brate(l, kbps);
    lame_set_VBR(l, vbr_off);
    lame_set_quality(l, quality);
    lame_set_write_id3tag_automatic(l, 0);
    if (lame_init_params(l) < 0) { lame_close(l); return 0; }
    return (jlong) (intptr_t) l;
}

// pcm: interleaved 16-bit samples; frames = samples per channel. Returns bytes written to out, or <0.
EXPORT JNIEXPORT jint JNICALL
Java_io_github_shajed99_straw_media_LameEncoder_nativeEncode(
        JNIEnv *env, jclass cls, jlong h, jshortArray pcm, jint frames, jbyteArray out) {
    lame_t l = (lame_t) (intptr_t) h;
    jshort *in = (*env)->GetShortArrayElements(env, pcm, NULL);
    jbyte *o = (*env)->GetByteArrayElements(env, out, NULL);
    jsize outLen = (*env)->GetArrayLength(env, out);
    int n = lame_get_num_channels(l) == 1
            ? lame_encode_buffer(l, in, in, frames, (unsigned char *) o, outLen)
            : lame_encode_buffer_interleaved(l, in, frames, (unsigned char *) o, outLen);
    (*env)->ReleaseShortArrayElements(env, pcm, in, JNI_ABORT);
    (*env)->ReleaseByteArrayElements(env, out, o, 0);
    return n;
}

EXPORT JNIEXPORT jint JNICALL
Java_io_github_shajed99_straw_media_LameEncoder_nativeFlush(
        JNIEnv *env, jclass cls, jlong h, jbyteArray out) {
    lame_t l = (lame_t) (intptr_t) h;
    jbyte *o = (*env)->GetByteArrayElements(env, out, NULL);
    int n = lame_encode_flush(l, (unsigned char *) o, (*env)->GetArrayLength(env, out));
    (*env)->ReleaseByteArrayElements(env, out, o, 0);
    return n;
}

EXPORT JNIEXPORT void JNICALL
Java_io_github_shajed99_straw_media_LameEncoder_nativeClose(JNIEnv *env, jclass cls, jlong h) {
    lame_close((lame_t) (intptr_t) h);
}
