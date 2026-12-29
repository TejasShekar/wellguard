# WellGuard — Roadmap & Design Notes
> **Native port status (2026-12-12):** This repo is now the native Kotlin/Jetpack Compose
> implementation. The use/freeze cycle engine, Zen mode, permission gate, and UI reached
> v1 parity. Sections below were written during the React Native prototype; RN-specific
> references (TurboModules, MMKV, Metro, Zustand) are historical — the design decisions,
> rejected alternatives, and v2 plans still apply. Native equivalents: MMKV config →
> DataStore (`wellguard-config`), TurboModules → repositories in
> `com.wellguard.{data,policy,services}`, Zustand stores → ViewModel StateFlows.


This is the **thinking behind the code** — decisions made, alternatives rejected and why,
and the designs for features that aren't built yet. The code says *what*; this says *why*,
so that whoever picks this up next (including future-you after a long gap) doesn't have to
re-derive it or repeat a dead end.

## Native validation status (2026-12-13)

Hardware-validated on a Zenfone Max Pro M1 (stock-class Android 11, Device
Owner set): permission gate, 1-min cycles via UI (exact 60s transitions,
dual-timer dedupe observed in logcat), Zen engage/disengage (26 suspended,
2 system-critical refused), and reboot resume. Two measured platform facts:
reboot resume is **unlock-gated** (BOOT_COMPLETED held until first unlock —
credential-encrypted prefs; DPM suspensions persist across reboot, so there
is no enforcement hole while locked), and shell-granted usage-stats appops
do not persist across reboot (test-harness artifact; the in-app Settings
grant persists).

Shipped since the port: **time-delayed self-recovery** (7-day non-cancellable
pendings for weakening actions — stop/remove guard, Zen edit/clear/end,
profile create/switch/delete; applied by the service via exact alarm/boot
re-check; ongoing notification), **focus profiles** (multiple named Zen
schedules, active-profile model), and **usage insights** (per-app foreground
time ranking). Device validation of the delay queue path is complete
(request → persist at exactly +7d → notify → cycle unaffected); the apply
at due time reuses the hardware-proven stop/zen paths — a +8-day device
clock jump to force due application was denied on the production build
(`date: Operation not permitted`), so due-apply is covered by unit tests +
code-path reuse rather than a live clock-jump capture.

Target devices going forward: **stock/near-stock Android** (Pixel, Motorola,
Nothing class). Aggressive-OEM-skin battery-kill testing (OnePlus/Xiaomi/
Samsung on stock ROMs) is scheduled into the **alpha release cycle** via
contributor devices (see RELEASING.md "Alpha OEM battery-kill testing").

## 1. Where things stand

### Built and validated (native — Zenfone Max Pro M1, Android 11, Device Owner)

Cycle engine, Zen + focus profiles, delayed changes (queue path), insights, permission gate, reboot resume (unlock-gated) — all hardware-validated; see "Native validation status" above for evidence and measured platform facts. `v0.1.0-alpha` is published (debug-signed pre-release; see RELEASING.md).

### Remaining gaps

- **OEM battery-kill resilience** (OnePlus/Xiaomi/Samsung stock skins) — scheduled alpha-cycle testing via contributor devices (RELEASING.md). Custom ROMs (Havoc/LineageOS) behave like stock here and don't count.
- **Long-horizon Zen.** Validated with 1-minute windows; a real overnight 23:00→09:00 window through a reboot has not been run end-to-end.
- **Due-apply live capture.** Applying a pending at its effectiveAt is unit-tested + reuses hardware-proven stop/zen paths; forcing it live via device clock jump was denied on production builds.
- **Signed release build.** First properly signed release awaits the maintainer keystore (own-terminal generation, RELEASING.md §1–3); debug-signed alpha testers will need reinstall + Device Owner re-setup when it lands.

### Immediate next step

Land the rest of the hardening block in §7 (consent screen, monotonic-clock pendings), then cut the first properly signed alpha to contributor OEM testers.

---

## 2. v2 — Accountability, offline (the big one)

### The problem v1 leaves open

v1 enforcement rests entirely on Device Owner: Android greys out uninstall, and force-stop
doesn't stop the blocking. But **the user configures freely**. Nothing stops them from
opening WellGuard and setting the freeze window to zero at the exact moment willpower dips.
The wall is real; the gate is unlocked from the inside.

The original design closed this with an **Accountability Partner (AP)** — a trusted person
who had to approve schedule changes and emergency unblocks. That was cut from v1 because it
was built on Firebase.

### Why Firebase was rejected (don't revisit this)

Not a technical failure — a **licensing/distribution** one. Firebase requires a per-project
`google-services.json`. In an open-source app that means **every person who forks or builds
from source must create their own Firebase project** before the app will even compile. That
is a fatal barrier to contribution and completely at odds with GPL-3.0's spirit. It also
adds a backend to an app whose entire value proposition is that it works offline and can't
be tampered with.

The Firebase Auth/Firestore/FCM scaffolding is preserved on the local branch
`feature/firebase-auth` if any of the UI is ever worth salvaging (the `AuthScreen` layout
could be reused for a TOTP pairing flow).

### The TOTP approach

**Core insight:** accountability needs a *secret the user doesn't hold*, not a *server*.
TOTP (RFC 6238 — the thing Authy/Google Authenticator do) gives exactly that, and works
**entirely offline** — no internet, no backend, no accounts, no cost, nothing to run.

How it works:

1. **Pairing, once, at first setup.** WellGuard generates a random secret, shows it as a QR
   code, and the AP scans it into *their* authenticator app on *their* phone. WellGuard
   stores the secret and **never displays it again**.
2. **To change a schedule or request an unblock**, the user must enter the current 6-digit
   code — which only the AP's phone can produce. The user has to actually talk to a human
   being, out loud, and say why they want to weaken their own rules. That conversation *is*
   the accountability mechanism.
3. **Verification is local arithmetic** — HMAC-SHA1 over a 30-second time counter. No
   network call. Works on a plane, in a tunnel, with the SIM removed.

**Critical constraint: pairing must be one-shot.** If the user can re-run pairing, they
just scan the QR into their *own* authenticator and the whole thing is theatre. So pairing
is available only when no secret exists, and there is no "re-pair" button. This is what
makes it work — and it's also the source of the next problem.

### The dead-end problem (unsolved — think hard before building)

If pairing is one-shot and the AP loses their phone, dies, moves away, or you simply fall
out with them, **the user is permanently locked out of their own settings**. That's not
tough love, that's a bricked configuration. Some ideas, none fully worked out:

- **Recovery codes.** Generate N single-use codes at pairing; give them to the *AP* (or seal
  them in an envelope). Restores access, but each one is a bypass token — if the user keeps
  a photo of them, the scheme is dead.
- **Time-delayed self-recovery — most promising.** The user can always request a change
  *without* a code, but it takes effect after a long, non-cancellable cooling-off period
  (say 7 days) with a persistent notification the whole time. This substitutes **delay for
  approval**: it defeats impulse (the entire point — nobody's craving survives a week) while
  guaranteeing nobody is ever permanently stuck. It needs no second person at all, which
  means it also works for users who have no AP. **Consider shipping this *instead of* TOTP,
  or as the always-available floor beneath it.** It is strictly simpler and has no failure
  mode.
- **Multiple APs.** Any one of K can approve, so no single point of failure. Multiplies
  pairing complexity.

**Worst-case bound, worth remembering:** factory reset always removes Device Owner. So the
true worst case is never "phone permanently crippled" — it's "you must factory-reset to
escape." Extreme, deliberate, effortful. That ceiling is what makes aggressive friction
ethically defensible.

### Recommended build order for v2

1. **Time-delayed self-recovery first — DONE (2026-12-13).** Shipped: 7-day non-cancellable pendings for weakening actions (see Native validation status). Device-validated queue path; due-apply covered by unit tests + proven code paths (live clock-jump denied on production builds).
2. TOTP on top only if delay proves insufficient in real use — **still conditional.** If built, TOTP is an *acceleration lane* over the delay floor (an AP code applies a pending immediately), never the only path. See §7 for the layered model.

### Creator master key — considered and rejected (2026-12-13)

Proposal: a maintainer-held "ultimate key" (e.g. TOTP-style shared secret) able to remove Device Owner / disable restrictions as a last resort.

**Rejected for the public build:**
- **Social-engineering attack vector.** Remote identity proof is the weakest link: an impostor claiming to be the user (lost phone, emergency) talks a human maintainer into issuing the key. The maintainer becomes the bypass.
- **Single point of catastrophic compromise.** One leaked symmetric secret unlocks every install, forever. Asymmetric per-install signed tokens (offline Ed25519 private key, public key embedded, payload = install UUID + action + expiry + one-time nonce) fix extraction/forgery but not impersonation, coercion, key loss/death, or legal compulsion.
- **Trust contradiction.** A commitment device whose core promise is "your future self can't undo this" cannot quietly embed "and the maintainer can undo it for anyone who asks nicely." Forks also can't hold the key, fragmenting behaviour.
- **No unique capability.** The delay floor already guarantees eventual access with nobody's permission; the creator key would only add *speed*, at total-trust cost.

If support pain ever demands a break-glass lane, revisit only in this shape: opt-in at setup (default off), per-install signed token, Device-Owner-removal action only, short expiry, app-side permanent-visible log entry when used. Until then: **no master key, and no instant in-app removal** (an instant Remove button was built and reverted the same day — it converts the commitment device back into a suggestion). Removal is deliberate friction: queued delayed removal (`REMOVE_APP`), Settings Device Owner removal, ADB, or factory reset.

---

## 3. Other deferred work

**AccessibilityService fallback (was milestone 1C).** A no-ADB mode: intercept
`TYPE_WINDOW_STATE_CHANGED` and draw a blocking overlay. Weaker (the user can turn the
service off in Settings) and no uninstall protection, but it removes the ADB barrier and
would widen the audience enormously. Deliberately cut from v1 to keep the story honest:
alpha targets technical early adopters who accept the ADB step. **Status 2026-12-13: deferred past alpha by decision** — build after the DO-only alpha + OEM cycle; if built, label it Reduced mode everywhere (service can be disabled in Settings; no uninstall protection; delayed pendings become unenforceable if the app is removed).

> Note: DPM suspension and the overlay are mutually exclusive by nature — a DPM-suspended
> app can't launch, so there's no window-state event to intercept. Never run both.

**Usage insights — DONE (2026-12-13).** Insights tab ranks per-app foreground time (Today/7 days) from `UsageStatsManager` with proportional bars. Charts/streaks/digest remain possible follow-ups, not commitments.

**Behaviour rules — first one DONE (2026-12-29).** A guard can freeze an app that is opened too often, counted from usage events. Next candidate: too long without a break. Scroll speed is not in usage data. Known gap: turning off usage access in Android settings stops the counting; WellGuard then says so and shows its permission screen, but it can't block that.

**Focus profiles — DONE (2026-12-13).** Multiple named ZenSchedules with an active-profile model; creating/switching/deleting/editing profiles after the first rides the 7-day delay.

**Launcher icon — DONE (2026-12-13).** Adaptive minimal-mono shield icon (ink background, paper shield + check), verified on-device.

---

## 4. Naming

`WellGuard` is a **working title** and should change before v1.0.0 stable. It's a crowded
name — multiple registered companies and unrelated products use it, so it doesn't stand out
or search well.

**Already checked and taken** (don't waste time re-checking): TouchGrass (iOS app +
touchgrass.now), Fallow, Tend, Unscroll, LockIn.

**Verified clear but not chosen:** Loam, Curfew, Napp.

**The direction that felt right but wasn't found yet:** the WhatsApp pattern — a name that
*sounds like* a natural spoken phrase, so it's instantly memorable and self-explaining
("WhatsApp" ← "what's up"). Or the Claude pattern — an ordinary word whose meaning the
product repurposes entirely. Broad-appeal, not Gen-Z-coded slang that alienates older users
or dates badly.

**The internal package id stays `com.wellguard` regardless of the rename.** Changing an
`applicationId` breaks every existing install's upgrade path, invalidates the signing
identity relationship, and touches Kotlin package paths, the manifest, the Device Owner
component name, and the ADB command in every doc. Not worth it. Users never see it.

---

## 5. Things that bit us (so they don't bite again)

- **Emulator stuck at `adb: device offline`** — a killed emulator saved a dirty snapshot.
  `pkill -f "qemu-system.*Pixel_9"`, then cold-boot with `-no-snapshot-load`.
- **`am start-foreground-service` → "Requires permission not exported from uid"** — the
  service isn't exported. Fixed by `app/src/debug/AndroidManifest.xml`, which
  exports it in **debug builds only**, guarded by `android.permission.DUMP`. This is how all
  native validation was driven without the UI; it is absent from release builds.
- **Logcat tags are `WellGuardTimer` / `WellGuardBoot`** — not `WG.Timer` / `WG.Boot`.
- **`am` has no `--ed` on Android ≤11, and Float extras are not coerced** — `Bundle.getDoubleExtra` ignores `--ef` floats (measured: 10/60 defaults persisted). Drive dev cycles via UI or seed-and-resume (`ACTION_RESUME` fast-forwards elapsed phases); verify persisted deltas, never trust intent acceptance.
- **`run-as` can read but not write prefs on production builds** (SELinux denial) — seeding SharedPreferences files from the shell fails; use the UI or in-app stores.
- **Shell-granted usage appop reverts across reboot** (`cmd appops set --uid …` held within a boot session, gone after reboot) — re-grant in test scripts; the in-app Settings grant persists.
- **Reboot resume is unlock-gated.** `BOOT_COMPLETED` is held until first unlock (credential-encrypted prefs); delivery can lag ~1 min more on OEM broadcast queues. Check `WellGuardBoot` logs *after* unlock.
- **Removing Device Owner is OEM capture-the-flag.** `dpm remove-active-admin` refuses non-test admins; Settings Deactivate is frozen for Device Owner; ASUS ZenUI hides any "Remove device owner" entry (verified 2026-12-13; a temporary in-app Remove build was used once on the dev device and reverted unshipped). Document per-OEM removal paths in the consent/onboarding copy.
- **Gradle/Kotlin daemons balloon idle RSS** (measured 7.6 GB combined uncapped on a 13 GB machine). Heaps are capped in `gradle.properties`; `./gradlew --stop` reclaims when idle — but that stops *all* projects' daemons from that Gradle home, so don't run it while another project's agent is mid-build.
- **An app can have two owners at once (cycle FREEZE and Zen).** Each path used to call DPM on its own, so a cycle turning to USE freed an app that Zen was holding, and re-engaging Zen forgot apps it had frozen. Both now go through `SuspensionPlan`, and `releaseOrphans()` asks the system which apps are suspended instead of trusting our own records.
- **"Test: start 1 min" used to replace the real Zen end time**, which unlocked everything a minute later. A test may now only lengthen a session, and the end alarm re-checks the schedule.
- **Android 11 does let Device Owner suspend Settings, and that breaks frozen-app taps after a reboot.** `com.android.settings/.FallbackHome` is the temporary home during boot; when suspended, `ActionDisabledByAdminDialog` lands in the home task, and later taps on frozen apps show the last used app with no dialog. `PackageSuspender` now never suspends Settings.
- **"End now" was removed from the Zen screen.** Behind the 7-day delay it could never end the current session; it would have ended whichever session was on 7 days later. Zen can't be ended early. Old queued `END_ZEN_NOW` changes still apply.
- **"This device belongs to your organization" can't be removed** on a Device Owner phone, only named: `setOrganizationName("you (WellGuard)")`. The "contact your IT admin" text is replaced with `setShortSupportMessage`; it is one text for all apps, so it only gives a time when that time is true for every frozen app.
- **Android keeps apps suspended when the Device Owner app crashes.** If WellGuard crashed at every start, nothing would ever free them. `LockoutFailsafe` therefore runs first in `Application.onCreate`.
- **The same start and end time was a 24 h window that restarted itself for ever**, and the first save works at once while the fix waits 7 days. Windows are now limited to 16 h and the first save has a 10-minute undo.
- **An app update stopped guards and Zen until the next reboot or tap**, because Android ends our service then. `BootReceiver` now also listens for `MY_PACKAGE_REPLACED`, `TIME_SET` and `TIMEZONE_CHANGED`.
- **The clock lock has a price:** without a mobile network or location, Android may not find the new time zone while travelling, and the user can't set it by hand until no rule is on.
- **Git identity.** The global `~/.gitconfig` is a work identity; the personal one only
  auto-loads for paths under `~/Personal/`. This repo sits outside that, so early commits
  were authored with the wrong email and needed a history rewrite. **If this repo ever moves
  machines or directories, check `git config user.email` before the first commit.**

---

## 6. Honest assessment

**What's genuinely good here:** enforcement lives entirely in native code, so blocking survives the UI process being dead — that's the right architectural call and it's what makes the
"unbypassable" claim true rather than marketing. The delay ratchet (tightening instant, loosening 7 days) extends the same logic to the settings themselves: the device resists renegotiation exactly when renegotiation is least trustworthy. The dual-timer pattern (`Handler` primary,
`AlarmManager.setExactAndAllowWhileIdle` as the Doze-safe fallback, with a 500ms slop window
to dedupe) is a real solution to a real Android problem, and it was validated, not assumed.
Zen mode's allowlist inversion — suspending `installedLaunchable − allowlist` rather than a
named set — reuses the exact same primitive for the opposite purpose, which is why it was
cheap to build on top of the cycle engine.

**What's weakest:** the OEM-kill path is unvalidated and it's the failure mode most likely
to make the app quietly stop working for a real user — silently, which is the worst kind.
Accountability is now delay-based rather than person-based: a determined user can always wait (or factory-reset), but cannot *impulsively* renegotiate. The README should never over-promise past that — this defeats impulse, not a motivated adversary with a computer and a week.

**If you only do one more thing:** test on a real OnePlus or Xiaomi device. Everything else
is features; that one is whether the core promise holds.

---

## 7. User journey, principles & critical scenarios

### Product principle

Phones used to be tools picked up with intent — a call, a message, a map. The modern phone is an attention slot machine engineered to interrupt that intent. WellGuard bets the other way: restore the older bargain by making the future, distracted self unable to renegotiate rules the clear-headed self set.

Operating law: **tightening is instant; loosening takes time. Nobody else decides for you.** The user chooses their level of control at setup (their risk, their reward) with informed consent: what Device Owner prevents, every exit that remains, and the per-OEM removal paths. We offer levels; we never take a call on their behalf.

### The journey (Maya)

1. **Setup evening.** Gate + ADB Device Owner + consent screen (exits enumerated, essential apps guaranteed reachable). First guard + first Zen profile save instantly — they can only tighten.
2. **A craving night.** She taps Stop at 23:40. Dialog: queued, takes effect in 7 days, cannot be cancelled; cycle keeps running, ongoing notification posted. She sleeps angry at an app — the product working. Clock-jump attempt (Settings date/time +8 days) must **not** force-apply (see hardening below).
3. **A legitimate change.** Weeks later she queues weekend-free guards; 7 days later they apply automatically, notification clears. Predictable, no gatekeeper.
4. **A bad night (malfunction/reboot).** Reboot at 02:00: resume is unlock-gated, then fast-forwards missed transitions. Worst realistic bug outcome is bounded annoyance with automatic timed recovery, because default launcher/dialer/emergency are never suspendable (interlock below) and DPM suspensions persist safely across reboot.
5. **The AP relationship ends / AP phone lost.** If she had paired an AP for acceleration, losing that lane costs speed only — the 7-day floor never needed a second person.
6. **An impostor asks the maintainer for a master unlock.** Rejected by design (§2): there is no such key to issue. Identity proof over chat/email is not authentication.

### Critical scenarios → coverage

| Scenario | Covered by |
|---|---|
| Impulse stop/remove/edit in the moment | 7-day non-cancellable pendings + ongoing notification (shipped) |
| Clock manipulation to force-apply pendings | Date, time and time zone settings are locked while a rule is on or a change waits, and the phone sets them itself (shipped). **Still planned:** monotonic elapsed-time accumulation as a second layer |
| Legitimate schedule change | Automatic application at effectiveAt (exact alarm + boot re-check) |
| Reboot during freeze/use | DPM state persists; BootReceiver resume at first unlock fast-forwards (validated) |
| Misconfigured Zen suspends launcher/dialer | WellGuard never freezes the default launcher, default dialer or Settings, whatever the user chooses (shipped); DPM refuses SystemUI/emergency. A new profile starts with Clock, Messages and Maps ticked, and a frozen Clock shows a warning |
| App crashes at every start while apps are frozen | `LockoutFailsafe` runs before all other code and frees whatever is over (checked with a build that always crashes) |
| Mistake in the first Zen schedule | 10-minute undo, 16 h daily limit, warning before saving (shipped) |
| App malfunction traps user | Bounded sessions (concrete ends), unlock-gated resume, queued REMOVE_APP (shipped), Settings/ADB/factory-reset exits documented at consent |
| AP unavailable/compromised | TOTP (if built) is acceleration only; delay floor needs no second person |
| Maintainer impersonation / key compromise | No master key exists (§2) |
| OEM kills service (OnePlus/Xiaomi/Samsung) | START_STICKY + exact-alarm watchdog; **untested on stock OEM skins — scheduled alpha-cycle testing** |
| User uninformed about irreversibility | Consent screen with exits + per-OEM removal paths (planned, with hardening block) |

### Hardening backlog (next build block, in order)

1. **Monotonic pendings:** effectiveAt from accumulated elapsed time (survives reboot via boot-segment carry-over in prefs; wall-clock jumps beyond a small skew don't count as progress). Unit tests: jump-forward, jump-back, reboot segments.
2. **`REMOVE_APP` pending — DONE (2026-12-29).** Request removal → 7 days → service clears Device Owner + opens uninstaller (user confirms in system dialog). Same notification/arming as other pendings.
3. **Essential-apps interlock — DONE (2026-12-29).** Zen engage always adds default launcher, default dialer (and keeps own package) to the allowlist; Guards picker warns/blocks guarding them.
4. **Consent screen:** before Device Owner setup, plain-language tradeoff + every exit (queued removal, Settings per-OEM steps, ADB command, factory reset) + acknowledgement persisted.
5. **Live due-apply soak:** leave a real pending (e.g. REMOVE_GUARD on a spare profile) to fire naturally after 7 days; verify apply + notification clear on device.

### Testing matrix (alpha and beyond)

- **Devices:** stock/near-stock primary (Pixel, Motorola, Nothing, Zenfone-class); stock OnePlus/Xiaomi/Samsung via alpha contributors (RELEASING.md). Custom ROMs count as stock-class.
- **Scenarios:** craving path, clock tamper (Settings date jump + reboot), locked reboot resume, Zen overnight real window, OEM kill (screen-off soak ≥2h), update migration (legacy single-schedule JSON → profiles), low-memory kill of UI process (service must persist), AP-loss (when TOTP lane exists).
- **Rule:** every scenario gets a logcat/prefs/dumpsys evidence line, not a screenshot of a dialog.
