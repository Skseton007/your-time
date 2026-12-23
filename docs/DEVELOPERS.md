# Your Time for developers

Back to the [README](../README.md).

## How it works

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
│   │   ├── ReviveAlarm.kt         # non-waking alarm: restart after the phone killed the app
│   │   ├── WatchdogJob.kt         # hourly restart job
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

## Add or fix rules for an app

Apps change their screens. When a reels screen is no longer detected:

1. Unlock **Developer mode**: Settings → About → tap 7 times. It shows what Your Time reads on screen
   and which rule fired.
2. Open the app's reels screen and note the view IDs / descriptions / texts.
3. Add or edit the app's entry in `app/src/main/assets/rules.json`, then use **Reload rules**.

Most apps need no entry at all: the generic detection handles them.

## Contributing

Issues and pull requests are welcome, especially:

- `rules.json` updates when an app changes its screens,
- rules for more apps,
- translations (copy `res/values/strings.xml` to `res/values-<lang>/`),
- bug reports with phone model, Android version and the app version you tested.

Please test changes on a real phone. When you change a feature, update the matching `guide_pN` page in
**every** language.
