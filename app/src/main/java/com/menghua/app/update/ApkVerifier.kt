package com.menghua.app.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.security.MessageDigest

/**
 * 安装包校验：大小、SHA-256、包名、版本号、签名证书。
 * 只要有一项不匹配就拒绝安装，避免更新通道被劫持后装上第三方 APK。
 */
object ApkVerifier {

    fun verify(context: Context, apk: File, manifest: UpdateManifest) {
        require(apk.isFile && apk.length() > 0) { "安装包不存在或为空" }

        manifest.sizeBytes?.let { expected ->
            require(apk.length() == expected) { "安装包大小与更新清单不一致" }
        }

        manifest.sha256?.let { expected ->
            require(sha256(apk).equals(expected, ignoreCase = true)) {
                "安装包 SHA-256 校验失败，可能下载不完整"
            }
        }

        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }

        val archive = pm.getPackageArchiveInfo(apk.absolutePath, flags)
            ?: throw SecurityException("无法读取安装包信息")

        require(archive.packageName == context.packageName) { "安装包包名与当前应用不一致" }

        val archiveVersion = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            archive.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION")
            archive.versionCode
        }
        require(archiveVersion >= manifest.versionCode) { "安装包版本低于更新清单" }

        val installedCert = signerCertificate(pm.getPackageInfo(context.packageName, flags))
        val archiveCert = signerCertificate(archive)
        require(
            installedCert != null && archiveCert != null &&
                MessageDigest.isEqual(installedCert, archiveCert)
        ) { "安装包签名与已安装版本不一致，无法覆盖安装" }
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    private fun signerCertificate(info: PackageInfo): ByteArray? {
        val signers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        }
        return signers?.firstOrNull()?.toByteArray()
    }
}
