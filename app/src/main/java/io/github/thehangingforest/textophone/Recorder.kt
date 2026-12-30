package io.github.thehangingforest.textophone

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder

/** AudioRecord 16 kHz mono PCM_16BIT -> FloatArray [-1,1], sur un thread dedie. */
class Recorder(private val onChunk: (FloatArray, Int) -> Unit) {
    companion object {
        const val SAMPLE_RATE = 16000
    }

    private val channel = AudioFormat.CHANNEL_IN_MONO
    private val encoding = AudioFormat.ENCODING_PCM_16BIT
    private val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, channel, encoding)
    // 2 x le minimum, au moins 320 ms de chunk (5120 echantillons = 320 ms)
    private val bufSamples = maxOf(minBuf / 2, 5120)

    @Volatile private var running = false
    private var thread: Thread? = null
    private var record: AudioRecord? = null

    fun start() {
        if (running) return
        val rec = AudioRecord(
            MediaRecorder.AudioSource.MIC, SAMPLE_RATE, channel, encoding,
            maxOf(minBuf, bufSamples * 2)
        )
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            throw IllegalStateException("AudioRecord indisponible (permission ou micro occupe)")
        }
        record = rec
        running = true
        rec.startRecording()
        thread = Thread({
            val shortBuf = ShortArray(bufSamples)
            val floatBuf = FloatArray(bufSamples)
            while (running) {
                val n = rec.read(shortBuf, 0, bufSamples)
                if (n > 0) {
                    for (i in 0 until n) floatBuf[i] = shortBuf[i] / 32768.0f
                    try { onChunk(floatBuf, n) } catch (t: Throwable) { Thread.currentThread().uncaughtExceptionHandler?.uncaughtException(Thread.currentThread(), t) }
                } else if (n == AudioRecord.ERROR_INVALID_OPERATION || n == AudioRecord.ERROR_BAD_VALUE) {
                    break
                }
            }
        }, "dictee-audio").apply { priority = Thread.MAX_PRIORITY; start() }
    }

    fun stop() {
        running = false
        thread?.let { try { it.join(2000) } catch (_: InterruptedException) {} }
        thread = null
        try { record?.stop() } catch (_: Exception) {}
        record?.release()
        record = null
    }
}
