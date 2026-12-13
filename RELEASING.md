# Releasing WellGuard

How to cut a signed, installable release. WellGuard is sideloaded (not on the Play
Store), so a "release" = a **signed release APK** attached to a **GitHub Release**.
This works from any machine with a JDK and the Android SDK.

> The repo is set up so signing secrets never touch git: `keystore.properties` and
> `*.jks` are git-ignored, and `keystore.properties.template` is committed. Release
> builds fall back to debug signing when no key is present, so a fresh clone still
> builds — only the maintainer's published APK needs the real key.

---

## Prerequisites (to build a release APK)

- **JDK 17+** (ships `keytool`; also required by Gradle)
- **Android Studio** with the Android SDK (Platform 37.1, Build-Tools 37.x), or the
  standalone SDK with `ANDROID_HOME` / `sdk.dir` in `local.properties`

No Node or Metro: the build is pure Gradle/Kotlin, entirely from this repo.

---

## 1. Generate the release keystore — do this ONCE, ever

Android requires the **same** signing key for every future update of the app. Generate
it once and keep it forever.

Pick a home for it **outside the repo** so it can never be committed.

**macOS / Linux:**
```sh
mkdir -p ~/keys && cd ~/keys
keytool -genkeypair -v \
  -keystore wellguard-release.jks \
  -alias wellguard \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -storetype PKCS12
```

**Windows (PowerShell):**
```powershell
mkdir "$env:USERPROFILE\keys" -Force; cd "$env:USERPROFILE\keys"
keytool -genkeypair -v `
  -keystore wellguard-release.jks `
  -alias wellguard `
  -keyalg RSA -keysize 2048 -validity 10000 `
  -storetype PKCS12
```

Prompts:
1. **Keystore password** (twice) — choose a strong one.
2. Name / org / city / state / **2-letter country code** — cosmetic for signing; put your
   name and country, Enter to skip the rest, confirm `yes`.
3. With PKCS12 the key password equals the store password (no separate prompt).

Result: `wellguard-release.jks` with alias `wellguard`.

---

## 2. Configure `keystore.properties`

In the **repo root**, copy the template and fill in real values:

```sh
cp keystore.properties.template keystore.properties   # Windows: copy
```

Edit `keystore.properties` — **use forward slashes in the path on every OS**
(Gradle handles them cross-platform; backslashes need escaping in `.properties` files):

```properties
# macOS / Linux
storeFile=/Users/you/keys/wellguard-release.jks
# Windows
storeFile=C:/Users/you/keys/wellguard-release.jks

storePassword=<your keystore password>
keyAlias=wellguard
keyPassword=<same password>
```

`keystore.properties` is git-ignored — it stays on your machine only.

---

## 3. Back up the keystore — CRITICAL

The keystore + password are the **only** irreplaceable artifact in this project. They are
deliberately not in git. If you lose either, you can **never** ship an update under the
same app identity — there is no recovery.

Back up to **at least two places**:
- Your password manager (attach the `.jks` file **and** store the password)
- A second encrypted location (encrypted cloud folder, external drive)

Do this before you rely on the machine it's on.

---

## 4. Build the signed release APK

```sh
# from the repo root (macOS / Linux)
./gradlew assembleRelease
# Windows
gradlew.bat assembleRelease
```

Output:

```
app/build/outputs/apk/release/app-release.apk
```

> Optional size reduction: minification is off by default
> (`isMinifyEnabled = false` in `app/build.gradle.kts`). You can enable R8 to
> shrink the APK, but test thoroughly first — R8 can break reflection-based code.
> Leave it off for early alphas.

---

## 5. Verify the APK before publishing

```sh
# confirm it's signed with YOUR key (not the debug key)
$ANDROID_HOME/build-tools/37.0.0/apksigner verify --print-certs \
  app/build/outputs/apk/release/app-release.apk

# install on a connected device/emulator and smoke-test
adb install -r app/build/outputs/apk/release/app-release.apk
```

Sanity checks:
- App launches, gate → Guards / Zen / Settings all render.
- The dev-only `TimerForegroundService` export is **absent** in release (it lives in
  `app/src/debug/AndroidManifest.xml`, which only applies to debug builds).
- Device Owner still required: `adb shell dpm set-device-owner com.wellguard/.receivers.DeviceAdminReceiver`.

---

## 6. Tag and publish the GitHub Release

Tag the exact commit and push the tag:

```sh
git tag v0.1.0-alpha
git push origin v0.1.0-alpha
```

Then, on the published repo (originally `github.com/TejasShekar/wellguard`):

1. **Releases → Draft a new release**
2. **Choose a tag** → `v0.1.0-alpha`
3. Title: `v0.1.0-alpha`
4. **Check "Set as a pre-release"** (it's an alpha)
5. Paste release notes (what's in it, how to install, the ADB Device Owner step)
6. **Attach** `app-release.apk` as a binary
7. **Publish release**

(If `gh` CLI is available: `gh release create v0.1.0-alpha app-release.apk --prerelease --title "v0.1.0-alpha" --notes-file notes.md`.)

---

## Cutting future releases

Every published build must bump the version in `app/build.gradle.kts` → `defaultConfig`:

- **`versionCode`** — integer, **must increase** every release (1 → 2 → 3 …). Android
  refuses to install an update with a lower/equal versionCode.
- **`versionName`** — human string (`0.1.0-alpha` → `0.2.0-beta` → `1.0.0`).

Then repeat steps 4–6. The keystore never changes — same key, forever.

> **Signature lineage note:** `v0.1.0-alpha` was published debug-signed (no keystore existed yet). The first properly signed build cannot update debug-signed installs in place — testers must remove Device Owner, uninstall, reinstall, and redo the ADB set-device-owner step. Bump `versionCode` accordingly and call this out in that release's notes.

---

## If you lose the keystore

There is no recovery. A new key produces a different app identity, so existing installs
can't be updated — users would have to uninstall and reinstall. This is why step 3 exists.
Back it up.

---

## Alpha OEM battery-kill testing (scheduled)

WellGuard is developed and validated on stock/near-stock Android (Pixel,
Motorola, Nothing class). Aggressive OEM skins — OnePlus (OxygenOS), Xiaomi
(MIUI/HyperOS), Samsung (One UI) — have their own background-process killers
on top of Android's battery optimization, and the service watchdog's
resilience against them can only be proven on those devices. This testing is
scheduled as part of the alpha release cycle, via contributor devices.

For each alpha candidate, recruit/confirm at least one tester per OEM skin
(stock ROM only — custom ROMs like Havoc/LineageOS behave like stock Android
for this purpose and don't count). Tester procedure:

1. Factory-reset/spare device preferred; complete the in-app gate
   (Device Owner via ADB, usage access, battery whitelist per
   [dontkillmyapp.com](https://dontkillmyapp.com) steps for that OEM).
2. Configure a 1-min use / 1-min freeze guard on a test app; leave the cycle
   running with the screen off for at least 2 hours (overnight ideal).
3. Check transitions kept firing roughly on time (guarded app's frozen state
   over the window; WellGuard notification stays posted).
4. Optionally repeat with the OEM's extra steps (autostart permission,
   "no restrictions" battery, recents lock) and note which were needed.

File results with the **OEM battery test** issue template: device model, OEM
skin + version, Android version, extra steps taken, whether transitions
survived, and logcat excerpt (`adb logcat | grep WellGuard`) if they didn't.
Failures here feed the setup gate copy (per-OEM extra-step hints) before
stable.
