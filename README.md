# WellGuard

**A friction-based digital wellbeing tool for Android that you can't wriggle out of.**

Most screen-time apps are a suggestion — you disable them the moment willpower dips. WellGuard blocks apps at the **operating-system level** using Android's `DevicePolicyManager`, so the wall holds even if you try to force-stop or uninstall it. It's a commitment device: you set the rules while you're clear-headed, and your future self can't quietly undo them.

Phones used to be tools you picked up with intent — a call, a message, a map. The modern phone is an attention slot machine engineered to interrupt that intent. WellGuard bets the other way: restore the older bargain by making the future, distracted you unable to renegotiate rules the clear-headed you set. Tightening is instant; loosening takes time; nobody else decides for you.

> ⚠️ **Alpha.** Android-only, sideloaded (not on the Play Store), and requires a one-time ADB setup. Built for people who want *real* enforcement and don't mind a terminal. `WellGuard` is a working title.

**License:** [GPL-3.0](./LICENSE) · **Platform:** Android 10+ (API 29) · **Stack:** Kotlin + Jetpack Compose (Material 3), single-activity

---

## What it does

- **Guards** — per-app **use → freeze** cycles. Give Instagram 10 minutes of use, then 60 minutes frozen, on repeat. During freeze the app is suspended at the OS level and simply won't open. Cycles survive reboots and Doze.
- **Too many opens** — or let a guard count instead: open an app more than, say, 5 times in an hour, and it freezes for 30 minutes. Coming back within 30 seconds counts as the same visit.
- **Zen mode** — a scheduled **allowlist window**. Between (say) 23:00 and 09:00, *everything* except a handful of apps you choose — calls, messages, camera — is suspended. The phone drops to "basic mode" so your morning doesn't start on a doomscroll.
- **A way out** — ask for removal in Settings; after 7 days WellGuard frees all apps, gives up control of the phone and lets you uninstall it. While a rule is on, Android's date and time settings are locked, so moving the clock can't skip the wait.
- **Essential apps stay reachable** — Phone, Settings and your home screen can never be frozen. Zen starts with your Clock, Messages and Maps apps allowed, and warns you if your alarm app would be frozen.
- **Safe against mistakes** — a Zen window can last 16 hours at most, your first schedule can be undone for 10 minutes, and a test can be stopped at any time. If WellGuard itself crashes, apps are still freed when their time is over and WellGuard next starts.
- **Delayed changes** — weakening your own rules (stopping or removing a guard, editing/clearing Zen, switching profiles) is queued behind a non-cancellable **7-day delay**, with a persistent notification until it applies. Willpower dips pass; the delay outlasts them.
- **Unbypassable by design** — because enforcement is OS-level via Device Owner, Android greys out the uninstall button and force-stop doesn't stop the blocking. Removing it is deliberately effortful (a 7-day wait in Settings, ADB, or a factory reset), not a moment-of-weakness tap.

Enforcement runs entirely in a native foreground service — it keeps working even if the UI process is dead.

## How the blocking works

WellGuard runs as an Android **Device Owner** (set once over ADB). That privilege lets it call `DevicePolicyManager.setPackagesSuspended()` to suspend/unsuspend apps at the package level. Android refuses to suspend system-critical packages (such as the emergency dialer, the default dialer and the active launcher), and WellGuard itself never suspends Settings, so no configuration can brick the phone — emergency calling always survives.

## Status & roadmap

**In this alpha (`v0.1.0-alpha` published, debug-signed):** Guards cycles, Zen + focus profiles, usage insights, delayed weakening changes, and the permission gate — native Kotlin/Compose throughout. Developed and hardware-validated on stock/near-stock Android (Pixel, Motorola, Nothing class). Aggressive OEM skins (OnePlus/OxygenOS, Xiaomi/MIUI-HyperOS, Samsung/One UI) are scheduled for alpha-cycle battery-kill testing via contributor devices — see RELEASING.md. The user journey, principles, and critical-scenario coverage are documented in ROADMAP §7.

**Planned (v2):**
- **Accountability (in progress)** — weakening changes already queue behind the non-cancellable 7-day delay above. Offline TOTP approval from a trusted person may follow if real-world use shows the delay alone is insufficient. No backend either way.
- An AccessibilityService fallback ("Reduced mode") for devices where Device Owner can't be set — deferred past alpha (see ROADMAP §3).

Design notes, rejected alternatives, and the reasoning behind all of the above are in [`ROADMAP.md`](./ROADMAP.md).

---

## Development

### Prerequisites

- **JDK 17+** (JDK 21 used in development; Gradle toolchain picks up `JAVA_HOME`)
- **Android Studio** with the Android SDK (Platform 37.1, Build-Tools 37.x), or the standalone SDK with `ANDROID_HOME` set
- An **Android emulator** (Pixel 9 / API 36+ recommended) or a real device

No Node, Metro, or JavaScript toolchain is involved — this is a pure Gradle/Kotlin project.

### Emulator / device requirements (important)

Device Owner **cannot be set** if any of these exist on the device:

- Google accounts signed in (Settings → Passwords & accounts)
- A work profile (employer MDM)
- Guest user, private space, or cloned app profiles

Use a fresh device/AVD with none of the above. Skip signing into Google when the setup wizard prompts.

### Build & install

```sh
# fresh clone: set sdk.dir in local.properties, or export ANDROID_HOME
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Tests:

```sh
./gradlew :app:testDebugUnitTest
```

### One-time Device Owner setup

After the first install:

```sh
adb shell dpm set-device-owner com.wellguard/.receivers.DeviceAdminReceiver
```

This must succeed for the app to function. If it fails, re-check the requirements above.

### Permissions

The in-app setup gate surfaces each one with a button:

- **Device Owner** — the ADB command above
- **Notifications** — runtime prompt (foreground-service + pre-freeze warnings)
- **Usage Access** — deep-links to Settings
- **Battery Optimization** — one-tap whitelist; aggressive OEMs (OnePlus, Xiaomi, Samsung) may need extra steps ([dontkillmyapp.com](https://dontkillmyapp.com))

### Project layout

```
app/src/main/java/com/wellguard/
├── MainActivity.kt            single Compose activity (owns gate/guards/zen/insights ViewModels)
├── WellGuardApp.kt            Application + manual DI container
├── AppContainer.kt            repository wiring
├── policy/                    DevicePolicyRepository (Device Owner + installed-apps query)
├── services/                  TimerForegroundService (cycle engine), ZenController,
│                              CycleStateStore, Zen*/Pending* stores — enforcement, UI-independent
├── data/                      AppConfigStore (DataStore), UsageStatsRepository
└── ui/                        theme/, gate/, guards/, zen/, settings/, AppShell
```

The enforcement classes under `services/`/`receivers/` were ported **verbatim** from the earlier React Native prototype — cycle state still lives in the same SharedPreferences files (`wellguard.cycle`, `wellguard.zen`) with the same JSON shapes.

### Troubleshooting

| Symptom | Fix |
|---|---|
| `dpm set-device-owner` fails | Remove Google accounts / work profile / guest user, retry |
| Device Owner app won't force-stop | Expected — `adb install -r` the debug APK to restart the process |
| Gradle can't find Java | Export `JAVA_HOME` pointing at a JDK 17+ install |
| Gradle can't find the SDK | Set `sdk.dir` in `local.properties` (git-ignored) or export `ANDROID_HOME` |

### Testing the native engine directly (dev-only)

`app/src/debug/AndroidManifest.xml` exports `TimerForegroundService` in **debug builds only** (guarded by `android.permission.DUMP`) so you can drive cycles from `adb` without the UI: **Warning:** newer Android supports `--ed` (double extras) below, but Android ≤11 `am` has no `--ed` and Float extras are *not* coerced by `Bundle.getDoubleExtra` (the service silently falls back to 10/60 defaults — measured). Prefer driving cycles from the UI on older Android, and always verify persisted state after intent-driven starts.

```sh
# start a 1-min use / 1-min freeze cycle for Chrome
adb shell am start-foreground-service \
  -n com.wellguard/.services.TimerForegroundService \
  --es action start --es packageName com.android.chrome \
  --ed useMinutes 1.0 --ed freezeMinutes 1.0

# inspect persisted cycle state
adb shell run-as com.wellguard cat /data/data/com.wellguard/shared_prefs/wellguard.cycle.xml
```

Release builds do not export this service.

## Releasing

See [`RELEASING.md`](./RELEASING.md) — signed APK via `./gradlew assembleRelease`, keystore kept outside the repo.

## Contributing

Issues and PRs welcome. This is early alpha — expect rough edges and moving APIs.

- Architecture and hard rules for agents/contributors — [`CLAUDE.md`](./CLAUDE.md)
- Roadmap, design decisions, known gaps, and open problems — [`ROADMAP.md`](./ROADMAP.md)
- Maintainer release steps (signing, building the APK, cutting a GitHub Release) — [`RELEASING.md`](./RELEASING.md)

**Best place to help right now:** the cycle/Zen/reboot paths are hardware-validated on stock-class Android (Zenfone, Android 11). The remaining unknown is aggressive OEM battery killing (OnePlus, Xiaomi, Samsung skins) — if you have such a device on its stock ROM, running the alpha OEM test in RELEASING.md is the most valuable contribution available.

## License

[GPL-3.0](./LICENSE) — a freedom tool that stays free. If you distribute a modified version, it must stay open too.

## Disclaimer

WellGuard changes device-administration settings and suspends apps. It's provided as-is, with no warranty. A factory reset always removes it. Use at your own risk.
