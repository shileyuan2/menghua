package com.menghua.app.update

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.menghua.app.util.Notifications
import com.menghua.app.util.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

object UpdateManager {

    /** 两次自动检查之间的最小间隔 */
    const val CHECK_INTERVAL_MS = 12 * 60 * 60 * 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val checking = AtomicBoolean(false)

    class UpdateError(message: String) : Exception(message)

    /** 手动检查：回调在主线程；null 表示已是最新版本 */
    fun checkNow(context: Context, callback: (Result<UpdateManifest?>) -> Unit) {
        val url = Prefs.updateUrl(context).trim()
        if (url.isEmpty()) {
            callback(Result.failure(UpdateError("还没有配置更新通道")))
            return
        }

        scope.launch {
            val result = runCatching {
                val manifest = UpdateChecker.check(context, url)
                Prefs.setLastUpdateCheck(context, System.currentTimeMillis())
                manifest
            }
            mainHandler.post { callback(result) }
        }
    }

    fun download(
        context: Context,
        manifest: UpdateManifest,
        onProgress: (Int) -> Unit,
        callback: (Result<File>) -> Unit
    ) {
        scope.launch {
            val result = runCatching {
                ApkDownloader.download(context, manifest) { percent ->
                    mainHandler.post { onProgress(percent) }
                }
            }
            mainHandler.post { callback(result) }
        }
    }

    /** 前台/启动时的自动检查：后台静默完成，有新版本则下载并落一条通知 */
    fun autoCheck(context: Context) {
        if (!checking.compareAndSet(false, true)) return
        val app = context.applicationContext
        scope.launch {
            try {
                performAutoCheck(app)
            } catch (_: Throwable) {
                // 自动检查失败不打扰用户，下次再试
            } finally {
                checking.set(false)
            }
        }
    }

    /** JobScheduler 使用的同步版本 */
    fun autoCheckBlocking(context: Context) {
        if (!checking.compareAndSet(false, true)) return
        try {
            performAutoCheck(context.applicationContext)
        } catch (_: Throwable) {
        } finally {
            checking.set(false)
        }
    }

    private fun performAutoCheck(context: Context) {
        if (!Prefs.autoUpdate(context)) return

        val url = Prefs.updateUrl(context).trim()
        if (url.isEmpty()) return

        val now = System.currentTimeMillis()
        if (now - Prefs.lastUpdateCheck(context) < CHECK_INTERVAL_MS) return
        Prefs.setLastUpdateCheck(context, now)

        val manifest = runCatching { UpdateChecker.check(context, url) }.getOrNull() ?: return
        if (manifest.versionCode <= UpdateChecker.installedVersionCode(context)) return
        if (manifest.versionCode == Prefs.skippedVersionCode(context)) return
        if (now < Prefs.pendingSnoozeUntil(context)) return

        val pendingPath = Prefs.pendingApkPath(context)
        if (pendingPath != null &&
            manifest.versionCode == Prefs.pendingVersionCode(context) &&
            File(pendingPath).exists()
        ) {
            Notifications.showUpdateReady(
                context,
                Prefs.pendingVersionName(context) ?: manifest.versionName
            )
            return
        }

        val apk = runCatching {
            ApkDownloader.download(context, manifest) { }
        }.getOrNull() ?: return

        Prefs.setPendingUpdate(context, apk.absolutePath, manifest.versionName, manifest.versionCode)
        Prefs.setPendingSnoozeUntil(context, 0)
        Notifications.showUpdateReady(context, manifest.versionName)
    }
}
