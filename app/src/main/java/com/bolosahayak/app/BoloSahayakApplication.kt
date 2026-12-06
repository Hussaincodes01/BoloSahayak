package com.bolosahayak.app

import android.app.Application
import com.bolosahayak.app.di.ServiceLocator

class BoloSahayakApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        ServiceLocator.init(this)
    }
}
