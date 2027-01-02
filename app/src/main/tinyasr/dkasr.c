/* 2 जनवरी 2027: DK आवाज़ (tinyasr) का JNI पुल - com.dk.assistant.speech.TinyNative.
 * tinyasr एक object पर thread-safe नहीं: Kotlin (DkSpeech) सारे कॉल एक ही worker thread से करता है.
 * उसी thread को load के समय बड़े cores पर बाँधते हैं (tinyasr.h की सलाह), फिर उतने threads. */
#define _GNU_SOURCE
#include <jni.h>
#include <sched.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <android/log.h>
#include "tinyasr.h"

#define F(n) Java_com_dk_assistant_speech_TinyNative_##n
#define TAG "DkSpeech"

static char last_err[512];

/* NewStringUTF "modified UTF-8" माँगता है (4-byte अक्षर टूटते); bytes भेजो, Kotlin UTF-8 से पढ़े */
static jbyteArray bytes(JNIEnv *e, const char *s) {
    if (!s) s = "[]";
    jsize n = (jsize) strlen(s);
    jbyteArray r = (*e)->NewByteArray(e, n);
    if (r) (*e)->SetByteArrayRegion(e, r, 0, n, (const jbyte *) s);
    return r;
}

static int pin_to_big_cores(void) {
    int cap[CPU_SETSIZE], n = 0, max = 0, big = 0;
    for (; n < CPU_SETSIZE; n++) {
        char path[64];
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE *f = fopen(path, "r");
        if (f == NULL) break;
        if (fscanf(f, "%d", &cap[n]) != 1) cap[n] = 0;
        fclose(f);
        if (cap[n] > max) max = cap[n];
    }
    cpu_set_t set;
    CPU_ZERO(&set);
    for (int i = 0; i < n; i++) if (max > 0 && cap[i] * 10 >= max * 9) { CPU_SET(i, &set); big++; }
    if (big > 0) sched_setaffinity(0, sizeof set, &set);
    return big;
}

JNIEXPORT jint JNICALL F(version)(JNIEnv *e, jobject o) { return (jint) tinyasr_version(); }

JNIEXPORT jstring JNICALL F(lastError)(JNIEnv *e, jobject o) { return (*e)->NewStringUTF(e, last_err); }

JNIEXPORT jlong JNICALL F(load)(JNIEnv *e, jobject o, jstring model, jstring vad) {
    const char *m = (*e)->GetStringUTFChars(e, model, 0);
    const char *v = (*e)->GetStringUTFChars(e, vad, 0);
    last_err[0] = 0;
    tinyasr_models *h = tinyasr_load_file(m, v, last_err, sizeof last_err);
    (*e)->ReleaseStringUTFChars(e, model, m);
    (*e)->ReleaseStringUTFChars(e, vad, v);
    if (h) {
        int big = pin_to_big_cores();
        /* 2 से ज़्यादा threads पर tinyasr खुद "और तेज़ नहीं" बताता है (Snapdragon 8 Elite); 4 तक ही */
        int t = big > 0 ? (big > 4 ? 4 : big) : 2;
        tinyasr_set_threads(h, (uint32_t) t);
        __android_log_print(ANDROID_LOG_INFO, TAG, "loaded, big cores=%d threads=%d", big, t);
    } else {
        __android_log_print(ANDROID_LOG_WARN, TAG, "load failed: %s", last_err);
    }
    return (jlong) (intptr_t) h;
}

JNIEXPORT jstring JNICALL F(langs)(JNIEnv *e, jobject o, jlong h) {
    const tinyasr_models *m = (const tinyasr_models *) (intptr_t) h;
    char buf[512];
    buf[0] = 0;
    uint32_t n = tinyasr_lang_count(m);
    for (uint32_t i = 0; i < n; i++) {
        const char *l = tinyasr_lang(m, i);
        if (!l) continue;
        if (buf[0]) strncat(buf, ",", sizeof buf - strlen(buf) - 1);
        strncat(buf, l, sizeof buf - strlen(buf) - 1);
    }
    return (*e)->NewStringUTF(e, buf);
}

JNIEXPORT jlong JNICALL F(start)(JNIEnv *e, jobject o, jlong h, jstring lang) {
    const char *l = (*e)->GetStringUTFChars(e, lang, 0);
    last_err[0] = 0;
    tinyasr_session *s = tinyasr_session_new((tinyasr_models *) (intptr_t) h, l, NULL, 0, 0, last_err, sizeof last_err);
    (*e)->ReleaseStringUTFChars(e, lang, l);
    return (jlong) (intptr_t) s;
}

JNIEXPORT jbyteArray JNICALL F(push)(JNIEnv *e, jobject o, jlong s, jfloatArray a, jint n) {
    jfloat *p = (*e)->GetFloatArrayElements(e, a, 0);
    const char *j = tinyasr_session_push((tinyasr_session *) (intptr_t) s, p, (size_t) n);
    (*e)->ReleaseFloatArrayElements(e, a, p, JNI_ABORT);
    return bytes(e, j);
}

/* session खत्म: आख़िरी events देकर session मुक्त */
JNIEXPORT jbyteArray JNICALL F(finish)(JNIEnv *e, jobject o, jlong s) {
    tinyasr_session *ss = (tinyasr_session *) (intptr_t) s;
    const char *j = tinyasr_session_finish(ss);
    jbyteArray r = bytes(e, j);
    tinyasr_session_free(ss);
    return r;
}

/* पूरी रिकॉर्डिंग एक बार में (ज़्यादा सटीक): टुकड़ों की JSON arrays को एक array में जोड़कर */
JNIEXPORT jbyteArray JNICALL F(file)(JNIEnv *e, jobject o, jlong h, jstring lang, jfloatArray a, jint n) {
    const char *l = (*e)->GetStringUTFChars(e, lang, 0);
    last_err[0] = 0;
    tinyasr_file *f = tinyasr_file_new((tinyasr_models *) (intptr_t) h, l, 0, last_err, sizeof last_err);
    (*e)->ReleaseStringUTFChars(e, lang, l);
    if (!f) return NULL;
    size_t cap = 4096, len = 0;
    char *out = malloc(cap);
    if (!out) { tinyasr_file_free(f); return NULL; }
    out[len++] = '[';
    jfloat *p = (*e)->GetFloatArrayElements(e, a, 0);
    const char *w;
    for (int pass = 0; pass < 2; pass++) {
        if (pass == 0) tinyasr_file_push(f, p, (size_t) n); else tinyasr_file_finish(f);
        while ((w = tinyasr_file_next(f)) != NULL) {
            size_t wl = strlen(w);
            if (wl < 2) continue;
            /* "[a,b]" -> "a,b" */
            const char *body = w + 1;
            size_t bl = wl - 2;
            if (bl == 0) continue;
            if (len + bl + 3 > cap) {
                while (len + bl + 3 > cap) cap *= 2;
                char *nb = realloc(out, cap);
                if (!nb) { free(out); (*e)->ReleaseFloatArrayElements(e, a, p, JNI_ABORT); tinyasr_file_free(f); return NULL; }
                out = nb;
            }
            if (len > 1) out[len++] = ',';
            memcpy(out + len, body, bl);
            len += bl;
        }
    }
    (*e)->ReleaseFloatArrayElements(e, a, p, JNI_ABORT);
    tinyasr_file_free(f);
    out[len++] = ']';
    out[len] = 0;
    jbyteArray r = bytes(e, out);
    free(out);
    return r;
}

JNIEXPORT void JNICALL F(free)(JNIEnv *e, jobject o, jlong h) { tinyasr_free((tinyasr_models *) (intptr_t) h); }
