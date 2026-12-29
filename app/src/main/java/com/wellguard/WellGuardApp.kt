package com.wellguard

import android.app.Application
import com.wellguard.services.LockoutFailsafe

class WellGuardApp : Application() {

  lateinit var container: AppContainer

  override fun onCreate() {
    super.onCreate()
    // First, so a crash further down can't keep apps frozen for ever.
    LockoutFailsafe.run(this)
    container = AppContainer(this)
    container.devicePolicy.describeDevice()
  }
}
