package io.github.shajed99.straw

import android.app.Application
import io.github.shajed99.straw.core.ServiceLocator

class StrawApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        io.github.shajed99.straw.core.Diagnostics.init(this)
        ServiceLocator.init(this)
    }
}
