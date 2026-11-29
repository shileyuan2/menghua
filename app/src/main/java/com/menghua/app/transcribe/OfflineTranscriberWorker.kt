package com.menghua.app.transcribe

import android.content.Context
import android.content.Intent
import android.util.Log
import com.menghua.app.data.RecordRepository
import com.menghua.app.data.SoundEvent
import com.menghua.app.data.TranscriptStatus
import com.menghua.app.util.Prefs
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 把已经保存到本机的梦话片段排队做离线转写。
 * 全程不联网；识别结果写入本机 SQLite。
 */
object OfflineTranscriberWorker {

    const val ACTION_UPDATED = "com.menghua.TRANSCRIPT_UPDATED"
    private const val TAG = "OfflineTranscript"

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "menghua-transcriber").apply { isDaemon = true }
    }
    private val running = AtomicBoolean(false)

    fun submit(context: Context, nightId: Long? = null) {
        if (!Prefs.offlineTranscribe(context)) return
        if (!running.compareAndSet(false, true)) return
        val app = context.applicationContext

        executor.execute {
            val repo = RecordRepository.get(app)
            try {
                var events = repo.pendingDreamEvents(nightId)
                if (events.isEmpty()) return@execute

                var model: org.vosk.Model? = null
                try {
                    model = OfflineTranscriber.loadModel(app)
                } catch (t: Throwable) {
                    Log.w(TAG, "离线模型加载失败", t)
                    for (event in events) {
                        repo.updateTranscript(event.id, TranscriptStatus.FAILED, "")
                    }
                    broadcast(app)
                    return@execute
                }

                try {
                    while (events.isNotEmpty()) {
                        for (event in events) repo.markTranscriptStatus(event.id, TranscriptStatus.PENDING)
                        broadcast(app)
                        for (event in events) {
                            val result = transcribeEvent(model, event)
                            repo.updateTranscript(event.id, result.first, result.second)
                            broadcast(app)
                        }
                        // 第一次可能只取 40 条，继续把保留期内的历史梦话全部转完。
                        events = repo.pendingDreamEvents(nightId)
                    }
                } finally {
                    runCatching { model.close() }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "离线转写异常", t)
            } finally {
                running.set(false)
                broadcast(app)
            }
        }
    }

    private fun transcribeEvent(model: org.vosk.Model, event: SoundEvent): Pair<String, String> {
        val file = File(event.filePath)
        if (!file.isFile) return TranscriptStatus.FAILED to ""
        return try {
            val result = OfflineTranscriber.transcribe(model, file)
            result.status to result.text
        } catch (t: Throwable) {
            Log.w(TAG, "转写片段失败 id=${event.id}", t)
            TranscriptStatus.FAILED to ""
        }
    }

    private fun broadcast(context: Context) {
        context.sendBroadcast(Intent(ACTION_UPDATED).setPackage(context.packageName))
    }
}
