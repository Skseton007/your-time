# Your Time — project notes

Android app (Kotlin, Compose) that limits Reels/Shorts in chosen apps via an AccessibilityService.
Owner phone: vivo V2426, Android 16, 1080x2400. Release build is installed (not debuggable).

## File map
- `app/src/main/assets/rules.json` — per-app detection rules (view ids / descs / texts). Edit when apps change their screens.
- `data/Rules.kt` — parses rules.json; `AppRules.generic(pkg)` = rules for any app without an entry; `files/rules.json` entries override same-app built-in entries.
- `data/Models.kt` — AppData, AppRule, settings, JSON (de)serialization.
- `data/Repo.kt` — single state store, 30-second rule (pending changes), stats, `effectiveMode()`.
- `engine/Snapshot.kt` — capped copy of the screen; `verticalPager()` = app-independent short-video screen detection.
- `engine/KeywordMatcher.kt` — keyword matching.
- `service/KeeperService.kt` — the switcher (switches the service on only in chosen apps). `service/SwitchLog.kt` — last 50 on/off events (saved; shown in the developer panel, 7 taps on About).
- `service/FrontWatch.kt` — Android's own "app is on top" callback (reflection, needs only Usage access). `service/ReviveAlarm.kt` — non-waking alarm (60 s after screen on/off, else 10 min) that restarts the switcher after vivo killed the app.
- `service/WatchdogJob.kt` — hourly job that runs the self-check (restarts the switcher after crashes). `service/SelfCheck.kt` — self-check (process start, boot, update, app opened), Home "needs attention" card + notification, Android-block / Advanced Protection detection. `service/ComponentGuard.kt` — hides the service while protection is off.
- `service/GuardService.kt` — the engine: detects reels screen, blocks / counts / keyword-covers, feed card covers, long-video popup.
- `service/Overlays.kt` — covers, counter popup, banner, choice dialog (TYPE_ACCESSIBILITY_OVERLAY).
- `ui/GuideScreen.kt` — setup guide v2 (2026-11-22): 16 animated pages, Part 1 = 4 permissions (live status), Part 2 = how to use Home, Apps, modes, Global mode, Focus mode (+ Quick Settings tile), schedules, keywords, limits, 30-second rule, extras. Page text = string-arrays `guide_p0..guide_p15` (title, intro, tip, steps) in values + values-hi; each page has a looping mini demo. When a feature or screen changes, update the matching `guide_pN` array in BOTH languages (guide_p5 mentions step numbers 9 and 10).
- `ui/*Screen.kt` — Home (has the "Our Store" button, opens https://coursewala-official.vercel.app/ in the browser, same as OnlyFlow), Apps, Keywords, Stats, Settings, Guide. The old test screen (TestActivity) was removed for good on 2026-11-22; saved data drops any entry for the app's own package.
- `docs/FIX-PROMPT.md` — earlier round of fixes found on the phone.

## Key decisions
- Focus mode or an active schedule forces BLOCKED for every app (overrides per-app mode). The UI must say so (Apps + Home warning).
- Reels are counted in every mode (Unrestricted silently), so Today's total is real; only Counter mode shows the popup + limit.
- Apps without rules get generic rules: Shorts/Reels bottom tab by label, RecyclerView feed cards for keywords, full-screen vertical pager = reels screen.
- `engine/Snapshot.kt` DEPTH_CAP is 45: YouTube Shorts (2026-11) puts the caption (content-desc, no view id) at depth ~32 inside `reel_player_footer_container`. YouTube uses `keyBy: rules` so showing the player controls never re-counts a Short.
- Muka (`com.seep.muka`) has its own rules entry (tab_shorts, v_shorts_container, s_container shelf).

- Payment apps (super.money etc.) refuse to run while ANY accessibility service is on. Your Time pauses ITSELF (`service/PaymentGuard.kt`, `service/KeeperService.kt`; own entry only, never other apps'). Never depend on OnlyFlow for this (its pauseOthers code was removed 2026-11-22 = the cause of the repeat problem). Full auto needs owner-granted `adb shell pm grant com.yourtime.app android.permission.WRITE_SECURE_SETTINGS` + Usage access; without them: disableSelf + one-tap "turn back on" notice. See docs/FIX-PROMPT-2.md. Tested 2026-11-23 on the phone with grants: pause on open, resume <1 s after leaving, survives process kill, app start recovers a left-over pause. Reboot tested 2026-11-28 with 0.4.0 (starts after first unlock, no warning). Known gap: a force-stop while inside a payment app (Android removes the service; recovers at next app start/boot). OnlyFlow final = 1.1.0 (`E:\OnlyFlow Mobile\OnlyFlow-1.1.0-final.apk`).
- **Switcher mode (0.2.0, 2026-11-28, docs/FIX-PROMPT-3.md)** replaces the reactive pause: with WRITE_SECURE_SETTINGS + Usage access, Your Time is OFF by default and in `enabled_accessibility_services` ONLY while a chosen app is in front. `KeeperService` polls usage events (400 ms, screen on + unlocked only) and switches ON; `GuardService.switchOff()` takes itself OUT the moment the chosen app is left (launcher/Recents, shade tap, chooser, payment window, screen off). After a self-off the keeper waits for a NEWER front event (`PaymentGuard.heldAt/heldUntil`) — without this it switched back on before a payment app resumed. State that must survive re-binds (session counts, today's dedupe, prevFg/lastFg, leftInReels, keyword memory) lives in GuardService's companion. `adb logcat -s YT-Switch` shows every switch. Part 5 proof (2026-11-28): 28 payment arrivals, 0 warnings (docs/FIX-PROMPT-3.md). Repeated crashes make Android delay the restart (30-60 min); `service/WatchdogJob.kt` (15-min persisted job, 0.5.0) runs the self-check and brings the switcher back within ~15-30 min (payment apps safe meanwhile). Without the permissions: old behaviour (stay on + disableSelf + notice).
- **Battery round (0.6.0, 2026-12-09, docs/FIX-PROMPT-4.md)**: the drain was KeeperService's 400 ms usage-event poll running whenever the screen was on (also on the lock screen, and every 3 s even with protection off), each tick also doing ~5 permission/screen/list system calls. Now: looks only while unlocked + protection on + apps chosen, decision only on change (or every 5 s), 400 ms on Home/Recents and for 10 s after unlock/app change, 2 s inside other apps (measured -83% CPU there, -35% on Home); stats saved in 5 s batches (`Repo.flush()` on leave / screen off); QS tile event-driven. Payment-safe switcher kept on purpose (owner chose it over always-on accessibility, which Super Money detects). vivo freezes the app at screen-off (`fast_freezer`) and can DROP `ACTION_USER_PRESENT`: never rely on it alone — `KeeperService.kick()` on screen-on (1 s keyguard check, lock screen only) and on every `startKeepOn()`. vivo also kills the frozen FGS ("low memory", adj 539) with NO sticky restart -> "stops working for a while"; the fix is the owner's vivo setting (Background power consumption = Allow + Autostart, set 2026-12-09). `adb shell dumpsys batterystats --reset` is refused on this phone: measure with /proc/<pid>/stat deltas.
- **Event-driven round (0.7.0, 2026-12-23, docs/FIX-PROMPT-5.md)**: KeeperService no longer polls; `FrontWatch` wakes it when a chosen/payment app's uid comes to the top, a 150 ms burst of usage queries confirms, one safety look per 60 s. Polling (0.6.0) stays only as fallback. "Does not appear" = vivo kills the process ~16x a day and Android had put the app in the RESTRICTED bucket, so WatchdogJob waited up to 3 h: needs battery optimisation OFF for Your Time (`SelfCheck.Issue.BATTERY`, Home card; the owner taps Allow). `switchOff()` ALWAYS holds (without it: on/off flapping). Anything animated or timed in the UI must stop when the window is hidden (`produceWhileVisible`, `CharacterView.onWindowVisibilityChanged`): the Settings character used to burn 730 ms CPU/min in the background.
- **Floating windows (0.7.2, 2026-12-23)**: after a payment app, vivo's `com.vivo.safecenter` can put a floating window over the next app; it becomes the "active window" and Your Time thought the app was left (counter missing for 4-12 s although the service was ON). `GuardService.appRoot()/stillFront()/coveredApp()` look for the chosen app's own window (`flagRetrieveInteractiveWindows`) and trust the usage events. Never use `rootInActiveWindow` alone to decide "left".
- Never use the uid-list overload of `addOnUidImportanceListener` (calls get lost: 4/10 instead of 18/18).
- Test the COUNTER WINDOW on screen (`dumpsys window windows | grep 'com.yourtime.app type=2032'` on the Reels tab), not only `enabled_accessibility_services`: "listed" does not mean "visible".
- Battery exemption: vivo's own page showed "Allow", but Android's list did not have us; set on the owner's request with `cmd deviceidle whitelist +com.yourtime.app` (2026-12-23). Check with `dumpsys deviceidle whitelist`.
- Daily limit per app (`AppSettings.dailyLimit`, 0 = off) forces BLOCKED like Focus mode. Relaxing it, or adding a chosen app to the payment list, goes through the countdown.
- YouTube is DISABLED on the owner's phone (seen 2026-12-23): it cannot be tested there; never enable it ourselves.
- Protection (master) OFF -> `service/ComponentGuard.kt` disables the GuardService component (hidden from Android's installed list); ON -> enabled. Manifest default stays enabled on purpose (updates never leave the service unavailable).
- Payment list = built-in (`PaymentGuard.isBuiltInPayment`) + user changes in `AppSettings.payExtra/payRemoved` (Settings > Payment and bank apps).
- Owner's phone has Your Time notifications turned off (importance NONE): notifications never show there; the Home card is the visible warning.
- Known gap: a payment app launched DIRECTLY from inside a chosen app while it is already running (no Home/Recents/shade in between, e.g. an in-app link) can still see Your Time (measured 3/3 with `monkey` launch). Recents, Home, notification tap and cold starts are safe.
- Link-opened reel (one allowed in Blocked) does NOT apply when the app was already on its reels screen when left, or when arriving straight from another guarded app (closes the quick-app-switch gap).

- Keywords: each keyword has `apps` (empty = every added app) and an action: Default / Cover / Auto-swipe / Block. Block = cover the reel at once and go back (feed posts: cover). The service only uses keywords where `appliesTo(pkg)`.
- On the owner's vivo phone, reinstalling the APK can switch the accessibility service off. After every install, check `adb shell settings get secure enabled_accessibility_services` contains com.yourtime.app; the owner turns it back on (never change it ourselves).

## Testing on the phone
- `uiautomator dump` pauses other accessibility services (Your Time too) while it runs, and hangs while the screen keeps moving. Use screenshots to judge Your Time's behaviour; use dumps only on still screens.
- Never swipe while a keyboard is open (glide typing types into fields).
- Tested 2026-11-22 on the phone: Instagram, YouTube, Muka, Edits (generic, no rules) all work in Blocked / Counter / Unrestricted, and keyword covers + auto-swipe work.

## Build / install
- Gradle needs a temp path without spaces: set `TEMP`/`TMP` to `E:\AndroidDev\tmp`, `JAVA_HOME=E:\AndroidDev\jdk-17.0.21+9`, `JAVA_TOOL_OPTIONS=-Djdk.net.unixdomain.tmpdir=E:\AndroidDev\tmp`, then `gradlew.bat assembleRelease`.
- Install: `E:\AndroidDev\sdk\platform-tools\adb.exe install -r app\build\outputs\apk\release\app-release.apk` (same key keeps user data).

## Owner's rules
- Verify fixes on the real phone over USB. Never change the phone's system/security settings.

## GitHub (public, MIT)
- Repo: https://github.com/Skseton007/your-time (branch `main`). `README.md` = user guide (short, with pictures), `docs/DEVELOPERS.md` = developer docs, `docs/images/` = README pictures (webp 540x1200 from the A16L emulator with a demo feed; no personal data), `LICENSE` = MIT.
- Published 2026-12-04 as a fresh history (one clean commit): the local `master` branch keeps the old history, which contains `docs/battery-before-2026-11-28.txt` (a full phone system dump). Never push `master`; work on `main`.
- Never commit: `release.jks`, `keystore.properties`, `local.properties`, APKs, phone dumps (all in .gitignore). APKs go to GitHub Releases. Every release needs the same APK twice: `YourTime-X.Y.Z.apk` and `YourTime.apk` (the README's one-click button = `releases/latest/download/YourTime.apk`).
- When a feature changes, update README.md too (Features / How to use).
- README film: made as code in `E:\Video Editor\09 - VideoHub\films\yourtime-how-it-works` (read its STATE.md first). Published 2026-12-23 as `media/your-time-how-it-works.mp4` (13.7 MB) + `media/preview.webp`; the README links the video through jsDelivr with a fixed commit (GitHub itself only downloads mp4 files), so a new video needs the new commit id in both links. The film and README.md say nothing about payment apps, pictures included (owner's wish, 2026-12-24): keep it that way; the technical notes stay in docs/ and here.
