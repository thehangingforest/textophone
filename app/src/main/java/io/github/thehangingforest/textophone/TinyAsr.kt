package io.github.thehangingforest.textophone

import java.nio.charset.StandardCharsets

object TinyAsr {
    init { System.loadLibrary("tinyasr_jni") }

    /** Recree une String depuis de l'UTF-8 standard (appele depuis le JNI). */
    @JvmStatic fun newStringUtf8(bytes: ByteArray): String = String(bytes, StandardCharsets.UTF_8)

    /** NULL = succes ; sinon message d'erreur. Charge fr-de + en-km + silero_vad. */
    @JvmStatic external fun init(asrFr: ByteArray, asrEn: ByteArray, vad: ByteArray): String?

    /** Taille de chunk attendue par le moteur, en ms (0 si modele absent). */
    @JvmStatic external fun chunkMs(): Int

    /** NULL = succes ; sinon message d'erreur. lang = "fr" ou "en". */
    @JvmStatic external fun startSession(lang: String): String?

    /** JSON d'evenements (commit / partial / replace / eou), ou null. */
    @JvmStatic external fun push(pcm: FloatArray, n: Int): String?

    /** Vide le tampon, termine la session : JSON final, ou null. */
    @JvmStatic external fun finish(): String?

    /** Libere les modeles. */
    @JvmStatic external fun release()
}
