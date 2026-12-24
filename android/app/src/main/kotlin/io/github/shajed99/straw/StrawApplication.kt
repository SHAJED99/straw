package io.github.shajed99.straw

import android.app.Application
import io.github.shajed99.straw.core.ServiceLocator

class StrawApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        ServiceLocator.init(this)
    }
}
