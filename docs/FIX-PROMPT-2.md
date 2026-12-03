# Fix prompt 2 — payment app says "Turn off accessibility access" (permanent fix)

## Analysis (2026-11-23, checked on the phone over USB)
- Payment app = **super.money** (`money.super.payments`). At start it lists EVERY enabled non-system accessibility
  service ("Your Time", "OnlyFlow") and refuses to work until they are off. That is the app's own security check;
  it cannot be fixed from inside the payment app.
- Today's state: Your Time + OnlyFlow + Wispr Flow all enabled, nothing crashed, Your Time's process was NOT killed
  since 2026-11-22 20:49 (exit-info). So it is not a crash / battery-kill problem.
- Why it came back: on 2026-11-21/22 OnlyFlow was given `pauseOthers()/restoreOthers()` (it switched Your Time off while
  a payment app was open and back on afterwards). The Play-Store audit session then REMOVED that code from OnlyFlow
  (only the unused field `Settings.pausedOthers` is left). Since then nobody pauses Your Time -> the dialog returned
  (~10 h after the new OnlyFlow build). Root cause = Your Time depended on another app to manage its on/off state.
- OnlyFlow still holds WRITE_SECURE_SETTINGS (granted once with adb); Your Time holds nothing.

## Permanent design: Your Time pauses ITSELF (no other app involved)
1. `service/PaymentGuard.kt`: list of payment/bank packages (copy OnlyFlow's BUILT_IN + KEYWORDS + `money.super.payments`
   as MUST_PAUSE); user can add/remove in Settings.
2. Before the payment app starts its check: react to the launcher icon tap (label -> package, as OnlyFlow does) and to
   the first window event of the payment package. Then pause = remove ONLY our own entry from
   `enabled_accessibility_services` (never touch other apps' entries) and keep a tiny foreground "keeper".
3. Keeper: while paused, watch the front app (usage access); when the payment app is left (2 checks in a row) or after
   45 min, put our own entry back and re-bind. Persist `pausedFor` so a process death / reboot still restores it
   (BootReceiver + app start call `recover()`).
4. Permanent guard against "off all day": the keeper also watches `enabled_accessibility_services` with a
   ContentObserver; if our entry vanishes while the master switch is on and the user did not pause by hand, put it back.
   If the permissions are missing: fall back to `disableSelf()` + a one-tap "turn back on" notification (never silent).
5. Home/Settings: show status "Auto-pause for payment apps: ready / needs 2 permissions".
6. Update `GuideScreen` text (both languages), CLAUDE.md file map, and keep OnlyFlow untouched.

## Needs the owner's OK (system/security changes, never done silently)
- `adb shell pm grant com.yourtime.app android.permission.WRITE_SECURE_SETTINGS`
- Usage access for Your Time (owner switches it on in Settings, or `appops set ... GET_USAGE_STATS allow`).

## Verify on the phone
Open super.money (look only, no input): dialog must NOT appear; leave it: Your Time must be back on within ~1 s;
reinstall/reboot: still restored; reels blocking still works.
