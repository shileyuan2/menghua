package com.menghua.app

import android.app.Application
import com.menghua.app.audio.AlarmScheduler
import com.menghua.app.data.DbBackup
import com.menghua.app.data.RecordRepository
import com.menghua.app.update.UpdateJobScheduler
import com.menghua.app.util.Notifications
import java.util.concurrent.Executors

class MenghuaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // 打开数据库前先做一份快照：即使升级迁移出问题，原始数据仍在。
        DbBackup.snapshot(this)
        Notifications.ensureChannels(this)
        AlarmScheduler.reschedule(this)
        UpdateJobScheduler.schedule(this)

        // 旧版本可能把同一夜拆成了多条，启动时合并一次；只动数据库记录，不动录音文件。
        Executors.newSingleThreadExecutor().execute {
            runCatching { RecordRepository.get(this).consolidateNights() }
            if (!com.menghua.app.audio.RecordingState.isRunning) {
                com.menghua.app.transcribe.OfflineTranscriberWorker.submit(this)
            }
        }
    }
}
