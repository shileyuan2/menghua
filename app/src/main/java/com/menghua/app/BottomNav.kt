package com.menghua.app

import android.app.Activity
import android.content.Intent
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat

/**
 * 五栏固定底部导航。每个页面都 include 同一份 view_bottom_nav，
 * 用户不需要先返回首页，直接在任意页面点标签切换。
 */
object BottomNav {

    const val HOME = "home"
    const val REPORT = "report"
    const val CLIPS = "clips"
    const val TREND = "trend"
    const val SETTINGS = "settings"

    private data class Tab(
        val key: String,
        val containerId: Int,
        val iconId: Int,
        val labelId: Int,
        val target: Class<out Activity>
    )

    fun bind(activity: Activity, selected: String, current: String? = selected) {
        val tabs = listOf(
            Tab(HOME, R.id.navHome, R.id.navHomeIcon, R.id.navHomeLabel, MainActivity::class.java),
            Tab(REPORT, R.id.navReport, R.id.navReportIcon, R.id.navReportLabel, NightReportActivity::class.java),
            Tab(CLIPS, R.id.navClips, R.id.navClipsIcon, R.id.navClipsLabel, HistoryActivity::class.java),
            Tab(TREND, R.id.navTrend, R.id.navTrendIcon, R.id.navTrendLabel, TrendActivity::class.java),
            Tab(SETTINGS, R.id.navSettings, R.id.navSettingsIcon, R.id.navSettingsLabel, SettingsActivity::class.java)
        )

        val active = ContextCompat.getColor(activity, R.color.primary)
        val inactive = ContextCompat.getColor(activity, R.color.text_tertiary)

        for (tab in tabs) {
            val isSelected = tab.key == selected
            activity.findViewById<ImageView>(tab.iconId).setColorFilter(if (isSelected) active else inactive)
            activity.findViewById<TextView>(tab.labelId).setTextColor(if (isSelected) active else inactive)
            activity.findViewById<LinearLayout>(tab.containerId).setOnClickListener {
                if (current != null && current == tab.key) return@setOnClickListener
                val intent = Intent(activity, tab.target)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                activity.startActivity(intent)
                if (!isSelected) {
                    activity.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
                }
            }
        }
    }
}
