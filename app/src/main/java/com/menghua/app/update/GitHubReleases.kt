package com.menghua.app.update

import android.content.Context
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * 直接读取 GitHub Releases 的更新通道：
 * 设置里填 `github:用户名/仓库名`，或 `https://github.com/用户名/仓库名`。
 *
 * 约定：
 * - Release 的 tag 用语义化版本，例如 v1.2.0；
 * - 上传一个 .apk 资源（文件名含 menghua 更好识别）；
 * - Release 说明里可以写 `versionCode: 3`，不写则按已安装版本 +1 校验。
 */
object GitHubReleases {

    private const val API_BASE = "https://api.github.com/repos"
    private const val MAX_JSON_BYTES = 512 * 1024
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000

    data class Repo(val owner: String, val name: String) {
        override fun toString(): String = "$owner/$name"
    }

    private data class Asset(val name: String, val url: String, val size: Long)

    private val REPO_PATTERN = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")

    fun parseRepo(input: String): Repo? {
        var value = input.trim()
        if (value.startsWith("github:", ignoreCase = true)) value = value.substring(7).trim()
        if (value.isEmpty()) return null

        value = value.removeSuffix("/").removeSuffix(".git")
        if (value.startsWith("https://github.com/") || value.startsWith("http://github.com/")) {
            value = value.substringAfter("github.com/")
        } else if (value.startsWith("github.com/")) {
            value = value.substringAfter("github.com/")
        }

        val parts = value.split('/').filter { it.isNotBlank() }
        if (parts.size != 2) return null
        if (!REPO_PATTERN.matches("${parts[0]}/${parts[1]}")) return null
        return Repo(parts[0], parts[1])
    }

    /** 查询最新 Release；返回 null 表示已是最新版本 */
    fun check(context: Context, repo: Repo): UpdateManifest? {
        val installedCode = UpdateChecker.installedVersionCode(context)
        val installedName = UpdateChecker.installedVersionName(context)

        val json = getJson("$API_BASE/${repo.owner}/${repo.name}/releases/latest")
        val tag = json.optString("tag_name").trim()
        val version = normalizeVersion(tag)
            ?: throw IOException("Release 标签需要是 v1.2.0 这种格式，当前为：$tag")

        if (!isNewer(version, installedName)) return null

        val asset = pickApkAsset(json) ?: throw IOException("该 Release 没有上传 .apk 附件")
        val body = json.optString("body").trim()
        val versionCode = parseVersionCode(body) ?: (installedCode + 1)
        val notes = body.take(3000).ifBlank { "新版本 $version" }

        return UpdateManifest(
            versionCode = versionCode,
            versionName = version,
            apkUrl = asset.url,
            sha256 = null,
            sizeBytes = asset.size.takeIf { it > 0 },
            notes = notes,
            mandatory = false
        )
    }

    private fun pickApkAsset(json: JSONObject): Asset? {
        val assets = json.optJSONArray("assets") ?: return null
        var fallback: Asset? = null
        var preferred: Asset? = null
        for (index in 0 until assets.length()) {
            val item = assets.optJSONObject(index) ?: continue
            val name = item.optString("name")
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            val url = item.optString("browser_download_url")
            if (url.isEmpty()) continue
            val asset = Asset(name, url, item.optLong("size", -1L))
            if (name.contains("menghua", ignoreCase = true)) {
                preferred = asset
            } else if (fallback == null) {
                fallback = asset
            }
        }
        return preferred ?: fallback
    }

    private fun parseVersionCode(body: String): Int? {
        val match = Regex("(?i)versionCode\\s*[:：]\\s*(\\d+)").find(body) ?: return null
        return match.groupValues[1].toIntOrNull()?.takeIf { it > 0 }
    }

    fun normalizeVersion(tag: String): String? {
        val trimmed = tag.trim()
        val match = Regex("v?(\\d+(?:\\.\\d+){1,3})(?:[-+][0-9A-Za-z.-]+)?").matchEntire(trimmed)
            ?: return null
        return match.groupValues[1]
    }

    fun isNewer(remote: String, installed: String): Boolean {
        val remoteParts = versionParts(remote) ?: return false
        val installedParts = versionParts(installed) ?: return true
        val size = maxOf(remoteParts.size, installedParts.size)
        for (index in 0 until size) {
            val a = remoteParts.getOrElse(index) { 0 }
            val b = installedParts.getOrElse(index) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    private fun versionParts(value: String): List<Int>? {
        val match = Regex("v?(\\d+(?:\\.\\d+){0,3})").find(value.trim()) ?: return null
        return match.groupValues[1].split('.').map { it.toIntOrNull() ?: return null }
    }

    private fun getJson(url: String): JSONObject {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            requestMethod = "GET"
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "MenghuaUpdater/1.2")
        }
        try {
            val code = connection.responseCode
            when {
                code == 404 -> throw IOException("GitHub 仓库或 Release 不存在（404），请检查仓库名和是否已发布 Release")
                code == 403 -> throw IOException("GitHub API 访问受限（403），可能触发频率限制或网络被拦截")
                code !in 200..299 -> throw IOException("GitHub API 返回 HTTP $code")
            }
            val text = connection.inputStream.use { readLimited(it) }
            return JSONObject(text)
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
            if (total > MAX_JSON_BYTES) throw IOException("GitHub 返回内容过大")
            output.write(buffer, 0, read)
        }
        return output.toString("UTF-8")
    }
}
