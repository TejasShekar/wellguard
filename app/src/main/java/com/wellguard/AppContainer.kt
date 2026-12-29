package com.wellguard

import android.content.Context
import com.wellguard.data.AppConfigStore
import com.wellguard.data.UsageStatsRepository
import com.wellguard.policy.DevicePolicyRepository
import com.wellguard.services.CycleController
import com.wellguard.services.ZenRepository
import com.wellguard.services.PendingRepository
import com.wellguard.services.StatusReader

class AppContainer(context: Context) {

  private val appContext = context.applicationContext

  val devicePolicy = DevicePolicyRepository(appContext)
  val cycleController = CycleController(appContext)
  val zen = ZenRepository(appContext)
  val pending = PendingRepository(appContext)
  val usageStats = UsageStatsRepository(appContext)
  val status = StatusReader(appContext)
  val appConfigs = AppConfigStore(appContext)
}
