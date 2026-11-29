package com.menghua.app.power

import android.app.Activity
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.menghua.app.R

/**
 * 设备管理组件：只申请 force-lock（锁屏）能力。
 * 普通应用没有系统权限直接熄屏，必须通过设备管理授权后才能调用 lockNow()。
 */
class ScreenLockAdmin : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
    }
}

object ScreenLocker {

    fun component(context: Context): ComponentName =
        ComponentName(context, ScreenLockAdmin::class.java)

    fun isEnabled(context: Context): Boolean {
        val dpm = context.getSystemService(DevicePolicyManager::class.java) ?: return false
        return runCatching { dpm.isAdminActive(component(context)) }.getOrDefault(false)
    }

    /** 拉起系统授权页，用户点“激活”即可，随时可在系统设置里取消 */
    fun requestAdmin(context: Context) {
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        if (dpm != null && isEnabled(context)) return

        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, component(context))
            .putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                context.getString(R.string.screen_off_admin_explanation)
            )
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    /** 立即锁屏/熄屏；未授权时返回 false，由调用方引导授权 */
    fun lockNow(context: Context): Boolean {
        val dpm = context.getSystemService(DevicePolicyManager::class.java) ?: return false
        if (!isEnabled(context)) return false
        return runCatching {
            dpm.lockNow()
            true
        }.getOrDefault(false)
    }
}
