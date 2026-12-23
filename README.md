<p align="center">
  <img src="app/src/main/res/drawable-nodpi/logo.png" width="140" alt="Your Time logo">
</p>

<h1 align="center">Your Time</h1>

<p align="center">
  <b>Take back the hours that Reels and Shorts steal.</b><br>
  A free, open-source, fully offline Android app that blocks, counts or filters Reels and Shorts
  inside the apps <i>you</i> choose: Instagram, YouTube, Facebook or any other app.
</p>

<p align="center">
  <a href="LICENSE"><img alt="License: MIT" src="https://img.shields.io/badge/license-MIT-green.svg"></a>
  <img alt="Android 9+" src="https://img.shields.io/badge/Android-9%2B-3DDC84?logo=android&logoColor=white">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white">
  <img alt="Offline" src="https://img.shields.io/badge/internet-not%20used-blue">
  <img alt="Version" src="https://img.shields.io/badge/version-0.7.1-orange">
</p>

---

## Contents

- [Why Your Time matters](#why-your-time-matters)
- [What the app does](#what-the-app-does)
- [Features](#features)
- [Download and install](#download-and-install)
- [Setup, step by step](#setup-step-by-step)
- [How to use it](#how-to-use-it)
- [Payment and bank apps (important)](#payment-and-bank-apps-important)
- [Privacy](#privacy)
- [How it works (for developers)](#how-it-works-for-developers)
- [Project structure](#project-structure)
- [Build from source](#build-from-source)
- [Add or fix rules for an app](#add-or-fix-rules-for-an-app)
- [Known limits](#known-limits)
- [FAQ](#faq)
- [Contributing](#contributing)
- [License](#license)

---

## Why Your Time matters

Short videos are designed to never end. You open Instagram to reply to one message, and 40 minutes later
you are still swiping. There is no last video, no natural stopping point, and the next one is always one
thumb-swipe away. Most people do not decide to lose that time; the feed decides for them.

That habit quietly takes:

- **Time**: minutes become hours every day, hours become weeks every year.
- **Focus**: constant 15–60 second switches make it harder to read, study or work on one thing.
- **Sleep**: "just one more" at night pushes bedtime later.
- **Mood**: endless comparison and outrage content leaves many people feeling worse, not better.

Deleting Instagram or YouTube is not a real answer. You still need messages, tutorials, music, long
videos and friends' posts. **Your Time removes only the endless part**: the Reels / Shorts feed. Everything
else in the app keeps working.

And because willpower is weakest exactly when you want to scroll, Your Time adds a **safety countdown**:
anything that makes the rules weaker waits (30 seconds by default) and can be cancelled. Making things
stricter is always instant. That small pause is often all it takes to change your mind.

It is for everyone: students before exams, people who work from a phone, parents, and anyone who has
looked up from a screen and wondered where the evening went.

---

## What the app does

You pick the apps (for example Instagram and YouTube) and give each one a **mode**:

| Mode | What happens |
|---|---|
| **Blocked permanently** | The Reels / Shorts tab and Shorts shelves are covered. If you open a reel from inside the app, you are sent back. One reel opened from a shared link may play, but only that one. |
| **Open with counter** | Reels work normally, while a small animated character counts every new reel. At your limit you get a warning, or the app closes and you take a break. |
| **Unrestricted** | Nothing is touched. Reels are still counted silently, so your daily total is honest. |

On top of the modes you get Focus mode, schedules, keyword filters, limits, stats and more.

---

## Features

- **Works in any app.** Instagram, YouTube and Muka have hand-tuned rules. Every other app gets
  automatic detection: Your Time recognizes a full-screen, swipe-up video pager and a "Reels" / "Shorts"
  tab by itself.
- **Three modes per app**: Blocked, Counter, Unrestricted.
- **Global reels mode**: set one mode for all your apps in one tap, with *Restore previous app modes* if
  you change your mind.
- **Focus mode**: one switch blocks reels in every app. Also available as a **Quick Settings tile**.
- **Schedules**: automatic blocking at set times (study hours, bedtime). Works across midnight
  (22:00 → 07:00).
- **Keyword filter**: hide or skip reels and posts whose title, caption or creator contains a word
  (for example `gta` also matches `GTA6`). Per keyword you choose:
  - which apps it works in (or all of them),
  - the action: **Default**, **Cover**, **Auto-swipe** or **Block** (cover at once and go back),
  - *whole word only* for exact matches.
  - A **match log** shows what was caught in the last 7 days.
- **Limits** (Counter mode): session limit, *warning only* or *close the app*, a 5 or 10 minute break,
  and the time your daily count resets.
- **Daily limit per app**: after 20 / 50 / 100 / 200 reels in one app, reels there stay blocked until the daily reset.
- **Safety countdown**: turning protection off, relaxing a mode, removing an app, keyword or schedule,
  and turning off Focus mode all wait for a countdown (30 s default, minimum 5 s) you can cancel.
- **Stats**: reels per day, week and month, per app, including apps you have removed.
- **Your own character**: replace the counter character with any Lottie (JSON) or animated WebP up to 500 KB.
- **Backup and restore**: export apps, keywords, settings and stats to one file; import them on a new phone.
- **Built-in guide**: 16 animated pages that walk you through setup and every feature.
- **Self-check**: after every start, reboot and update, Your Time checks its permissions. If something
  is missing, Home shows a *"Your Time needs attention"* card with the one step that fixes it.
- **Payment-app safe**: switches itself off so payment and bank apps never see an accessibility
  service (details [below](#payment-and-bank-apps-important)).
- **Dark theme** and **two languages**: English and Hindi.
- **100% offline**: no internet permission, no account, no ads, no tracking.

---

## Download and install

1. Open the [**Releases**](../../releases) page of this repository.
2. Download the latest `YourTime-x.y.z.apk` to your phone.
3. Tap the file. If Android asks, allow *Install unknown apps* for your browser or file manager.
4. Open **Your Time**. The setup guide starts by itself.

Requires **Android 9 (Pie) or newer**. Tested on a vivo phone with Android 16, with the real Instagram,
YouTube, Muka and Edits apps.

> Updating: install the new APK over the old one. Your settings are kept. On some phones (vivo, for example)
> an update switches the accessibility service off. If Home says *Setup needed*, switch it back on.

---

## Setup, step by step

The in-app guide does all of this with live status ticks. Here is the same thing in text.

### 1. Turn on Accessibility (required)
This lets Your Time see which screen is open in the apps you chose.

1. Home → **Open Accessibility settings**.
2. Find **Your Time** (under *Installed apps* or *Downloaded apps*; the name differs per phone).
3. Switch it **ON** and confirm.

> **Switch greyed out?** (Android 13+, apps installed from an APK): open *App info* for Your Time → tap
> the **⋮** menu (top right) → **Allow restricted settings** → confirm with your PIN, then try again.

### 2. Allow the overlay (required)
This lets Your Time draw a cover over a reel and show the counter.
Home → **Allow overlay** → find Your Time → switch on *Allow display over other apps*.

### 3. Allow notifications (recommended)
So Your Time can tell you if protection ever stops.

### 4. Keep it running in the background (important on many phones)
Phones save battery by killing background apps. Set Your Time's battery use to **Unrestricted** /
**Don't optimize**, and enable **Autostart** where your phone has it. The guide has a tip for your brand:

| Brand | Where to look |
|---|---|
| Xiaomi / Redmi / POCO | Settings → Apps → Manage apps → Your Time → Autostart ON, Battery saver: *No restrictions* |
| Oppo / Realme / OnePlus | Settings → Battery → App battery management → Your Time → allow background activity and auto-launch |
| Vivo / iQOO | Settings → Battery → Background power consumption → Your Time → Allow; enable Autostart |
| Samsung | Settings → Battery → Background usage limits → *Never sleeping apps* → add Your Time |
| Huawei / Honor | Settings → Apps → App launch → Your Time → turn off *Manage automatically*, enable all three switches |

Also **lock Your Time in the Recent apps screen** if your phone allows it.

### 5. Optional, but best: the automatic "switcher" mode
With two extra permissions, Your Time is **off everywhere** and switches itself **on only while one of
your chosen apps is open**. This is what keeps payment apps happy and uses the least battery.

1. **Usage access**: Settings → Payment apps → **Open Usage access** → allow Your Time.
2. **Secure-settings permission**: needs a computer once. Install
   [Android platform-tools](https://developer.android.com/tools/releases/platform-tools), turn on
   *USB debugging* in Developer options, connect the phone and run:

   ```bash
   adb shell pm grant com.yourtime.app android.permission.WRITE_SECURE_SETTINGS
   ```

   The app also has a **Copy command** button for this.

That's it. After this, the Accessibility switch for Your Time will look *off* in Android settings
whenever you are outside your chosen apps. That is normal: it is switching itself.

> Android removes this permission when the app is **uninstalled** (not when it is updated). If you
> reinstall, Home will show the attention card; run the command again.

---

## How to use it

### Home: your control room
- **Protection**: the master switch for every rule.
- **Focus mode**: block reels everywhere, now.
- **Global reels mode**: one mode for all apps.
- **Today's total**: reels watched today, per app.
- **Your apps**: each app with its mode. Tap to change.

### Add your apps
Apps tab → **Add app** → pick an app (any installed app works) → choose its **Reels / Shorts mode** on
its card. Turn on **Keyword filter** on the card for apps you want filtered.

> Tip: start with **Counter** for a few days to see your real habit, then move to **Blocked**.

### Focus mode
Switch it on when you study, work or go to sleep. Every added app becomes fully Blocked; your own modes
come back when you turn it off. Add the **Focus mode** tile to Quick Settings for one-tap access.

### Schedules
Settings → Schedule → **Add schedule** → name, days, start and end time → Save. While a schedule is active,
every app is blocked and Home tells you why.

### Keywords
Keywords tab → type a word → choose *Works in* apps and an *Action* → Add. Check the **Match log** to see
what was caught.

> Auto-swipe scrolls for you. To a platform this can look like automated behaviour, so test it with a
> spare account first.

### Limits
Settings → Limits: session limit, what happens at the limit, break length, daily limit per app, daily reset time and the
safety countdown length.

### Backup
Settings → Backup and restore → **Export** before you change phones or reinstall; **Import** to restore.

---

## Payment and bank apps (important)

Many payment apps (super.money, PhonePe and others) refuse to run while **any** accessibility service
is active. Your Time handles this itself:

- **With the two optional permissions** (step 5): Your Time is only on inside your chosen apps. The moment
  you leave them (Home, Recents, notification shade, a payment window, screen off) it takes itself out of
  Android's active list, so payment apps never see it. Measured on a real phone: 28 payment-app openings,
  0 warnings.
- **Without them**: Your Time switches itself off when a payment app opens and shows a one-tap
  "turn back on" notice.

The payment list is built in and editable: Settings → Payment apps → **Payment and bank apps**.

Your Time only ever changes **its own** entry. It never turns other apps' accessibility services on or off.

---

## Privacy

- **No internet permission.** The app cannot send anything anywhere. (The *Our Store* button only opens a
  web page in your own browser.)
- **No account, no ads, no analytics.**
- It reads **only visible text** (titles, captions, creator names, tab labels) and **only inside the apps
  you choose**.
- It **never reads password fields**, and keeps only a small, capped copy of the screen in memory while
  deciding.
- Everything (settings, stats, keywords) stays on your phone. Backups are files you control.

Because the code is open source under MIT, anyone can check this.

---

## How it works (for developers)

```mermaid
flowchart LR
    A[App in front changes] --> K{KeeperService<br/>chosen app?}
    K -- yes --> ON[Add GuardService to<br/>enabled accessibility services]
    K -- no / payment app --> OFF[Stay off]
    ON --> G[GuardService reads<br/>accessibility events]
    G --> S[Snapshot: capped<br/>copy of the screen]
    S --> R{Rules.kt + rules.json<br/>or generic detection}
    R -- reels screen --> M{Effective mode}
    M -- Blocked --> B[Cover + go back]
    M -- Counter --> C[Count + character popup<br/>limit / break]
    M -- Unrestricted --> U[Count silently]
    R -- feed post --> KW[KeywordMatcher<br/>cover / swipe / block]
    G -- user leaves app --> X[switchOff: remove itself]
```

- **Accessibility service** (`GuardService`): receives screen events only from the chosen apps, builds a
  capped snapshot of the view tree (`engine/Snapshot.kt`, depth cap 45) and decides.
- **Detection rules** (`assets/rules.json`): per-app view IDs, descriptions and texts for the Reels/Shorts
  tab, the player and Shorts shelves. Apps without an entry use **generic rules**: a "Reels"/"Shorts"
  bottom tab by label, RecyclerView feed cards for keywords, and a full-screen **vertical pager** as the
  reels screen.
- **Overlays** (`Overlays.kt`): covers, the counter popup, banners and the choice dialog, drawn as
  `TYPE_ACCESSIBILITY_OVERLAY` so they sit below the status bar and vanish when you leave the app.
- **Switcher** (`KeeperService`): reads usage events only while the phone is unlocked with the screen on
  and protection is on with at least one chosen app (otherwise no timer at all). 400 ms ticks on
  Home/Recents and for 10 s after an unlock or app change, 2 s while you stay in another app; the on/off
  decision runs only when something changed. It adds
  GuardService to `enabled_accessibility_services` only while a chosen app is in front.
- **Stats saving**: reel counts and keyword logs are saved in 5-second batches and at once when you
  leave the app or the screen turns off.
- **Self-healing**: `SelfCheck` runs at process start, boot, update and app open; `WatchdogJob` (a
  15-minute persisted job) restarts the switcher after crashes; `BootReceiver` restores it after a reboot.
- **ComponentGuard**: when Protection is off, the accessibility component is disabled, so the service is
  not even listed.
- **State** (`data/Repo.kt`): one store for apps, modes, keywords, schedules, stats, the pending-change
  countdown and `effectiveMode()` (Focus mode or an active schedule forces Blocked).

---

## Project structure

```
app/src/main/
├── AndroidManifest.xml
├── assets/rules.json              # per-app detection rules (edit when apps change)
├── java/com/yourtime/app/
│   ├── YourTimeApp.kt             # Application class
│   ├── data/
│   │   ├── Models.kt              # AppData, AppRule, settings, JSON (de)serialization
│   │   ├── Repo.kt                # state store, countdown rule, stats, effectiveMode()
│   │   └── Rules.kt               # parses rules.json, generic rules for unknown apps
│   ├── engine/
│   │   ├── Snapshot.kt            # capped screen copy, vertical-pager detection
│   │   └── KeywordMatcher.kt      # keyword matching
│   ├── service/
│   │   ├── GuardService.kt        # the accessibility engine
│   │   ├── KeeperService.kt       # the switcher (on only in chosen apps)
│   │   ├── Overlays.kt            # covers, counter, banners, dialogs
│   │   ├── PaymentGuard.kt        # payment / bank app handling
│   │   ├── SelfCheck.kt           # permission check + attention card
│   │   ├── FrontWatch.kt          # Android's "app came to the front" callback
│   │   ├── ReviveAlarm.kt         # non-waking 60 s alarm: restart after the phone killed the app
│   │   ├── WatchdogJob.kt         # 15-min restart job
│   │   ├── ComponentGuard.kt      # hides the service while protection is off
│   │   ├── BootReceiver.kt        # start after reboot
│   │   ├── FocusTileService.kt    # Quick Settings tile
│   │   ├── Notifier.kt            # notifications
│   │   └── SwitchLog.kt           # last 50 on/off events (developer panel)
│   ├── ui/                        # Jetpack Compose screens
│   │   ├── MainActivity.kt, Theme.kt, CharacterView.kt
│   │   ├── HomeScreen.kt, AppsScreen.kt, KeywordsScreen.kt
│   │   ├── StatsScreen.kt, SettingsScreen.kt
│   │   └── GuideScreen.kt         # 16-page animated setup guide
│   └── util/LocaleUtil.kt         # in-app language
└── res/
    ├── values/strings.xml         # English
    └── values-hi/strings.xml      # Hindi
docs/                              # development notes from testing on a real phone
```

---

## Build from source

**You need:** JDK 17 and the Android SDK (Android Studio includes both).

```bash
git clone https://github.com/Skseton007/your-time.git
cd your-time
./gradlew assembleDebug          # Windows: gradlew.bat assembleDebug
```

The APK is in `app/build/outputs/apk/debug/`. Install it with:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Signed release build
Create your own keystore, then a `keystore.properties` file in the project root (it is git-ignored):

```properties
storeFile=release.jks
storePassword=your-store-password
keyAlias=your-alias
keyPassword=your-key-password
```

```bash
./gradlew assembleRelease
```

Without `keystore.properties`, the release build is produced unsigned.

> **Windows tip:** if your user folder has a space in its name and Gradle fails, set `TEMP` and `TMP`
> to a folder without spaces before building.

Tech: Kotlin, Jetpack Compose (Material 3), DataStore, Coroutines, Lottie. `minSdk 28`, `targetSdk 34`.

---

## Add or fix rules for an app

Apps change their screens. When a reels screen is no longer detected:

1. Unlock **Developer mode**: Settings → About → tap 7 times. It shows what Your Time reads on screen
   and which rule fired.
2. Open the app's reels screen and note the view IDs / descriptions / texts.
3. Add or edit the app's entry in `app/src/main/assets/rules.json`, then use **Reload rules**.

Most apps need no entry at all: the generic detection handles them.

---

## Known limits

- A payment app opened **directly from a link inside** a chosen app (no Home/Recents in between) can still
  briefly see Your Time. Opening it from Home, Recents or a notification is safe.
- If Your Time is **force-stopped while a payment app is open**, Android removes the service; it comes back
  at the next app start or reboot.
- **Android Advanced Protection** (Android 16) only allows verified accessibility tools. While it is on,
  Your Time stays off and explains why. It will never try to get around this.
- On some phones, installing an update switches the accessibility service off. Switch it back on.
- When Instagram or YouTube redesign a screen, detection may need a `rules.json` update.

---

## FAQ

**Will it block normal videos or my messages?**
No. Only the Reels/Shorts tab, Shorts shelves and the short-video player are affected. Long videos,
messages, posts and search keep working (keywords can also cover feed posts if you want that).

**Can I turn it off quickly when I really need to?**
Yes, but with a countdown (30 s by default). That's on purpose. You can lower it in Settings (minimum 5 s).

**Does it drain the battery?**
In switcher mode it is fully off outside your chosen apps. The switcher sleeps with the screen off, on
the lock screen and while protection is off. While you use other apps it does not poll: Android tells it when a
chosen app opens (one safety look every 30 seconds; phones without that callback fall back to light polling).
No wake locks, no network, and its one recovery alarm never wakes the phone.

**Does it need root?**
No. The optional `adb` command is run once from a computer; no root needed.

**Why does it need Accessibility?**
It is the only Android API that lets an app see which screen is open inside another app. Your Time uses
it only in the apps you choose and never reads passwords.

---

## Contributing

Issues and pull requests are welcome, especially:

- `rules.json` updates when an app changes its screens,
- rules for more apps,
- translations (copy `res/values/strings.xml` to `res/values-<lang>/`),
- bug reports with phone model, Android version and the app version you tested.

Please test changes on a real phone. When you change a feature, update the matching `guide_pN` page in
**every** language.

---

## License

[MIT](LICENSE) © 2026 SK IBRAHIM HOSSAIN

Free to use, modify and share. If Your Time gives you back some hours, pass it on to someone who needs it.
