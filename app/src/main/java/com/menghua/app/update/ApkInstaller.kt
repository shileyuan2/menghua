package com.menghua.app.update

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.io.File
import java.io.FileInputStream

object ApkInstaller {

    const val ACTION_INSTALL_RESULT = "com.menghua.app.action.INSTALL_RESULT"

    fun canInstall(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    fun openPermissionSettings(activity: Activity) {
        runCatching {
            activity.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${activity.packageName}")
                )
            )
        }
    }

    /**
     * 通过 PackageInstaller 会话安装。系统会弹出一次安装确认（普通应用无法绕过），
     * 用户点“安装”即完成覆盖升级，应用数据保留。
     */
    fun install(context: Context, apk: File) {
        require(apk.isFile) { "安装包不存在" }
        val installer = context.packageManager.packageInstaller

        val params = PackageInstaller.SessionParams(
            PackageInstaller.SessionParams.MODE_FULL_INSTALL
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            params.setAppPackageName(context.packageName)
        }

        val sessionId = installer.createSession(params)
        val session = installer.openSession(sessionId)
        try {
            session.openWrite("base.apk", 0, apk.length()).use { output ->
                FileInputStream(apk).use { input ->
                    input.copyTo(output)
                    session.fsync(output)
                }
            }

            val callback = Intent(context, InstallResultReceiver::class.java)
                .setAction(ACTION_INSTALL_RESULT)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
            val pending = PendingIntent.getBroadcast(context, sessionId, callback, flags)

            session.commit(pending.intentSender)
        } finally {
            runCatching { session.close() }
        }
    }
}
