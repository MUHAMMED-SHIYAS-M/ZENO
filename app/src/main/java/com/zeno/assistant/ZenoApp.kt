package com.zeno.assistant

import android.app.Application
import com.zeno.assistant.core.common.AppContainer

class ZenoApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
