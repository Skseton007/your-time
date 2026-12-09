# Fix round 4: battery drain + "stops working for a while" (2026-12-09, 0.6.0)

Phone: vivo V2426, Android 16. `dumpsys batterystats --reset` is refused from adb on this phone
("Package android does not belong to 2000"), so CPU was measured from `/proc/<pid>/stat` deltas
(utime+stime ticks of 10 ms) over fixed windows with the screen on.

## Diagnosis
- No wake locks, no alarms, no network (no INTERNET permission), no sensors. One 15-min watchdog job.
- **Drain:** `KeeperService` queried usage events every 400 ms whenever the screen was on (also on the lock
  screen, and every 3 s even with protection off), and every tick also ran ~5 permission / screen / lock /
  settings calls. One usage query costs ~3-4 ms CPU on this phone's power-saving cores.
- **Outages (Problem 2):** vivo freezes the app at screen-off (`am_app_frozen ... fast_freezer`) and kills
  the frozen foreground service as "low memory" (adj 539) - 16 kills on 2026-12-09 before the fix. After such a
  kill Android scheduled **no** restart (no ServiceRecord), so nothing switched protection on until the
  15-min watchdog or the app was opened.
- Also: one full DataStore write per counted reel / keyword match; Quick Settings tile refreshed every 4 s
  while the panel was open.

## Changes
- `KeeperService`: asleep (no timer) unless unlocked + protection on + apps chosen. Decision only when the
  front app changed, a hold is ending, or every 5 s. 400 ms ticks on Home/Recents and for 10 s after an unlock
  or app change; 2 s while staying in another app. `kick()` on screen-on (1 s keyguard check, lock screen only,
  no usage query) and on every `startKeepOn()` - vivo can drop `ACTION_USER_PRESENT` while the app is frozen
  (found on the phone: 0.6.0's first build stayed asleep after an unlock).
- `Repo`: reel counts / keyword logs saved in 5 s batches; `Repo.flush()` when a chosen app is left, the
  service stops or the screen turns off. A force-stop right after leaving Instagram kept all 4 counts.
- `FocusTileService`: redraws on data changes; 1 s tick only during the "stopping in N s" countdown.
- Owner's vivo setting (not code): Background power consumption = Allow + Autostart. After it the process
  runs at adj 200 and was not killed again (checked through screen-off, unlock, reboot).

## Before / after (same phone, same vivo settings, ~322 s each, screen on)
| Where | 0.5.0 switcher | 0.6.0 | |
|---|---|---|---|
| Inside another app (Calculator) | 2.16 s CPU | 0.37 s | -83% |
| Home screen | 2.06 s | 1.33 s | -35% (fast on purpose) |
| Lock screen / screen off | polled | no usage query | -100% |

## Tested on the phone (2026-12-09)
YouTube (Blocked): ON at open, Shorts shelf + Shorts tab covered, taps on them blocked, keyword "shorts"
covers search history row + search results. Instagram (Counter): ON, popup with character counted 4 reels,
Stats = Instagram 4 after a force-stop. Home/Recents -> OFF. Screen off -> no polling; unlock -> ON again.
Reboot -> switcher starts, YouTube ON / Home OFF. No crashes in `logcat -b crash`.
Note: vivo sometimes stops showing this app's `Log.i` lines (YT-Switch) - check
`settings get secure enabled_accessibility_services` instead.
