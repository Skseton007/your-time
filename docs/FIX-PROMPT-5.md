# Fix round 5: "does not appear" + background battery (2026-12-23, 0.7.0)

Phone: vivo V2426, Android 16. CPU from `/proc/<pid>/stat` (10 ms ticks), screen on, USB connected.

## Diagnosis (from the phone, before any change)
- `dumpsys activity exit-info`: 16 LOW_MEMORY kills between 2026-12-22 22:47 and 2026-12-23 13:32, several in the same second as an unlock.
- Usage events, 24 h: the switcher service stopped 11 times without an immediate restart, 434 min in total (132 min with the
  screen on). 7 of 15 Instagram visits fell into such a gap. Why vivo's kill skips the normal restart is not proven.
- Standby bucket went to 45 (RESTRICTED) about 10 min after every use, so the 15-min watchdog job was held back (worst gap 189 min).
  Your Time was not on Android's battery-optimisation exemption list.
- Android's battery record: Your Time 0.369 of 177 mAh (0.2 %) since the last full charge.
- Code: `scan()` left the app without a hold -> ON/OFF/ON/OFF within 0.1 s; an old service instance could clear the new one's
  `instance`; "listed but not running" was never repaired; every counted reel rebuilt the popup; the break banner vanished at once;
  character at 30 fps all the time, also behind a closed Settings screen.

## Before / after (same phone)
| Situation | 0.6.0 | 0.7.0 |
|---|---|---|
| Home screen, idle | 310 ms CPU / 90 s, 393 wakeups | 20 ms / 60 s, 15 wakeups |
| One reel playing, 25 s (counter shown) | 7280 ms | 950 ms |
| Swiping 3 reels | 2790 ms | 2550 ms |
| Instagram opened -> switched on | up to 2.4 s after launch from another app | 64-139 ms after it resumed |

Your Time left on its Settings screen, then Home: 730 ms / 60 s before the CharacterView fix (measured on a 0.7.0 test build;
the code was the same in 0.6.0), 60 ms / 60 s after it.

## Tested on the phone
Instagram and Muka switch on from Home, Instagram also from another app; Home switches off with a single OFF. Counter 4/4 reels.
Daily limit 20 reached -> Reels tab covered, reels blocked; back to Off through the countdown. Super Money launched directly from
Instagram 3x: not in the list 3 s later, OFF about 90-170 ms after its resume (the known direct-jump gap is NOT closed).
`am crash` -> back and working.

## Not tested
YouTube (disabled on the phone). Lock/unlock with the new code. Recovery after a real vivo kill with battery use allowed (needs the owner's
"Allow" tap, then a day of use). Break banner, keyword covers and the payment-list countdown after the change.

## Payment apps re-checked (0.7.1, 2026-12-23)
- `KeeperService`: a payment app coming to the top now sets a 15 s hold even while we are off (a slow start or app lock could
  outlast the old 2.5 s), released 0.3 s after it leaves. The front app is read again right before every switch-on and in
  `startCheck`, so an old look can never switch us on inside another app.
- Results (list state read 1-3.5 s after opening; 0 = Your Time is off): Home -> PhonePe, Paytm for Business, super.money,
  Groww, Binance, Flipkart: 0 in all 6, no warning words on the screen. Instagram -> payment app without Home: 0 in 5/5.
  Recents: 0. Calculator, Settings, Chrome, Gmail, Edits: 0. These ran on the first 0.7.1 build (2.5 s release).
- Final build: 12 fast Instagram <-> payment switches (0.3 / 0.8 / 1.5 s): Instagram on within 1.2 s 12/12, on inside a
  payment app 0/12, no Accessibility settings screen opened.
- Once a vivo security screen (`com.vivo.safecenter`) showed over Paytm for Business; not reproduced, text not read. Your Time was off.

## Owner: "still not there in Instagram" -> fixed (0.7.2, 2026-12-23)
- Reproduced: service ON, but no counter on the Reels tab for 4 s in 6/6 tries, about 12 s in another. Earlier tests had only checked the
  list, not the screen.
- Seen in a logging build: `com.vivo.safecenter` floating window after PhonePe / Paytm -> "left to com.vivo.safecenter" -> OFF for 2.5 s,
  repeatedly. The 6/6 case itself was not caught in a log; the same floating window is the likely cause.
- Fix: follow the chosen app's own window (see CLAUDE.md). The real floating window did not come back during the re-tests, so it was
  simulated in a test build (active window always "safecenter"): counter 15/15, leaving still switches off.
- Final build (versionCode 20): Instagram counter 18/18 within 1.1 s (Home, 5 payment apps, after 12 s in Calculator), Muka 2/2, on inside
  payment apps 0/10.
- Background CPU, final build: Home 8.5 ms / 45 s (0.6.0: 310 ms / 90 s), 3 ordinary app switches 10 ms, screen off 5 ms / 30 s.
  At the rate Android itself booked (0.369 mAh for 25.3 s CPU) that is roughly 0.005 % of the battery per day: an estimate, not a measurement
  on battery.
- Phone, not Your Time: on battery 10:04-15:11 the phone lost 662 mAh, 311 of them with the screen off (51 min). Top users super.money 35.9,
  launcher 32.0 mAh. The Wi-Fi hotspot is on (ap0 tethered, 1 client; last start in the log 2026-12-21 19:20). Left as it is.
- Still open: a day on battery, lock/unlock, a real vivo kill with the exemption, YouTube (disabled on the phone).

## Background check (0.7.3, 2026-12-23)
- Per-thread CPU on Home, 50 s, 0.7.2: 11.7 ms in total (8.5 ms main thread), 39 wakeups. 0.6.0 was 310 ms / 90 s, 393 wakeups.
- Payment apps opened from Home no longer start a 3 s look-around (`onFrontCallback`): only when a chosen app was in front before.
- Regression on 0.7.3: Instagram counter 6/7 within 1.1 s (the miss was the first open right after the install; there 1.5 s later),
  on inside payment apps 0/5, off at screen off.
