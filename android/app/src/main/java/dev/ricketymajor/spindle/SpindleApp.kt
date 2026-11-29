package dev.ricketymajor.spindle

import android.app.Application

class SpindleApp : Application() {
    val container by lazy { AppContainer(this) }
}
