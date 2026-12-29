package com.wellguard

import android.app.Application

class WellGuardApp : Application() {

  lateinit var container: AppContainer

  override fun onCreate() {
    super.onCreate()
    container = AppContainer(this)
    container.devicePolicy.describeDevice()
  }
}
