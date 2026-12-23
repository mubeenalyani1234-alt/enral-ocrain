package com.enralocrain

import android.app.Application
import android.content.Context

class EnralApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        context = applicationContext
    }
    companion object {
        lateinit var context: Context
            private set
    }
}
