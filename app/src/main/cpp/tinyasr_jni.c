/* JNI pour tinyasr (API v10), io.github.thehangingforest.textophone.TinyAsr.
 * Deux modeles ASR coexistent (fr-de, en-km) + un VAD partage. startSession(lang)
 * choisit le tinyasr_models qui porte la langue demandee. Les modeles sont
 * passes en byte[] depuis Kotlin: tinyasr_load copie les buffers. */
#define _GNU_SOURCE
#include <jni.h>
#include <stdint.h>
#include <stddef.h>
#include <stdlib.h>
#include <string.h>
#include <stdio.h>
#include <sched.h>
#include <android/log.h>
#include "tinyasr.h"

#define LOG_TAG "tinyasr_jni"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static tinyasr_models *g_fr = NULL;
static tinyasr_models *g_en = NULL;
static tinyasr_session *g_session = NULL;

/* Code du header tinyasr.h: epingle le thread appelant sur les gros coeurs et
 * retourne leur nombre (0 = inconnu). A appeler sur le thread qui fait les push. */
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
    for (int i = 0; i < n; i++)
        if (max > 0 && cap[i] * 10 >= max * 9) { CPU_SET(i, &set); big++; }
    if (big > 0) sched_setaffinity(0, sizeof set, &set);
    return big;
}

/* Convertit un const char* UTF-8 (JSON possede par l'objet tinyasr) en jstring.
 * On passe par newStringUtf8() de la classe Kotlin pour eviter le modified-UTF8. */
static jstring json_to_jstring(JNIEnv *env, const char *s) {
    if (s == NULL) return NULL;
    size_t n = strlen(s);
    jbyteArray arr = (*env)->NewByteArray(env, (jsize)n);
    if (arr == NULL) return NULL;
    (*env)->SetByteArrayRegion(env, arr, 0, (jsize)n, (const jbyte *)s);
    jclass cls = (*env)->FindClass(env, "io/github/thehangingforest/textophone/TinyAsr");
    jstring out = NULL;
    if (cls != NULL) {
        jmethodID mid = (*env)->GetStaticMethodID(env, cls, "newStringUtf8", "([B)Ljava/lang/String;");
        if (mid != NULL)
            out = (jstring)(*env)->CallStaticObjectMethod(env, cls, mid, arr);
        (*env)->DeleteLocalRef(env, cls);
    }
    (*env)->DeleteLocalRef(env, arr);
    return out;
}

/* Charge un .tzf depuis un jbyteArray avec le VAD donne. */
static tinyasr_models *load_one(JNIEnv *env, jbyteArray asr, jbyte *vad_p, jsize vad_len, char *err, size_t err_len) {
    jsize asr_len = (*env)->GetArrayLength(env, asr);
    jbyte *asr_p = (*env)->GetByteArrayElements(env, asr, NULL);
    if (asr_p == NULL) { snprintf(err, err_len, "OOM lecture asset asr"); return NULL; }
    tinyasr_models *m = tinyasr_load((const uint8_t *)asr_p, (size_t)asr_len,
                                     (const uint8_t *)vad_p, (size_t)vad_len, err, err_len);
    (*env)->ReleaseByteArrayElements(env, asr, asr_p, JNI_ABORT);
    return m;
}

/* init(byte[] asrFr, byte[] asrEn, byte[] vad) -> String : NULL en cas de succes. */
JNIEXPORT jstring JNICALL
Java_io_github_thehangingforest_textophone_TinyAsr_init(JNIEnv *env, jclass cls, jbyteArray asrFr, jbyteArray asrEn, jbyteArray vad) {
    (void)cls;
    char err[512] = {0};
    if (g_fr != NULL) return NULL; /* deja charge */

    jsize vad_len = (*env)->GetArrayLength(env, vad);
    jbyte *vad_p = (*env)->GetByteArrayElements(env, vad, NULL);
    if (vad_p == NULL) return (*env)->NewStringUTF(env, "OOM lecture du VAD");

    g_fr = load_one(env, asrFr, vad_p, vad_len, err, sizeof err);
    if (g_fr == NULL) {
        LOGE("load fr: %s", err[0] ? err : "raison inconnue");
        char buf[640]; snprintf(buf, sizeof buf, "modele FR: %s", err[0] ? err : "raison inconnue");
        (*env)->ReleaseByteArrayElements(env, vad, vad_p, JNI_ABORT);
        return (*env)->NewStringUTF(env, buf);
    }
    g_en = load_one(env, asrEn, vad_p, vad_len, err, sizeof err);
    if (g_en == NULL) {
        LOGE("load en: %s", err[0] ? err : "raison inconnue");
        char buf[640]; snprintf(buf, sizeof buf, "modele EN: %s", err[0] ? err : "raison inconnue");
        tinyasr_free(g_fr); g_fr = NULL;
        (*env)->ReleaseByteArrayElements(env, vad, vad_p, JNI_ABORT);
        return (*env)->NewStringUTF(env, buf);
    }
    (*env)->ReleaseByteArrayElements(env, vad, vad_p, JNI_ABORT);

    int big = pin_to_big_cores();
    tinyasr_set_threads(g_fr, (uint32_t)(big > 0 ? big : 1));
    tinyasr_set_threads(g_en, (uint32_t)(big > 0 ? big : 1));
    LOGI("modeles charges, v%u, chunk=%ums, %d gros coeurs, FR=%u langues EN=%u langues",
         tinyasr_version(), tinyasr_chunk_ms(g_fr), big,
         tinyasr_lang_count(g_fr), tinyasr_lang_count(g_en));
    return NULL;
}

/* chunkMs() -> int (modele FR, identique pour EN) */
JNIEXPORT jint JNICALL
Java_io_github_thehangingforest_textophone_TinyAsr_chunkMs(JNIEnv *env, jclass cls) {
    (void)env; (void)cls;
    return (jint)tinyasr_chunk_ms(g_fr);
}

/* startSession(String lang) -> String : NULL en cas de succes, sinon erreur.
 * lang = "fr" ou "en". Choisit le modele qui porte la langue. */
JNIEXPORT jstring JNICALL
Java_io_github_thehangingforest_textophone_TinyAsr_startSession(JNIEnv *env, jclass cls, jstring lang) {
    (void)cls;
    char err[512] = {0};
    const char *l = (lang != NULL) ? (*env)->GetStringUTFChars(env, lang, NULL) : "fr";
    if (l == NULL) l = "fr";
    tinyasr_models *m = (l[0] == 'e' || l[0] == 'E') ? g_en : g_fr;
    if (g_session != NULL) { tinyasr_session_free(g_session); g_session = NULL; }
    g_session = tinyasr_session_new(m, l, NULL, 0, 0, err, sizeof err);
    if (g_session == NULL) {
        LOGE("session_new(%s): %s", l, err[0] ? err : "raison inconnue");
        char buf[640];
        snprintf(buf, sizeof buf, "session %s: %s", l, err[0] ? err : "raison inconnue");
        if (lang != NULL) (*env)->ReleaseStringUTFChars(env, lang, l);
        return (*env)->NewStringUTF(env, buf);
    }
    if (lang != NULL) (*env)->ReleaseStringUTFChars(env, lang, l);
    return NULL;
}

/* push(float[] pcm, int n) -> String JSON (NULL si pas d'evenement) */
JNIEXPORT jstring JNICALL
Java_io_github_thehangingforest_textophone_TinyAsr_push(JNIEnv *env, jclass cls, jfloatArray pcm, jint n) {
    (void)cls;
    if (g_session == NULL || pcm == NULL || n <= 0) return NULL;
    jfloat *p = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (p == NULL) return NULL;
    const char *json = tinyasr_session_push(g_session, (const float *)p, (size_t)n);
    jstring out = json_to_jstring(env, json);
    (*env)->ReleaseFloatArrayElements(env, pcm, p, JNI_ABORT);
    return out;
}

/* finish() -> String JSON */
JNIEXPORT jstring JNICALL
Java_io_github_thehangingforest_textophone_TinyAsr_finish(JNIEnv *env, jclass cls) {
    (void)cls;
    if (g_session == NULL) return NULL;
    return json_to_jstring(env, tinyasr_session_finish(g_session));
}

/* release() */
JNIEXPORT void JNICALL
Java_io_github_thehangingforest_textophone_TinyAsr_release(JNIEnv *env, jclass cls) {
    (void)env; (void)cls;
    tinyasr_session_free(g_session); g_session = NULL;
    tinyasr_free(g_fr); g_fr = NULL;
    tinyasr_free(g_en); g_en = NULL;
}
