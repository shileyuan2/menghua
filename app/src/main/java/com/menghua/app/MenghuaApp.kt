package com.menghua.app

import android.app.Application
import com.menghua.app.audio.AlarmScheduler
import com.menghua.app.update.UpdateJobScheduler
import com.menghua.app.util.Notifications

class MenghuaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifications.ensureChannels(this)
        AlarmScheduler.reschedule(this)
        UpdateJobScheduler.schedule(this)
    }
}
