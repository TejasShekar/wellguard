# WellGuard — agent/project notes (native Android)

WellGuard is a friction-based digital-wellbeing app for Android. Per-app
use→freeze cycles and a scheduled allowlist "Zen" window are enforced at the
OS level via Device Policy Manager under Device Owner. GPL-3.0, sideloaded,
alpha. This repo is the native Kotlin/Jetpack Compose implementation; it was
ported (2026-12-12) from a React Native prototype whose enforcement code —
`TimerForegroundService`, `ZenController`, the stores, `BootReceiver`,
`DeviceAdminReceiver` — moved over **verbatim**. Design rationale, rejected
alternatives, and the v2 plan live in [`ROADMAP.md`](./ROADMAP.md).

## Where things live

- `services/` — enforcement. Runs with the UI dead; never route enforcement
  decisions through the UI layer.
- `services/SuspensionPlan.kt` + `PackageSuspender.kt` — who may freeze an app. An app is suspended while its cycle is in FREEZE **or** the live Zen session holds it (`ZenState.suspendedByZen`), and released only when neither wants it. `PackageSuspender` is the only class that calls DPM suspend; it returns what was refused (all of it if the call threw), and never suspends what `EssentialApps.alwaysOpen()` returns: WellGuard, Settings (it hosts the boot-time home screen; see ROADMAP §5), the default Phone app and the home screen. `ZenController.releaseOrphans()` runs on every resume and frees suspended apps that no owner wants.
- `receivers/BootReceiver.kt` — resumes the service after boot, after an app update (Android drops our alarms and timers then), and when the clock or time zone changes.
- **Two kinds of guard, one record.** `CycleState.openLimit` 0 is a timer guard (use → freeze by the clock). More than 0 counts opens: phase USE has no end (`isWatching`, `phaseEndsAt` means nothing), and more than `openLimit` visits within `useWindowMinutes` starts FREEZE. The service looks at usage events every 3 seconds while the screen is on (`watchOpens()`); `OpenCounter.visits` is the pure, tested counting rule (back within 30 s is the same visit). Always check `isWatching` before using `phaseEndsAt`. An app has one guard, of one kind.
- `services/LockoutFailsafe.kt` — frees apps whose Zen session or freeze is over (or ends impossibly late, which means the clock was wrong). It is the first line of `WellGuardApp.onCreate` and also runs in `MainActivity.onResume`, so a crash anywhere else can't keep apps frozen. Keep it small and independent of the service, UI and `AppContainer`.
- `services/CycleStateStore.kt`, `ZenSchedule.kt` (incl. `ZenTime`), `ZenState.kt` — persisted contracts: SharedPreferences files `wellguard.cycle` / `wellguard.zen` / `wellguard.zen.state` and their JSON shapes are read by the service and BootReceiver. Additive changes only unless a task explicitly redefines the format. `ZenSchedule` carries `id`/`name` (defaults keep legacy JSON parsing); the store keeps per-profile entries `schedule:<id>` + `activeId` in `wellguard.zen`, reads the legacy single `schedule` key as the "default" profile fallback, and `load()` returns the ACTIVE profile. Deleting the active profile clears activeId (no fallback).
- `policy/EssentialApps.kt` — finds the phone's own Phone, home, Clock, Messages, Maps and UPI payment apps. Clock, Messages and Maps are ticked in a new Zen profile; payment apps are only labelled, because chat and shopping apps can pay too.
- `policy/DevicePolicyRepository.kt` — Device Owner checks, suspend calls,
  installed-apps query.
- `data/AppConfigStore.kt` — DataStore (`wellguard-config`) config store;
  the service never reads it (windows arrive via intent extras).
- `data/UsageStatsRepository.kt`, `services/CycleController.kt`, `services/ZenRepository.kt` — thin bridges from UI to service; the two Zen/Cycle ones expose StateFlows fed by store change listeners. `ZenRepository` also exposes `profiles` (all ZenSchedules); `setSchedule` saves + activates, `saveProfile` saves without activating.
- `services/PendingChangeStore.kt` / `PendingRepository.kt` / `PendingNotifier.kt` — delayed recovery: weakening actions queue as `PendingChange`s in `wellguard.pending` (a re-request replaces the same type+package+profile; only one SWITCH_PROFILE can wait), apply in the service at `effectiveAt` (exact alarm; also checked on boot-resume, and BootReceiver wakes the service when only pendings exist). `PendingRepository.DELAY_MS` (7 days) is the single delay source. Types: STOP_CYCLE, REMOVE_GUARD, SAVE_ZEN, CLEAR_ZEN, END_ZEN_NOW, CREATE_PROFILE, SWITCH_PROFILE, DELETE_PROFILE, REMOVE_APP. A due REMOVE_APP runs last (`removeWellGuard()`): it stops everything, frees every app and checks that, and only then gives up Device Owner, because afterwards we can no longer free apps. If a step fails, the request stays and is tried again after 15 minutes. END_ZEN_NOW is legacy: the UI no longer creates it (a 7-day wait can't end the current session), but queued ones must still parse and apply.
- User-facing status wording lives in `services/StatusText.kt` (pure, tested) + `ClockText.kt`; `StatusReader.kt` reads the live `Status`. The UI, all notifications and the "Can't open this app" message use these, so change wording there, not in screens. `DevicePolicyRepository.describeDevice()` sets the organization name ("you (WellGuard)") and support messages.
- `ui/` — Compose: `theme/` (minimal-mono palette ported from RN), `home/` (first tab: what is frozen, what is next, waiting changes; `StatusViewModel` is shared with Guards and Zen), `gate/`, `guards/`, `zen/` (incl. focus profiles), `insights/`, `settings/`, shared components (incl. `DelayedConfirmDialog`), `AppShell`.
- `MainActivity` owns the ViewModels (gate/status/guards/zen/insights) (created via `ViewModelProvider`)
  and refreshes the permission gate on `onResume`.

## Hard rules

- `applicationId "com.wellguard"` and the component
  `com.wellguard/.receivers.DeviceAdminReceiver` **never change** — Device
  Owner is bound to them (see ROADMAP §4). The display name may change;
  the package id may not.
- AGP 9 has built-in Kotlin support: do **not** apply the
  `org.jetbrains.kotlin.android` plugin (AGP rejects it). The Compose
  compiler plugin (`org.jetbrains.kotlin.plugin.compose`) is required.
- Package versions are pinned in `gradle/libs.versions.toml` — change them
  deliberately, in the catalog only.
- `minSdk 29` (Android 10), `targetSdk 36`, `compileSdk 37.1`.
- DPM-suspended apps cannot launch, so the (future) AccessibilityService
  fallback and DPM enforcement are mutually exclusive — never run both.
- Never call `setPackagesSuspended` outside `PackageSuspender`, and never unsuspend without asking `SuspensionPlan`. `ACTION_ZEN_END` re-checks the schedule (`zenArm`), so it cannot end Zen inside a real window; only a due `END_ZEN_NOW` can.
- Weakening changes are delayed 7 days via pendings: stop/remove guard, edit/clear Zen, create/switch/delete profiles. The first-ever guard/profile is instant (it can only tighten). Starting cycles and Zen test-starts stay instant.
- **Lockout limits.** A Zen window is at most 16 h (`ZenSchedule.MAX_LENGTH_MINUTES`; `fromJson` cuts longer ones, and the same start and end time counts as 24 h). Guard use/freeze times are at most 24 h. The first Zen schedule can be undone for 10 minutes (`ZenScheduleStore.saveFirst`/`undoLeftMs`, counted in time since boot, checked in the service). "Stop test" works only on a session started as a test (`ZenState.isTest`).
- **No master key, no instant removal.** A universal/creator unlock key and an instant in-app Remove button were both considered and rejected (attack-vector/social-engineering/OSS-trust reasons in ROADMAP §2). Removal paths stay deliberately effortful: queued delayed removal (`REMOVE_APP`, 7 days, in Settings), Settings Device Owner removal, ADB, factory reset. If a break-glass lane is ever revisited, the only acceptable shape is opt-in at setup, per-install asymmetric signed tokens — see ROADMAP §2.
- **Pendings are wall-clock based; the clock is locked instead.** While a rule is on or a change waits, `DevicePolicyRepository.setClockLocked` sets `DISALLOW_CONFIG_DATE_TIME` and turns on automatic time and time zone (the service updates it after every action). Monotonic elapsed-time accumulation is still planned as a second layer (ROADMAP §7); do not build new wall-clock-dependent security decisions on `effectiveAt` alone.

## Build / test

```sh
export JAVA_HOME=$HOME/.local/opt/jdk21   # or any JDK 17+
./gradlew :app:assembleDebug              # debug APK (bundles nothing extra)
./gradlew :app:testDebugUnitTest          # ZenTime math + JSON round-trips
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell dpm set-device-owner com.wellguard/.receivers.DeviceAdminReceiver
```

Memory note (13GB dev machine): daemon heaps are capped in `gradle.properties`
(Gradle 1536m + Kotlin daemon 1024m, workers.max=2). Run `./gradlew --stop`
when idle to reclaim daemon memory entirely.

`local.properties` (git-ignored) holds `sdk.dir`; release signing reads
`keystore.properties` at the repo root and falls back to debug signing when
absent (see RELEASING.md).

## Validation protocol (before claiming a feature works)

1. Unit tests green (`testDebugUnitTest`).
2. On a fresh device/AVD with no Google account, work profile, or guest user:
   Device Owner command succeeds, gate passes.
3. 1-min use / 1-min freeze cycle on an app; check logcat tag `WellGuardTimer`;
   reboot mid-cycle and confirm it resumes.
4. 1-minute Zen test window ("Test: start 1 min"): non-allowlisted apps
   suspend and restore on exit; mid-FREEZE apps stay frozen after Zen ends.
5. Delayed-change check: queue a stop from the UI; verify the pending persisted at exactly +7d, the ongoing notification posted, and the cycle unaffected. (Due-apply is unit-tested; live clock-jump was denied on production builds.)
6. Locked-reboot check: reboot with an active cycle; confirm resume fires at first unlock (`WellGuardBoot` log) and the phase fast-forwards. Shell-granted usage appops may revert across reboot in tests — re-grant (`cmd appops set --uid …`) or use the in-app Settings grant.
