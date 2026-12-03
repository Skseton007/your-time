# Fix prompt 3 — payment apps warn again (analysis 2026-11-28, no code changed yet)

## Phone state (adb, 2026-11-28 21:16, vivo V2426, Android 16 / API 36, OriginOS 6)
- `enabled_accessibility_services` = `com.yourtime.app/...GuardService` only (OnlyFlow, Wispr not enabled). Bound: Your Time.
- Installed accessibility services (user 0): 7, incl. Instagram, Google (as, search), Your Time, OnlyFlow.
- WRITE_SECURE_SETTINGS: **granted=true** (user 0). Usage access: **allow**. Overlay: allow.
- Your Time 0.1.0 (versionCode 1), last update 2026-11-23 21:38. No reinstall since. One LOW_MEMORY kill on 2026-11-25.
- KeeperService running in the foreground for 7 h 22 min (28 start commands). No crashes.
- Super Money (`money.super.payments`) is opened through vivo's app lock / privacy launcher (`com.vivo.xspace`,
  `com.vivo.privacylauncher`) and from Recents.

## Proof that it failed today
Usage events: 21:14:36, 21:14:39 and 21:14:42 Super Money RESUMED from Recents (same task, instanceId 50116867).
21:14:45 Super Money opened `Settings$AccessibilitySettingsActivity` = its "turn off accessibility" warning.
GuardService was (re)bound at 21:14:41 and still bound at 21:16:47 → Your Time was ON while Super Money resumed at 21:14:42.

## Root cause
The current design (FIX-PROMPT-2) is **reactive**: Your Time is ON everywhere (KeeperService even forces it back on)
and only switches itself off AFTER it notices a payment app:
1. a tap on the app's icon in the HOME launcher (label match), or
2. the payment app's first window event — which arrives after the app is already on screen, i.e. after its check.
Super Money checks on every resume, not only at cold start. Routes with no early signal: Recents, vivo privacy
launcher (`com.vivo.privacylauncher` is not in the launcher set), notifications, UPI links from other apps, widgets.
Also the keeper puts Your Time back ON ~0.5 s after leaving, so quick Recents switching hits it while it is ON.
So whether the warning shows depends on HOW the app is opened and on timing. That is why it "works for some days"
and then "comes back" — there is no 3-day timer.

Checked and NOT the cause this time: permission lost (still granted; it survives `install -r` with the same key and is
lost only on uninstall), crash, battery kill (one kill, recovered), boot receiver, alarms/timers (none in the code).

## Facts the design relies on
- Super Money lists ENABLED services (FIX-PROMPT-2), so "enabled but idle" (option c) is detected by design → rejected.
- Disabled manifest components are not returned as installed accessibility services.
- Android 17 Advanced Protection (optional) removes accessibility from non-tool apps; phone is Android 16 → not active
  yet. Do not declare `isAccessibilityTool` (Play policy; Your Time is not a tool).

## Chosen design: OFF by default (method a: settings write with WRITE_SECURE_SETTINGS)
- Your Time's entry is in Android's list ONLY while a chosen app is in front. Everywhere else, incl. Home, Recents,
  privacy launcher, notification shade and every payment app, it is OFF — before any payment app opens.
- KeeperService (already exists) watches the front app with UsageStats while the screen is on and switches ON for a
  chosen app; GuardService switches itself OFF the moment a chosen app is left (fastest signal).
- Payment list = hard block (always OFF), editable in Settings.
- Fallback without the permission: today's behaviour (stay on + disableSelf + one-tap notice) and a clear warning.
- Remaining honest risk: jumping DIRECTLY from YouTube/Instagram into a payment app (a UPI link inside the app,
  split screen, floating window) can still race, because the service is ON at that moment.

## Part 2 results on the phone (0.2.0, 2026-11-28)
- Payment: Recents -> Super Money card, Home -> Super Money, 4 rapid YouTube<->Super Money round trips via Recents:
  no warning (service already out of the list). Notification tap over YouTube: OFF at the tap.
- Known gap (measured 3/3): Super Money already running + launched directly while YouTube is in front (adb `monkey`,
  no Home/Recents/shade in between) -> warning; OFF arrives 60-270 ms after its onResume. Cold start: OFF 440-710 ms before.
- Timing: ON 136-410 ms after a chosen app resumes; OFF 60-90 ms after Home/Recents.
- Features after switch-on (demo accounts): YouTube Shorts counter + character popup (10->19 today), Instagram Reels
  counter (75->78), keyword feed covers "Hidden: GTA" in YouTube search + #gta6 grid, session carries over Home->back.
- Found, NOT caused by 0.2.0 (rules data): (1) current YouTube Shorts caption has no view id (content-desc on an unnamed
  view inside `reel_player_footer_container`), so reel keywords (Auto-swipe "GTA") do not match YouTube Shorts;
  (2) YouTube `keyByRulesOnly=false` -> a tap on a Short (controls shown) counts the same Short again.
- FIXED (same day): real cause of (1) was `Snapshot` DEPTH_CAP 30 — the Shorts caption sits at depth ~32, so it was
  never read. DEPTH_CAP -> 45 (NODE_CAP 700 unchanged), YouTube `reelCaption` += `reel_player_footer_container`,
  YouTube `keyBy: rules` (reel identity = caption + creator only). Verified: GTA Short auto-swiped ~1 s and not counted;
  two taps on a Short = no extra count; Instagram Reels still +1 per swipe.

## Part 3: hidden while protection is off (0.3.0, 2026-11-28)
- `service/ComponentGuard.kt`: master switch OFF -> GuardService component DISABLED (not in Android's installed list);
  ON -> enabled. Runs at every process start (app start, boot, update) and on every master change. Skipped when the
  saved data could not be read (`Repo.loadedOk`).
- Deviation from the prompt: the manifest keeps the component ENABLED by default. With `android:enabled="false"`
  every update would flip a switched-on service off until our receiver runs, and a fresh install could not be found in
  Accessibility settings. Android keeps an explicit "disabled" across updates, so a hidden service stays hidden.
- Phone: update 0.2.0 -> 0.3.0 with protection on: permission kept, installedServiceCount 7, switching works.
  Protection off (30 s countdown still works): component disabled, installedServiceCount 6, YouTube stays off.
  Update while off: still hidden. Protection on: count 7 again, YouTube ON with full event types, Home OFF.

## Part 4: self-check, warnings, payment list, debug panel (0.4.0, 2026-11-28)
- `service/SelfCheck.kt`: runs at process start (app start / boot / update), on boot+update broadcasts and when the app
  is opened. Repairs component state, left-over pause, keeper. Issues: GRANT_MISSING, USAGE_MISSING, BLOCKED.
  Home shows "Your Time needs attention" with the one fix per issue (copyable adb command / Usage access button /
  security settings). One notification when something that worked before is lost, or Android blocks the service.
- BLOCKED = the switcher switched on 3 times in a row and the service never started within 3 s, or (Android 17+)
  Advanced Protection reported on (read by reflection, permission QUERY_ADVANCED_PROTECTION_MODE). No bypass attempted.
  Not testable on this Android 16 phone; the panel shows "Advanced Protection: false".
- Payment list: Settings > Payment apps > "Payment and bank apps" (all launcher apps, ticks). Stored in settings
  (`payExtra` / `payRemoved`), so backup/restore includes it; old data loads with empty lists. Amazon app added.
- Developer section (7 taps on About): switcher panel = mode, permissions, front app, listed/running, keeper, Advanced
  Protection, issues, last 50 switches. History is saved (survives restarts).
- isAccessibilityTool: not declared (checked).
- Phone: revoke WRITE_SECURE_SETTINGS -> self-check GRANT_MISSING, Home card with command shown; grant again -> "ok",
  card gone, switching works. The notification could not appear: Your Time's notifications are turned off in the
  phone's settings (importance NONE, set by the owner) - left as it is.

## Part 5: proof rounds on the phone (0.4.0, 2026-11-28 23:22-23:50)
Warning check = screen text read after each arrival ("accessib", "suspicious", "screen reader", "remote access",
"turn off") + `enabled_accessibility_services` read 0.3 s and 5 s after the payment app was opened.
| Round | Result |
|---|---|
| Payment apps from YouTube: Super Money, PhonePe, Paytm for Business x (cold start, warm, Recents) | 9/9 no warning, Your Time not in the list at 0.3 s |
| Features: YouTube Shorts counter (25->29), Instagram Reels counter (82->86), keyword covers "Hidden: GTA" in YouTube search | work |
| Rapid switching Instagram -> YouTube -> Home -> payment app -> Recents -> YouTube -> Recents -> payment app (x6) | 6/6 no warning; OFF already when Recents opens |
| Swipe Your Time card away in Recents (card is locked by the owner; vivo removed the card, process + keeper kept running) | 1/1 no warning, switching works |
| Forced Doze (`dumpsys deviceidle force-idle`, then unforce) | 3/3 no warning, switching works in Doze |
| Update install (`install -r` 0.4.0 over 0.4.0) | data kept (116 today), both permissions kept, self-check "ok" by itself (MY_PACKAGE_REPLACED) |
| "3 days" = process killed 3 times (`am crash`) | 1st: back in ~2 s, works. 2nd/3rd within 30 s: Android's crash back-off delayed the restart ~28 min -> YouTube unprotected, payment apps still safe (not listed). Opening Your Time restored it at once. |
| Reboot (owner allowed), owner unlocked | started by itself (BOOT_COMPLETED self-check "ok"), 4/4 no warning (Super Money cold/warm, PhonePe, Paytm) |
| Battery saver | NOT tested yet (owner turns it on; never changed by us) |
**Total: 28 payment-app arrivals, 0 accessibility / suspicious-app warnings.** One vivo security-centre screen
"Turn off USB debugging" appeared once with PhonePe after the reboot: vivo's own payment check about USB debugging
(needed for these tests), not about Your Time (not in the list at that moment). It did not repeat.

Battery: batterystats cannot give an "after" number while the phone is on the USB cable (only on-battery time
counts). Direct CPU measure of the 0.4.0 process (/proc stat): screen on, Home, keeper polling = 0.70 s CPU per 5 min
(0.14 s/min); screen off = 0 ms in 3 min (no polling, no wake locks). Baseline 0.1.0 (whole app incl. reels work):
32.9 s CPU in 1 h 47 min on battery (0.31 s/min). The real "after" needs a few hours unplugged:
`adb shell dumpsys batterystats --charged` -> Uid u0a609.

New honest gap found: if Your Time CRASHES twice within about a minute, Android waits up to ~30 min before
restarting it (crash back-off). Payment apps stay safe (Your Time is out of the list), but reels limits are off until
the app is opened or the phone restarts. No real crash of Your Time has been seen on the phone.

## Crash gap closed: watchdog job (0.5.0, 2026-11-29)
- `service/WatchdogJob.kt`: JobScheduler job every 15 min, persisted across reboots, scheduled by every self-check.
  It runs the self-check, which restarts the switcher if it is not running. A few ms per run; Doze batches it.
- Phone: crash x3 -> Android set the restart to +59 min and YouTube was unprotected (listed=0). Watchdog run
  (`cmd jobscheduler run -f com.yourtime.app 4613`): process + switcher back at once, YouTube listed=1, Super Money
  not listed, no warning. Without forcing, the job runs within its 15-min window, so the worst case after repeated
  crashes drops from ~30-60 min to about 15-30 min. Payment apps were safe the whole time.
