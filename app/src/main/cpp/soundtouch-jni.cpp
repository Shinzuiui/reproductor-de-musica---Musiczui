#include <jni.h>
#include <string>
#include "soundtouch/SoundTouch.h"

using namespace soundtouch;

extern "C" JNIEXPORT jstring JNICALL
Java_com_example_musiczui_SoundTouchNative_getVersion(JNIEnv *env, jobject /* this */) {
    return env->NewStringUTF(SoundTouch::getVersionString());
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_example_musiczui_SoundTouchNative_createInstance(JNIEnv *env, jobject /* this */) {
    SoundTouch *st = new SoundTouch();

    // 1. Desactivamos QuickSeek: búsqueda exhaustiva para máxima coherencia de fase
    st->setSetting(SETTING_USE_QUICKSEEK, 0);

    // 2. Filtro Anti-Aliasing a 64 taps (elimina reflejos armónicos agudos)
    st->setSetting(SETTING_USE_AA_FILTER, 1);
    st->setSetting(SETTING_AA_FILTER_LENGTH, 64);

    // 3. Ventanas optimizadas para música con percusión y bajo
    st->setSetting(SETTING_SEQUENCE_MS, 40);    // Bloques más cortos preservan mejor el ritmo
    st->setSetting(SETTING_SEEKWINDOW_MS, 15);  // Ventana de búsqueda equilibrada
    st->setSetting(SETTING_OVERLAP_MS, 8);      // Solapamiento suave

    return reinterpret_cast<jlong>(st);
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_SoundTouchNative_deleteInstance(JNIEnv *env, jobject /* this */, jlong handle) {
SoundTouch *st = reinterpret_cast<SoundTouch *>(handle);
if (st) delete st;
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_SoundTouchNative_setPitchSemiTones(JNIEnv *env, jobject /* this */, jlong handle, jfloat semiTones) {
SoundTouch *st = reinterpret_cast<SoundTouch *>(handle);
if (st) st->setPitchSemiTones(semiTones);
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_SoundTouchNative_setTempo(JNIEnv *env, jobject /* this */, jlong handle, jfloat tempo) {
SoundTouch *st = reinterpret_cast<SoundTouch *>(handle);
if (st) st->setTempo(tempo);
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_SoundTouchNative_setSampleRate(JNIEnv *env, jobject /* this */, jlong handle, jint sampleRate) {
SoundTouch *st = reinterpret_cast<SoundTouch *>(handle);
if (st) st->setSampleRate(sampleRate);
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_SoundTouchNative_setChannels(JNIEnv *env, jobject /* this */, jlong handle, jint channels) {
SoundTouch *st = reinterpret_cast<SoundTouch *>(handle);
if (st) st->setChannels(channels);
}

// Zero-Copy: Lee directo desde la memoria física del ByteBuffer de Media3
extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_SoundTouchNative_putSamplesDirect(
        JNIEnv *env, jobject /* this */, jlong handle, jobject byteBuffer, jint positionBytes, jint numSamples) {
SoundTouch *st = reinterpret_cast<SoundTouch *>(handle);
if (st && byteBuffer) {
char *rawBuffer = static_cast<char *>(env->GetDirectBufferAddress(byteBuffer));
if (rawBuffer) {
SAMPLETYPE *samples = reinterpret_cast<SAMPLETYPE *>(rawBuffer + positionBytes);
st->putSamples(samples, numSamples);
}
}
}

extern "C" JNIEXPORT jint JNICALL
        Java_com_example_musiczui_SoundTouchNative_numSamples(JNIEnv *env, jobject /* this */, jlong handle) {
SoundTouch *st = reinterpret_cast<SoundTouch *>(handle);
return st ? static_cast<jint>(st->numSamples()) : 0;
}

// Zero-Copy: Escribe directo al buffer de salida sin pasar por arrays de Java
extern "C" JNIEXPORT jint JNICALL
        Java_com_example_musiczui_SoundTouchNative_receiveSamplesDirect(
        JNIEnv *env, jobject /* this */, jlong handle, jobject byteBuffer, jint maxSamples) {
SoundTouch *st = reinterpret_cast<SoundTouch *>(handle);
if (st && byteBuffer) {
SAMPLETYPE *outBuffer = static_cast<SAMPLETYPE *>(env->GetDirectBufferAddress(byteBuffer));
if (outBuffer) {
return static_cast<jint>(st->receiveSamples(outBuffer, static_cast<unsigned int>(maxSamples)));
}
}
return 0;
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_SoundTouchNative_flush(JNIEnv *env, jobject /* this */, jlong handle) {
SoundTouch *st = reinterpret_cast<SoundTouch *>(handle);
if (st) st->flush();
}

extern "C" JNIEXPORT void JNICALL
Java_com_example_musiczui_SoundTouchNative_clear(JNIEnv *env, jobject /* this */, jlong handle) {
SoundTouch *st = reinterpret_cast<SoundTouch *>(handle);
if (st) st->clear();
}