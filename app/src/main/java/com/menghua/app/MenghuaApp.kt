package com.menghua.app

import android.app.Application
import com.menghua.app.audio.AlarmScheduler
import com.menghua.app.data.DbBackup
import com.menghua.app.update.UpdateJobScheduler
import com.menghua.app.util.Notifications

class MenghuaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // 打开数据库前先做一份快照：即使升级迁移出问题，原始数据仍在。
        DbBackup.snapshot(this)
        Notifications.ensureChannels(this)
        AlarmScheduler.reschedule(this)
        UpdateJobScheduler.schedule(this)
    }
}
