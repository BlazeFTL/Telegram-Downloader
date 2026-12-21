package com.blazeftl.tgdownloader

import android.app.Application

class TgApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        Downloads.init(this)
        Tg.init(this)
    }
}
