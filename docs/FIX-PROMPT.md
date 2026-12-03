# Your Time — Fix Prompt (round 2, found on the owner's real phone)

Owner phone: vivo V2426, Android 16, 1080x2400. Real YouTube 21.41.x and Instagram 454.x.
Rule for this round: **verify every fix on the real phone over USB, one fix at a time, with a screenshot.
Never touch the phone's system/security settings (accessibility list, quick-settings layout); the owner does those.**

## Problems the owner reported

1. Green code/debug text is printed on top of the screen (developer read-out overlay).
2. "Hidden by Your Time" covers stay on screen over the quick-settings panel, the home screen and other apps.
3. Settings (and other screens) look cut off / not matching.
4. Reels/Shorts are sometimes visible for a moment even in Blocked mode.
5. After a restriction is turned off (or protection off) the YouTube video / feed is still hidden or not shown.
6. The same behaviour must work the same way in every targeted app (YouTube and Instagram), driven by the same settings.
7. Many covers lag behind scrolling, sit in the wrong place or are far too big (half of the Home feed hidden).

## Fixes (do in this order)

### F1 — No debug text on screen
- Remove the overlay read-out completely. Developer mode shows its read-out only INSIDE the app (Settings > Developer).
- Developer mode stays hidden and OFF by default. Switch it OFF on the owner's phone.

### F2 — Covers must never show over system UI or other apps
- Draw every overlay as TYPE_ACCESSIBILITY_OVERLAY (it sits below the status bar, quick settings and notification shade).
- When the system UI, a different app, the screen lock or the launcher is the active window: remove covers, counter and popups at once.
- Safety net: while active, a light check (about once a second) confirms the chosen app is still the active window; if not, hide all overlays.
- Hide everything on screen-off, on service unbind, when master switch goes off and when the app's effective mode needs no overlay.

### F3 — No leaks in Blocked mode
- Scan right away on every content / scroll event of the chosen app (short throttle ~120 ms while covers exist).
- In Blocked mode, when a reels/shorts screen opens that is not allowed: cover the whole screen immediately, then go back.
- Shelf covers: cover only the Shorts cards and the Shorts header row (never a big fixed fraction of the screen). Clamp to the visible screen.

### F4 — Settings changes apply at once
- The service watches the settings store. On any change: re-evaluate; if nothing needs hiding, remove all covers immediately.
- Unrestricted / protection off / keyword filter off: no covers, no popups, no counter, no swipes.
- The long-video popup disappears when its video is no longer on screen.

### F5 — Same logic for every targeted app
- All detection comes from rules.json; no app-specific code paths. Adding any installed app uses the same engine.

### F6 — UI polish (check each screen on the phone)
- Respect status bar, navigation bar and display cut-out insets on every screen and dialog.
- No clipped text, no buttons cut off, long labels wrap; check Home, Apps, Keywords, Stats, Settings, Guide, dialogs, in English and Hindi.

## Done means
- Screenshots from the real phone for: YouTube Home (Blocked), YouTube Shorts tab, quick-settings panel while YouTube is open, home screen after leaving YouTube, YouTube with protection off, Instagram Reels (Blocked and Counter), all five tabs.
- A short report: what was fixed, what still fails.
