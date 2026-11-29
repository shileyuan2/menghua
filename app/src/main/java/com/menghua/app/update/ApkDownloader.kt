package com.menghua.app.update

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object ApkDownloader {

    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000

    /**
     * 下载安装包到应用缓存目录，逐块计算 SHA-256 并上报进度；下载完成后做完整校验。
     */
    fun download(
        context: Context,
        manifest: UpdateManifest,
        onProgress: (Int) -> Unit
    ): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, "menghua-${manifest.versionCode}.apk")
        val temp = File(dir, "menghua-${manifest.versionCode}.apk.part")
        temp.delete()

        val connection = (URL(manifest.apkUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            requestMethod = "GET"
            setRequestProperty("User-Agent", "MenghuaUpdater/1.1")
        }

        val digest = MessageDigest.getInstance("SHA-256")
        var downloaded = 0L
        var lastReported = -1

        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("下载安装包失败：HTTP $code")

            val total = connection.contentLengthLong
                .takeIf { it > 0 }
                ?: manifest.sizeBytes
                ?: -1L

            connection.inputStream.use { input ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        downloaded += read
                        if (total > 0) {
                            val percent = ((downloaded * 100) / total).toInt().coerceIn(0, 100)
                            if (percent != lastReported) {
                                lastReported = percent
                                onProgress(percent)
                            }
                        }
                    }
                    output.fd.sync()
                }
            }
        } finally {
            connection.disconnect()
        }

        if (temp.length() <= 0) throw IOException("下载到的安装包为空")

        val actualSha = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        manifest.sha256?.let { expected ->
            if (!actualSha.equals(expected, ignoreCase = true)) {
                temp.delete()
                throw IOException("安装包 SHA-256 校验失败，下载可能被中断，请重试")
            }
        }

        target.delete()
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }

        ApkVerifier.verify(context, target, manifest)
        onProgress(100)
        return target
    }
}
