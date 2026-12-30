#include <jni.h>
#include <cstdint>
#include "SoundTouch.h"

using soundtouch::SoundTouch;

static SoundTouch* fromHandle(jlong handle) {
    return reinterpret_cast<SoundTouch*>(static_cast<uintptr_t>(handle));
}

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_sideband_app_audio_player_SoundTouchNative_create(JNIEnv*, jobject) {
    auto* st = new SoundTouch();
    // Music-grade crisp time-stretch defaults
    st->setSetting(SETTING_USE_AA_FILTER, 1);
    st->setSetting(SETTING_AA_FILTER_LENGTH, 64);
    st->setSetting(SETTING_USE_QUICKSEEK, 0);
    st->setSetting(SETTING_SEQUENCE_MS, 40);
    st->setSetting(SETTING_SEEKWINDOW_MS, 15);
    st->setSetting(SETTING_OVERLAP_MS, 8);
    return static_cast<jlong>(reinterpret_cast<uintptr_t>(st));
}

JNIEXPORT void JNICALL
Java_com_sideband_app_audio_player_SoundTouchNative_destroy(JNIEnv*, jobject, jlong handle) {
    delete fromHandle(handle);
}

JNIEXPORT void JNICALL
Java_com_sideband_app_audio_player_SoundTouchNative_configure(
    JNIEnv*, jobject, jlong handle, jint sampleRate, jint channels
) {
    auto* st = fromHandle(handle);
    if (!st) return;
    st->setSampleRate(static_cast<uint>(sampleRate));
    st->setChannels(static_cast<uint>(channels));
}

JNIEXPORT void JNICALL
Java_com_sideband_app_audio_player_SoundTouchNative_setTempo(
    JNIEnv*, jobject, jlong handle, jfloat tempo
) {
    auto* st = fromHandle(handle);
    if (!st) return;
    st->setTempo(tempo);
}

JNIEXPORT void JNICALL
Java_com_sideband_app_audio_player_SoundTouchNative_setPitch(
    JNIEnv*, jobject, jlong handle, jfloat pitch
) {
    auto* st = fromHandle(handle);
    if (!st) return;
    st->setPitch(pitch);
}

JNIEXPORT void JNICALL
Java_com_sideband_app_audio_player_SoundTouchNative_putSamples(
    JNIEnv* env, jobject, jlong handle, jfloatArray samples, jint numFrames
) {
    auto* st = fromHandle(handle);
    if (!st || numFrames <= 0) return;
    jfloat* ptr = env->GetFloatArrayElements(samples, nullptr);
    if (!ptr) return;
    st->putSamples(ptr, static_cast<uint>(numFrames));
    env->ReleaseFloatArrayElements(samples, ptr, JNI_ABORT);
}

JNIEXPORT jint JNICALL
Java_com_sideband_app_audio_player_SoundTouchNative_receiveSamples(
    JNIEnv* env, jobject, jlong handle, jfloatArray outSamples, jint maxFrames
) {
    auto* st = fromHandle(handle);
    if (!st || maxFrames <= 0) return 0;
    jfloat* ptr = env->GetFloatArrayElements(outSamples, nullptr);
    if (!ptr) return 0;
    uint got = st->receiveSamples(ptr, static_cast<uint>(maxFrames));
    env->ReleaseFloatArrayElements(outSamples, ptr, 0);
    return static_cast<jint>(got);
}

JNIEXPORT void JNICALL
Java_com_sideband_app_audio_player_SoundTouchNative_flush(JNIEnv*, jobject, jlong handle) {
    auto* st = fromHandle(handle);
    if (!st) return;
    st->flush();
}

JNIEXPORT void JNICALL
Java_com_sideband_app_audio_player_SoundTouchNative_clear(JNIEnv*, jobject, jlong handle) {
    auto* st = fromHandle(handle);
    if (!st) return;
    st->clear();
}

JNIEXPORT jint JNICALL
Java_com_sideband_app_audio_player_SoundTouchNative_numSamples(JNIEnv*, jobject, jlong handle) {
    auto* st = fromHandle(handle);
    if (!st) return 0;
    return static_cast<jint>(st->numSamples());
}

} // extern "C"
