---
name: OEM battery test
about: Report alpha-cycle OEM battery-kill test results (stock ROM devices)
title: "[OEM test] "
labels: [oem-testing]
---

## Device

- Model:
- OEM skin + version (e.g. OxygenOS 15, HyperOS 2, One UI 7):
- Android version:
- ROM: stock / custom (custom ROM results are still useful — label them)

## Setup steps taken

- [ ] Device Owner set via ADB
- [ ] Usage access granted
- [ ] Battery whitelist (dontkillmyapp OEM steps — list any extra steps beyond the standard whitelist, e.g. autostart permission, recents lock, "no restrictions"):

## Test

- Guard app + windows used:
- Duration screen-off observed:
- Did use/freeze transitions keep firing roughly on time? 
- Did the WellGuard notification stay posted?

## Result

Pass / Fail / Degraded (transitions late by ~__ min)

## Logs

`adb logcat | grep WellGuard` excerpt if degraded/failed:
