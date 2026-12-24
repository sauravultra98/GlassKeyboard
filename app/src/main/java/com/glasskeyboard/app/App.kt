package com.glasskeyboard.app

import android.app.Application
import com.glasskeyboard.app.core.UpdateJob
import com.glasskeyboard.app.core.Updater

class App : Application() {
    val updater by lazy { Updater(this) }
    override fun onCreate() { super.onCreate(); UpdateJob.schedule(this) }
}
