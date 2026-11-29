package com.menghua.app.update

import org.json.JSONObject

/**
 * 更新清单，由服务端以 JSON 提供：
 * {
 *   "versionCode": 3,
 *   "versionName": "1.2.0",
 *   "apkUrl": "https://example.com/menghua/menghua-1.2.0.apk",
 *   "sha256": "可选，64 位十六进制",
 *   "size": 可选，字节数,
 *   "notes": "更新说明",
 *   "mandatory": false
 * }
 */
data class UpdateManifest(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String?,
    val sizeBytes: Long?,
    val notes: String,
    val mandatory: Boolean
) {
    companion object {
        fun parse(text: String): UpdateManifest {
            val json = JSONObject(text)
            val versionCode = json.optInt("versionCode", -1)
            require(versionCode > 0) { "更新清单缺少合法的 versionCode" }

            val versionName = json.optString("versionName").trim()
                .ifBlank { versionCode.toString() }

            val apkUrl = json.optString("apkUrl").trim()
            require(apkUrl.startsWith("https://") || apkUrl.startsWith("http://")) {
                "更新清单的 apkUrl 必须是 http(s) 地址"
            }

            val sha256 = json.optString("sha256").trim()
                .takeIf { it.isNotEmpty() }
                ?.lowercase()
            if (sha256 != null) {
                require(sha256.matches(Regex("[0-9a-f]{64}"))) { "更新清单的 sha256 格式不正确" }
            }

            val size = json.optLong("size", -1L).takeIf { it > 0 }
            val notes = json.optString("notes").trim()
            val mandatory = json.optBoolean("mandatory", false)

            return UpdateManifest(
                versionCode = versionCode,
                versionName = versionName,
                apkUrl = apkUrl,
                sha256 = sha256,
                sizeBytes = size,
                notes = notes,
                mandatory = mandatory
            )
        }
    }
}
