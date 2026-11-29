package com.menghua.app.transcribe

import android.content.Context
import com.menghua.app.data.TranscriptStatus
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.StorageService
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 纯离线普通话转写。
 *
 * 模型随 APK 打包，首次使用会复制到 App 的私有外部目录；
 * 识别过程不联网、不上传任何音频。
 */
object OfflineTranscriber {

    private const val MODEL_ASSET = "vosk-model-small-cn-0.22"
    private const val SAMPLE_RATE = 16000
    private const val WAV_HEADER_BYTES = 44

    data class Result(val status: String, val text: String)

    fun loadModel(context: Context): Model {
        LibVosk.setLogLevel(LogLevel.WARNINGS)
        val path = StorageService.sync(context, MODEL_ASSET, "models")
        return Model(path)
    }

    fun transcribe(model: Model, file: File): Result {
        if (!file.isFile || file.length() <= WAV_HEADER_BYTES) {
            return Result(TranscriptStatus.EMPTY, "")
        }
        val recognizer = Recognizer(model, SAMPLE_RATE.toFloat())
        try {
            FileInputStream(file).use { input ->
                var skipped = 0L
                while (skipped < WAV_HEADER_BYTES) {
                    val n = input.skip(WAV_HEADER_BYTES - skipped)
                    if (n <= 0) break
                    skipped += n
                }

                val bytes = ByteArray(6400)
                val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                while (true) {
                    var read = 0
                    while (read < bytes.size) {
                        val n = input.read(bytes, read, bytes.size - read)
                        if (n < 0) break
                        read += n
                    }
                    if (read <= 0) break
                    val sampleCount = read / 2
                    val samples = ShortArray(sampleCount)
                    buffer.clear()
                    buffer.asShortBuffer().get(samples, 0, sampleCount)
                    recognizer.acceptWaveForm(samples, sampleCount)
                    if (read < bytes.size) break
                }
            }

            val text = JSONObject(recognizer.finalResult)
                .optString("text", "")
                .replace(" ", "")
                .replace("[unk]", "")
                .trim()
            return if (text.isBlank()) {
                Result(TranscriptStatus.EMPTY, "")
            } else {
                Result(TranscriptStatus.OK, text)
            }
        } finally {
            runCatching { recognizer.close() }
        }
    }
}
