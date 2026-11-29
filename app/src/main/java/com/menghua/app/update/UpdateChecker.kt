package com.menghua.app.update

import android.content.Context
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

object UpdateChecker {

    private const val MAX_MANIFEST_BYTES = 64 * 1024
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 12_000

    fun installedVersionCode(context: Context): Int {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION")
            info.versionCode
        }
    }

    fun installedVersionName(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    /**
     * 统一入口：支持 update.json 地址，也支持 GitHub Release 仓库（github:owner/repo）。
     * 返回 null 表示没有更新的版本。
     */
    fun check(context: Context, source: String): UpdateManifest? {
        GitHubReleases.parseRepo(source)?.let { repo ->
            return GitHubReleases.check(context, repo)
        }
        val manifest = fetch(source.trim())
        return if (manifest.versionCode > installedVersionCode(context)) manifest else null
    }

    fun fetch(manifestUrl: String): UpdateManifest {
        val url = URL(manifestUrl)
        require(url.protocol == "https" || url.protocol == "http") { "更新通道必须是 http(s) 地址" }

        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "MenghuaUpdater/1.1")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("更新通道返回 HTTP $code")
            val body = connection.inputStream.use { readLimited(it) }
            return UpdateManifest.parse(body)
        } finally {
            connection.disconnect()
        }
    }

    private fun readLimited(input: InputStream): String {
        val buffer = ByteArray(8192)
        val output = ByteArrayOutputStream()
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > MAX_MANIFEST_BYTES) throw IOException("更新清单超过 64KB")
            output.write(buffer, 0, read)
        }
        return output.toString("UTF-8")
    }
}
