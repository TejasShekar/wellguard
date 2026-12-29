package com.wellguard.services

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.wellguard.R
import com.wellguard.WellGuardApp
import com.wellguard.data.UsageStatsRepository
import com.wellguard.policy.DevicePolicyRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Owns the use/freeze cycle for a single packageName. One service instance
 * multiplexes over any number of packages — each has its own CycleState
 * persisted via CycleStateStore.
 *
 * Primary timer: Handler.postDelayed (accurate while service is alive).
 * Fallback: AlarmManager.setExactAndAllowWhileIdle (Doze-safe; fires if
 * the OEM kills the service). Both end up calling onPhaseTransition —
 * whichever fires first wins, the other sees an already-progressed state
 * and no-ops.
 */
class TimerForegroundService : Service() {

  private val handler = Handler(Looper.getMainLooper())
  private val pendingTransitions = mutableMapOf<String, Runnable>()
  private val pendingWarnings = mutableMapOf<String, Runnable>()

  private lateinit var store: CycleStateStore
  private lateinit var suspender: PackageSuspender
  private lateinit var alarmManager: AlarmManager
  private lateinit var zenController: ZenController
  private lateinit var zenScheduleStore: ZenScheduleStore
  private lateinit var pendingStore: PendingChangeStore
  private lateinit var statusReader: StatusReader
  private lateinit var devicePolicy: DevicePolicyRepository
  private var blockedMessage: String? = null
  private val watchScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private var watchJob: Job? = null
  private val pendingScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onCreate() {
    super.onCreate()
    store = CycleStateStore(this)
    suspender = PackageSuspender(this)
    alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
    zenController = ZenController(this)
    zenScheduleStore = ZenScheduleStore(this)
    pendingStore = PendingChangeStore(this)
    statusReader = StatusReader(this)
    devicePolicy = DevicePolicyRepository(this)
    ensureChannel()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val action = intent?.getStringExtra(EXTRA_ACTION) ?: ACTION_START
    val packageName = intent?.getStringExtra(EXTRA_PACKAGE_NAME)

    Log.i(TAG, "onStartCommand action=$action pkg=$packageName")

    // startForeground must be called within a few seconds of startForegroundService —
    // do this unconditionally so we don't get killed by ANR.
    startForeground(NOTIFICATION_ID, buildStatusNotification(statusReader.read()))
    val zenWasOn = zenController.isActive()

    when (action) {
      ACTION_START -> if (packageName != null) {
        val useMin = intent.getDoubleExtra(EXTRA_USE_MINUTES, DEFAULT_USE_MIN)
        val freezeMin = intent.getDoubleExtra(EXTRA_FREEZE_MINUTES, DEFAULT_FREEZE_MIN)
        startCycle(packageName, useMin, freezeMin, intent.getIntExtra(EXTRA_OPEN_LIMIT, 0))
      }
      ACTION_STOP -> if (packageName != null) stopCycle(packageName)
      ACTION_TRANSITION -> if (packageName != null) onPhaseTransition(packageName)
      ACTION_RESUME -> {
        resumeAllFromStore()
        zenArm()
        pendingOnResume()
        zenController.releaseOrphans()
      }
      ACTION_ZEN_ARM -> zenArm()
      ACTION_ZEN_START -> zenStart()
      ACTION_ZEN_END -> zenSessionEnded()
      ACTION_ZEN_START_NOW ->
        zenStartNow(
          intent?.getDoubleExtra(EXTRA_DURATION_MINUTES, DEFAULT_ZEN_NOW_MIN)
            ?: DEFAULT_ZEN_NOW_MIN
        )
      ACTION_ZEN_STOP_TEST -> if (zenController.isTest()) zenArm() // a real window stays on
      ACTION_ZEN_UNDO_FIRST -> undoFirstZenSave()
      ACTION_PENDING_APPLY -> applyDuePending()
      ACTION_PENDING_ARM -> pendingOnResume()
    }

    refreshNotification()
    if (zenController.isActive() != zenWasOn) notifyZenChanged()
    devicePolicy.setClockLocked(hasRules())
    watchOpens()

    // Let the service exit only if there is genuinely no work: no active cycles
    // AND no active Zen session. A future-armed Zen start alarm will restart us.
    if (store.allActive().isEmpty() && !zenController.isActive()) {
      Log.i(TAG, "no active cycles or Zen, stopping self")
      stopForeground(STOP_FOREGROUND_REMOVE)
      stopSelf()
    }

    return START_STICKY
  }

  override fun onBind(intent: Intent?) = null

  override fun onDestroy() {
    pendingTransitions.values.forEach { handler.removeCallbacks(it) }
    pendingTransitions.clear()
    pendingWarnings.values.forEach { handler.removeCallbacks(it) }
    pendingWarnings.clear()
    watchScope.cancel()
    super.onDestroy()
  }

  /** Is anything on, or waiting, that a changed clock could weaken? */
  private fun hasRules(): Boolean =
    store.allActive().isNotEmpty() || zenController.isActive() ||
      zenScheduleStore.load()?.isActive == true || pendingStore.all().isNotEmpty()

  // ----- Cycle lifecycle -----

  private fun startCycle(packageName: String, useMin: Double, freezeMin: Double, openLimit: Int) {
    if (!CycleState.isValidWindow(useMin) || !CycleState.isValidWindow(freezeMin) ||
      openLimit !in 0..CycleState.MAX_OPENS
    ) {
      Log.e(TAG, "startCycle refused: use=$useMin freeze=$freezeMin opens=$openLimit")
      return
    }
    val now = System.currentTimeMillis()
    val state = CycleState(
      packageName = packageName,
      phase = CycleState.Phase.USE,
      phaseStartedAt = now,
      phaseEndsAt = now,
      useWindowMinutes = useMin,
      freezeWindowMinutes = freezeMin,
      openLimit = openLimit,
    ).entering(CycleState.Phase.USE, now)
    store.save(state)
    applyPhase(state)
    scheduleNextTransition(state)
  }

  private fun stopCycle(packageName: String) {
    cancelScheduled(packageName)
    // Release the app so the user isn't left with it frozen, unless Zen holds it;
    // then Zen releases it. A refused release is retried by releaseOrphans().
    applySuspension(packageName, frozenByCycle = false)
    store.clear(packageName)
  }

  private fun onPhaseTransition(packageName: String) {
    val current = store.load(packageName) ?: run {
      Log.w(TAG, "transition fired for $packageName but no state")
      return
    }
    if (current.isWatching) return // only too many opens end this phase
    val now = System.currentTimeMillis()
    if (now < current.phaseEndsAt - TRANSITION_SLOP_MS) {
      Log.i(TAG, "transition for $packageName fired early (now=$now end=${current.phaseEndsAt}); ignoring")
      return
    }

    val nextPhase = when (current.phase) {
      CycleState.Phase.USE -> CycleState.Phase.FREEZE
      CycleState.Phase.FREEZE -> CycleState.Phase.USE
      CycleState.Phase.IDLE -> return
    }
    enter(current.entering(nextPhase, now))
  }

  private fun enter(next: CycleState) {
    store.save(next)
    applyPhase(next)
    scheduleNextTransition(next)
  }

  // ----- Guards that count opens -----

  /**
   * Keeps one loop running while any guard counts opens, and none otherwise.
   * Android has no "app was opened" callback for us, so we look every few seconds.
   */
  private fun watchOpens() {
    if (store.allActive().none { it.isWatching }) {
      watchJob?.cancel()
      watchJob = null
      OpenCounts.latest = emptyMap()
      return
    }
    if (watchJob?.isActive == true) return
    val counter = OpenCounter(UsageStatsRepository(this))
    val power = getSystemService(PowerManager::class.java)
    watchJob = watchScope.launch {
      while (true) {
        if (power.isInteractive) {
          try {
            checkOpens(counter)
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            Log.e(TAG, "counting opens failed", e)
          }
        }
        delay(WATCH_EVERY_MS)
      }
    }
  }

  private suspend fun checkOpens(counter: OpenCounter) {
    val watching = store.allActive().filter { it.isWatching }
    if (watching.isEmpty()) return
    val before = OpenCounts.latest
    val counts = withContext(Dispatchers.IO) { counter.look(watching, System.currentTimeMillis()) }
    OpenCounts.latest = counts
    watching.forEach { guard ->
      val count = counts?.get(guard.packageName) ?: return@forEach
      if (store.load(guard.packageName) != guard) return@forEach // changed while we counted
      val app = statusReader.appName(guard.packageName)
      val text = statusReader.text()
      val now = System.currentTimeMillis()
      if (count > guard.openLimit) {
        val frozen = guard.entering(CycleState.Phase.FREEZE, now)
        Log.i(TAG, "too many opens: ${guard.packageName} $count > ${guard.openLimit}")
        enter(frozen)
        notifyUpdate(guard.packageName.hashCode(), "$app is frozen", text.tooManyOpens(frozen, now))
      } else if (count == guard.openLimit && count > (before?.get(guard.packageName) ?: count)) {
        notifyUpdate(guard.packageName.hashCode(), text.lastOpenTitle(app), text.lastOpenBody(guard))
      }
    }
    if (counts != before) refreshNotification()
  }

  /** Called on cold-start by BootReceiver. Replays all persisted active cycles. */
  private fun resumeAllFromStore() {
    val active = store.allActive()
    Log.i(TAG, "resumeAllFromStore active=${active.size}")
    val now = System.currentTimeMillis()
    active.forEach { saved ->
      val state = saved.fixedForClock(now)
      if (state != saved) store.save(state)
      if (!state.isWatching && now >= state.phaseEndsAt) {
        // We missed a transition while powered off; fast-forward.
        onPhaseTransition(state.packageName)
      } else {
        applyPhase(state)
        scheduleNextTransition(state)
      }
    }
  }

  // ----- Zen mode -----

  /**
   * (Re)arm Zen from the persisted schedule. Called after JS updates the
   * schedule and on boot. Engages immediately if we're inside a window now,
   * always (re)schedules the next start alarm.
   */
  private fun zenArm() {
    val schedule = zenScheduleStore.load()
    if (schedule == null || !schedule.isActive) {
      if (zenController.isActive()) zenController.disengage()
      cancelZenAlarms()
      Log.i(TAG, "zenArm: no active schedule; cleared")
      return
    }
    val now = System.currentTimeMillis()
    if (ZenTime.isWithinWindow(schedule, now)) {
      val ends = ZenTime.sessionEndMillis(schedule, now)
      zenController.engage(schedule, ends)
      armZenEnd(ends)
    } else if (zenController.isActive()) {
      // Stale session left over from a schedule change — end it.
      zenController.disengage()
    }
    armZenStart(ZenTime.nextStartMillis(schedule, now))
  }

  /** Window-start alarm fired (or Handler equivalent). Engage if truly within. */
  private fun zenStart() {
    val schedule = zenScheduleStore.load() ?: return
    if (!schedule.isActive) return
    val now = System.currentTimeMillis()
    if (ZenTime.isWithinWindow(schedule, now)) {
      val ends = ZenTime.sessionEndMillis(schedule, now)
      zenController.engage(schedule, ends)
      armZenEnd(ends)
    }
    // Re-arm for the next occurrence.
    armZenStart(ZenTime.nextStartMillis(schedule, now))
  }

  /**
   * A session's end alarm fired. Re-check the schedule instead of just ending:
   * a test session can end while a real window is open, and then Zen must stay on.
   */
  private fun zenSessionEnded() = zenArm()

  /** A due END_ZEN_NOW change: end Zen even inside its window, and arm the next start. */
  private fun endZenEarly() {
    zenController.disengage()
    val schedule = zenScheduleStore.load()
    if (schedule != null && schedule.isActive) {
      armZenStart(ZenTime.nextStartMillis(schedule, System.currentTimeMillis()))
    }
  }

  /** Manual/test engage for a fixed duration using the current schedule's allowlist. */
  private fun zenStartNow(durationMinutes: Double) {
    val schedule = zenScheduleStore.load() ?: run {
      Log.w(TAG, "zenStartNow: no schedule saved (need an allowlist)")
      return
    }
    val now = System.currentTimeMillis()
    val ends = now + (durationMinutes * MS_PER_MINUTE).toLong()
    if (!SuspensionPlan.testMayStart(zenController.sessionEndsAt(), ends)) {
      Log.i(TAG, "zenStartNow: a longer session is active; ignoring")
      return
    }
    zenController.engage(schedule, ends, isTest = true)
    armZenEnd(ends)
  }

  /**
   * Remove the first schedule, shortly after it was saved. Not a loosening: there
   * was no rule a moment before. The time check is here, not only in the UI.
   */
  private fun undoFirstZenSave() {
    if (zenScheduleStore.undoLeftMs() <= 0) {
      Log.w(TAG, "undo refused: the undo time is over")
      return
    }
    pendingStore.all().filter { it.isAboutZen }.forEach { pendingStore.remove(it.id) }
    PendingNotifier.show(this, pendingStore.all())
    armPendingAlarm()
    zenScheduleStore.clear()
    zenArm()
  }

  private fun armZenStart(at: Long) {
    val pi = zenPendingIntent(ACTION_ZEN_START, ZEN_START_REQ)
    scheduleExactAlarm(at, pi)
    Log.i(TAG, "armZenStart at=$at")
  }

  private fun armZenEnd(at: Long) {
    val pi = zenPendingIntent(ACTION_ZEN_END, ZEN_END_REQ)
    scheduleExactAlarm(at, pi)
    Log.i(TAG, "armZenEnd at=$at")
  }

  private fun cancelZenAlarms() {
    alarmManager.cancel(zenPendingIntent(ACTION_ZEN_START, ZEN_START_REQ))
    alarmManager.cancel(zenPendingIntent(ACTION_ZEN_END, ZEN_END_REQ))
  }

  private fun scheduleExactAlarm(at: Long, pi: PendingIntent) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
      alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    } else {
      alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }
  }

  private fun zenPendingIntent(action: String, requestCode: Int): PendingIntent {
    val intent = Intent(this, TimerForegroundService::class.java).apply {
      this.action = action
      putExtra(EXTRA_ACTION, action)
    }
    return PendingIntent.getService(
      this,
      requestCode,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }

  private fun pendingOnResume() {
    if (pendingStore.due(System.currentTimeMillis()).isNotEmpty()) {
      applyDuePending()
    } else {
      armPendingAlarm()
    }
  }

  private fun armPendingAlarm() {
    val next = pendingStore.nextEffectiveAt()
    val pi = pendingIntent()
    if (next == null) {
      alarmManager.cancel(pi)
      Log.i(TAG, "pending: no queued changes")
      return
    }
    // Still here after its time means it failed (only REMOVE_APP is kept then): try again later.
    val now = System.currentTimeMillis()
    scheduleExactAlarm(if (next <= now) now + RETRY_MS else next, pi)
    Log.i(TAG, "pending: armed for $next (${pendingStore.all().size} queued)")
  }

  private fun pendingIntent(): PendingIntent {
    val intent = Intent(this, TimerForegroundService::class.java).apply {
      action = ACTION_PENDING_APPLY
      putExtra(EXTRA_ACTION, ACTION_PENDING_APPLY)
    }
    return PendingIntent.getService(
      this,
      PENDING_REQ,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }

  private fun applyDuePending() {
    val due = pendingStore.due(System.currentTimeMillis())
    if (due.isEmpty()) {
      armPendingAlarm()
      return
    }
    val (removal, changes) = due.partition { it.type == PendingChange.Type.REMOVE_APP }
    changes.forEach { change ->
      val what = statusReader.text().describe(change) // before applying: it may delete the name
      runCatching { applyPending(change) }
        .onSuccess { notifyUpdate(change.id.hashCode(), "Your change is done", what) }
        .onFailure {
          Log.e(TAG, "pending apply failed ${change.type}: ${it.message}")
          notifyUpdate(change.id.hashCode(), "Your change failed", what)
        }
      pendingStore.remove(change.id)
      Log.i(TAG, "pending applied ${change.type} pkg=${change.packageName}")
    }
    if (removal.isNotEmpty()) removeWellGuard()
    val remaining = pendingStore.all()
    if (remaining.isEmpty()) {
      PendingNotifier.cancel(this)
      alarmManager.cancel(pendingIntent())
    } else {
      PendingNotifier.show(this, remaining)
      armPendingAlarm()
    }
    refreshNotification()
  }

  /**
   * A due REMOVE_APP change. Order matters: once we are not Device Owner we can't
   * free apps any more, so free everything and check it first. If something is
   * still frozen, or Android refuses, the change stays and is tried again.
   */
  private fun removeWellGuard() {
    val cycles = store.allActive().map { it.packageName }
    val touched = (cycles + zenController.heldPackages() + suspender.launchablePackages()).toSet()
    runCatching {
      cycles.forEach { stopCycle(it) }
      zenScheduleStore.clear()
      zenArm()
      suspender.setSuspended(touched.filter(suspender::isSuspended), false)
      val stuck = touched.filter(suspender::isSuspended)
      check(stuck.isEmpty()) { "still frozen: $stuck" }
      devicePolicy.giveUpDeviceOwner()
    }.onSuccess {
      Log.i(TAG, "WellGuard gave up Device Owner")
      pendingStore.all().forEach { pendingStore.remove(it.id) }
      val uninstall = Intent(Intent.ACTION_DELETE, Uri.fromParts("package", packageName, null))
      notifyUpdate(
        REMOVED_ID,
        "WellGuard is off",
        "All your apps are free. Tap here to uninstall WellGuard.",
        onTap = PendingIntent.getActivity(this, REMOVED_ID, uninstall, PendingIntent.FLAG_IMMUTABLE),
      )
    }.onFailure {
      Log.e(TAG, "remove failed: ${it.message}")
      notifyUpdate(REMOVED_ID, "WellGuard could not be removed yet", "It tries again in 15 minutes.")
    }
  }

  private fun applyPending(change: PendingChange) {
    when (change.type) {
      PendingChange.Type.STOP_CYCLE ->
        change.packageName?.let { stopCycle(it) }
      PendingChange.Type.REMOVE_GUARD -> {
        val pkg = change.packageName
        if (pkg != null) {
          stopCycle(pkg)
          pendingScope.launch {
            runCatching {
              (applicationContext as WellGuardApp).container.appConfigs.remove(pkg)
            }.onFailure { Log.e(TAG, "pending remove guard failed: ${it.message}") }
          }
        }
      }
      PendingChange.Type.SAVE_ZEN -> {
        val payload = change.payload
        if (payload != null) {
          val parsed = ZenSchedule.fromJson(payload)
          zenScheduleStore.save(parsed)
          if (zenScheduleStore.activeId() == parsed.id) {
            zenArm()
          }
        }
      }
      PendingChange.Type.CLEAR_ZEN -> {
        zenScheduleStore.clear()
        zenArm()
      }
      PendingChange.Type.END_ZEN_NOW -> endZenEarly()
      PendingChange.Type.CREATE_PROFILE -> {
        val payload = change.payload
        if (payload != null) {
          zenScheduleStore.save(ZenSchedule.fromJson(payload))
        }
      }
      PendingChange.Type.SWITCH_PROFILE -> {
        val profileId = change.payload
        if (profileId != null) {
          zenScheduleStore.setActiveId(profileId)
          zenArm()
        }
      }
      PendingChange.Type.DELETE_PROFILE -> {
        val profileId = change.payload
        if (profileId != null) {
          val wasActive = zenScheduleStore.activeId() == profileId
          zenScheduleStore.delete(profileId)
          if (wasActive) {
            zenArm()
          }
        }
      }
      PendingChange.Type.REMOVE_APP -> error("handled by removeWellGuard")
    }
  }

  // ----- Side effects -----

  private fun applyPhase(state: CycleState) =
    applySuspension(state.packageName, frozenByCycle = state.phase == CycleState.Phase.FREEZE)

  private fun applySuspension(packageName: String, frozenByCycle: Boolean) {
    val suspend = SuspensionPlan.shouldSuspend(
      packageName,
      frozenByCycles = if (frozenByCycle) setOf(packageName) else emptySet(),
      heldByZen = zenController.heldPackages(),
    )
    suspender.setSuspended(listOf(packageName), suspend)
  }

  // ----- Scheduling -----

  private fun scheduleNextTransition(state: CycleState) {
    cancelScheduled(state.packageName)
    if (state.isWatching) return // no end time; watchOpens() ends it
    val delay = (state.phaseEndsAt - System.currentTimeMillis()).coerceAtLeast(0L)

    // Primary: in-process Handler.
    val runnable = Runnable {
      val self = Intent(this, TimerForegroundService::class.java).apply {
        putExtra(EXTRA_ACTION, ACTION_TRANSITION)
        putExtra(EXTRA_PACKAGE_NAME, state.packageName)
      }
      startService(self)
    }
    handler.postDelayed(runnable, delay)
    pendingTransitions[state.packageName] = runnable

    // Fallback: AlarmManager for Doze-safe wake.
    val pi = transitionPendingIntent(state.packageName)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
      alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, state.phaseEndsAt, pi)
    } else {
      alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, state.phaseEndsAt, pi)
    }

    // Warning: fire a heads-up notification shortly before USE→FREEZE so the
    // user can save in-progress work. Skip if phase is too short (dev cycles)
    // or if the phase is FREEZE (unfreezing is not lossy).
    if (state.phase == CycleState.Phase.USE) {
      scheduleFreezeWarning(state)
    }
  }

  private fun scheduleFreezeWarning(state: CycleState) {
    val phaseDurationMs = state.phaseEndsAt - state.phaseStartedAt
    // Skip only if the phase is shorter than the lead — otherwise the warning
    // would fire before or at the same moment the phase started.
    if (phaseDurationMs <= WARNING_LEAD_MS) {
      Log.i(TAG, "skipping freeze warning (phase=${phaseDurationMs}ms <= lead=${WARNING_LEAD_MS}ms)")
      return
    }

    val warnAt = state.phaseEndsAt - WARNING_LEAD_MS
    val delay = (warnAt - System.currentTimeMillis()).coerceAtLeast(0L)
    Log.i(TAG, "scheduled freeze warning for ${state.packageName} in ${delay}ms")
    val warning = Runnable { showFreezeWarning(state.packageName) }
    handler.postDelayed(warning, delay)
    pendingWarnings[state.packageName] = warning
  }

  private fun showFreezeWarning(packageName: String) {
    Log.i(TAG, "firing freeze warning for $packageName")
    val seconds = WARNING_LEAD_MS / 1000
    val notification = NotificationCompat.Builder(this, WARNING_CHANNEL_ID)
      .setContentTitle("${statusReader.appName(packageName)} freezes in $seconds seconds")
      .setContentText("Save your work now.")
      .setSmallIcon(R.drawable.ic_stat_wellguard)
      .setContentIntent(PendingNotifier.openApp(this))
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setCategory(NotificationCompat.CATEGORY_REMINDER)
      .setAutoCancel(true)
      .setTimeoutAfter(WARNING_LEAD_MS)
      .build()
    getSystemService(NotificationManager::class.java)
      .notify(warningNotificationId(packageName), notification)
  }

  private fun cancelScheduled(packageName: String) {
    pendingTransitions.remove(packageName)?.let { handler.removeCallbacks(it) }
    alarmManager.cancel(transitionPendingIntent(packageName))
    pendingWarnings.remove(packageName)?.let { handler.removeCallbacks(it) }
    getSystemService(NotificationManager::class.java)
      .cancel(warningNotificationId(packageName))
  }

  private fun warningNotificationId(packageName: String): Int =
    WARNING_NOTIFICATION_BASE + (packageName.hashCode() and 0x7FFF)

  private fun transitionPendingIntent(packageName: String): PendingIntent {
    val intent = Intent(this, TimerForegroundService::class.java).apply {
      action = "$ACTION_TRANSITION:$packageName"
      putExtra(EXTRA_ACTION, ACTION_TRANSITION)
      putExtra(EXTRA_PACKAGE_NAME, packageName)
    }
    return PendingIntent.getService(
      this,
      packageName.hashCode(),
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }

  // ----- Notification -----

  private fun ensureChannel() {
    val mgr = getSystemService(NotificationManager::class.java)
    if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
      mgr.createNotificationChannel(
        NotificationChannel(CHANNEL_ID, "Current status", NotificationManager.IMPORTANCE_LOW)
          .apply { description = "Shows what is frozen and until when, while Zen or a guard is running" }
      )
    }
    if (mgr.getNotificationChannel(UPDATE_CHANNEL_ID) == null) {
      mgr.createNotificationChannel(
        NotificationChannel(UPDATE_CHANNEL_ID, "Updates", NotificationManager.IMPORTANCE_DEFAULT)
          .apply { description = "Zen started or ended, and waiting changes that are done" }
      )
    }
    if (mgr.getNotificationChannel(WARNING_CHANNEL_ID) == null) {
      mgr.createNotificationChannel(
        NotificationChannel(
          WARNING_CHANNEL_ID,
          "Freeze warnings",
          NotificationManager.IMPORTANCE_HIGH,
        ).apply {
          description = "Heads-up alert shortly before an app is about to freeze"
        }
      )
    }
  }

  /** Updates everything Android shows for us: the status notification and the frozen-app message. */
  private fun refreshNotification() {
    val status = statusReader.read()
    getSystemService(NotificationManager::class.java)
      .notify(NOTIFICATION_ID, buildStatusNotification(status))
    val message = statusReader.text().blocked(status)
    if (message != blockedMessage) {
      devicePolicy.setBlockedMessage(message)
      blockedMessage = message
    }
  }

  private fun buildStatusNotification(status: Status): Notification {
    val text = statusReader.text()
    val details = text.details(status)
    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setContentTitle(text.title(status))
      .setContentText(details.joinToString(" "))
      .setStyle(NotificationCompat.BigTextStyle().bigText(details.joinToString("\n")))
      .setSmallIcon(R.drawable.ic_stat_wellguard)
      .setContentIntent(PendingNotifier.openApp(this))
      .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .build()
  }

  private fun notifyZenChanged() {
    val status = statusReader.read()
    val text = statusReader.text()
    if (status.zenOn) {
      // The status notification stays and says the same, so this one goes away by itself.
      notifyUpdate(ZEN_UPDATE_ID, "Zen started", text.title(status), timeoutMs = 10_000L)
    } else {
      val frozen = status.frozenGuards.size
      notifyUpdate(
        ZEN_UPDATE_ID,
        "Zen ended",
        if (frozen == 0) "Your apps work again." else "Guards still freeze $frozen of your apps.",
      )
    }
  }

  private fun notifyUpdate(
    id: Int,
    title: String,
    body: String,
    timeoutMs: Long = 0L,
    onTap: PendingIntent = PendingNotifier.openApp(this),
  ) {
    val notification = NotificationCompat.Builder(this, UPDATE_CHANNEL_ID)
      .setContentTitle(title)
      .setContentText(body)
      .setSmallIcon(R.drawable.ic_stat_wellguard)
      .setContentIntent(onTap)
      .setAutoCancel(true)
      .setTimeoutAfter(timeoutMs)
      .build()
    // Tagged, so these ids can't replace the status or queue notifications.
    getSystemService(NotificationManager::class.java).notify(UPDATE_TAG, id, notification)
  }

  companion object {
    private const val TAG = "WellGuardTimer"
    private const val CHANNEL_ID = "wellguard_timer"
    private const val WARNING_CHANNEL_ID = "wellguard_warnings"
    private const val UPDATE_CHANNEL_ID = "wellguard_updates"
    private const val UPDATE_TAG = "update"
    private const val ZEN_UPDATE_ID = 1
    private const val REMOVED_ID = 2
    private const val WATCH_EVERY_MS = 3_000L
    private const val RETRY_MS = 15 * 60_000L
    private const val NOTIFICATION_ID = 9101
    private const val WARNING_NOTIFICATION_BASE = 9200
    private const val MS_PER_MINUTE = 60_000L
    private const val TRANSITION_SLOP_MS = 500L
    private const val WARNING_LEAD_MS = 10_000L
    private const val DEFAULT_USE_MIN = 10.0
    private const val DEFAULT_FREEZE_MIN = 60.0
    private const val DEFAULT_ZEN_NOW_MIN = 1.0
    private const val ZEN_START_REQ = 7001
    private const val ZEN_END_REQ = 7002
    private const val PENDING_REQ = 7003

    const val EXTRA_ACTION = "action"
    const val EXTRA_PACKAGE_NAME = "packageName"
    const val EXTRA_USE_MINUTES = "useMinutes"
    const val EXTRA_FREEZE_MINUTES = "freezeMinutes"
    const val EXTRA_OPEN_LIMIT = "openLimit"
    const val EXTRA_DURATION_MINUTES = "durationMinutes"

    const val ACTION_START = "start"
    const val ACTION_STOP = "stop"
    const val ACTION_TRANSITION = "transition"
    const val ACTION_RESUME = "resume"
    const val ACTION_ZEN_ARM = "zen_arm"
    const val ACTION_ZEN_START = "zen_start"
    const val ACTION_ZEN_END = "zen_end"
    const val ACTION_ZEN_START_NOW = "zen_start_now"
    const val ACTION_ZEN_STOP_TEST = "zen_stop_test"
    const val ACTION_ZEN_UNDO_FIRST = "zen_undo_first"
    const val ACTION_PENDING_APPLY = "pending_apply"
    const val ACTION_PENDING_ARM = "pending_arm"
  }
}
