<div align="center">

<img src="docs/images/icon.png" width="120" alt="Your Time logo" />

# Your Time

### Take back the hours that Reels and Shorts steal.

**A free Android app that blocks, counts or filters Reels and Shorts** in the apps you choose:
Instagram, YouTube, Facebook or any other app. Messages, posts and long videos keep working.

[![Download the APK](https://img.shields.io/badge/⬇_DOWNLOAD_APK-one_click-FF9A4D?style=for-the-badge&labelColor=1B1B1B)](https://github.com/Skseton007/your-time/releases/latest/download/YourTime.apk)

[![Latest version](https://img.shields.io/github/v/release/Skseton007/your-time?label=latest&color=FF9A4D)](https://github.com/Skseton007/your-time/releases/latest)
![Android 9+](https://img.shields.io/badge/Android-9%2B-3DDC84?logo=android&logoColor=white)
![Offline](https://img.shields.io/badge/internet-not_used-blue)
[![License: MIT](https://img.shields.io/badge/license-MIT-green)](LICENSE)

3.7 MB · free · no account · no ads · works offline · English and हिन्दी

<!-- FILM -->

<img src="docs/images/home.webp" width="190" alt="Home screen: protection, Focus mode and today's total" />&nbsp;
<img src="docs/images/instagram-counter.webp" width="190" alt="The counter on top of Instagram Reels" />&nbsp;
<img src="docs/images/youtube-blocked.webp" width="190" alt="YouTube with the Shorts shelf and the Shorts tab hidden" />&nbsp;
<img src="docs/images/stats.webp" width="190" alt="Reels per day in the last week" />

</div>

---

## Contents

[What it does](#what-it-does) ·
[Download and install](#download-and-install) ·
[Set up](#set-up-about-3-minutes) ·
[How to use it](#how-to-use-it) ·
[All features](#all-features) ·
[Where is what?](#where-is-what) ·
[Payment apps](#payment-and-bank-apps) ·
[Privacy](#privacy) ·
[What's new](#whats-new-in-07) ·
[Questions](#questions-and-answers) ·
[Known limits](#known-limits) ·
[For developers](#for-developers)

---

## What it does

You open Instagram to answer one message, and 40 minutes later you are still swiping. Your Time takes away **only the
endless part**. You choose the apps, and for each app one of three modes:

<table>
<tr><th width="33%">🚫 Blocked</th><th width="33%">🔢 Counter</th><th width="33%">✅ Unrestricted</th></tr>
<tr>
<td align="center"><img src="docs/images/instagram-blocked.webp" width="190" alt="Instagram with the Reels tab hidden" /></td>
<td align="center"><img src="docs/images/instagram-limit.webp" width="190" alt="Counter with the message Limit reached" /></td>
<td align="center"><img src="docs/images/apps.webp" width="190" alt="Apps screen with a mode for each app" /></td>
</tr>
<tr>
<td>The Reels / Shorts tab is hidden. Open a reel anyway and you are sent back.</td>
<td>Reels work, and a small character counts every one. At your limit you get a warning, or the app closes.</td>
<td>Nothing is touched. Reels are only counted quietly, so your daily total is honest.</td>
</tr>
</table>

**And you cannot trick yourself.** Making a rule stricter works at once. Making it weaker waits 30 seconds, and you can
cancel. That small pause is often enough to change your mind.

---

## Download and install

1. On your phone, tap **[⬇ Download YourTime.apk](https://github.com/Skseton007/your-time/releases/latest/download/YourTime.apk)**.
   The download of the newest version starts right away.
2. Open the downloaded file and tap **Install**. If Android asks, allow **"Install unknown apps"** for your browser.
   Android asks this for every app that does not come from the Play Store.
3. Open **Your Time**. The setup guide starts by itself.

**You need:** Android 9 or newer. Tested with the real Instagram, YouTube, Muka and Edits apps on a vivo phone with
Android 16.

> **Updating?** Install the new file over the old one. Your settings and stats stay. On some phones an update switches the
> accessibility service off. If Home says **Setup needed**, switch it on again.

---

## Set up (about 3 minutes)

The guide in the app shows every step and ticks it off when it is done.

| Step | What you do | Why |
|---|---|---|
| **1. Accessibility** (needed) | Home → **Open Accessibility settings** → **Your Time** → ON | So the app can see that a reel is open |
| **2. Overlay** (needed) | Home → **Allow overlay** → **Your Time** → ON | So it can hide a reel and show the counter |
| **3. Notifications** | Tap **Allow** | So it can tell you if protection ever stops |
| **4. Battery** | Set to **Unrestricted** and turn on **Autostart** if your phone has it | So the phone does not stop the app |
| **5. Automatic mode** (best) | See below | Off everywhere, on only in your chosen apps |

<details>
<summary><b>The Accessibility switch is grey?</b></summary>
<br>

This happens on Android 13 and newer. Open **App info** of Your Time → tap **⋮** at the top right → **Allow restricted
settings** → confirm with your PIN. Then try again.
</details>

<details>
<summary><b>Where is the battery setting on my phone?</b></summary>
<br>

| Phone | Where to look |
|---|---|
| Xiaomi, Redmi, POCO | Settings → Apps → Manage apps → Your Time → Autostart ON, Battery saver: **No restrictions** |
| Oppo, Realme, OnePlus | Settings → Battery → App battery management → Your Time → allow background activity and auto-launch |
| Vivo, iQOO | Settings → Battery → Background power consumption → Your Time → **Allow**. Also turn on Autostart |
| Samsung | Settings → Battery → Background usage limits → **Never sleeping apps** → add Your Time |
| Huawei, Honor | Settings → Apps → App launch → Your Time → turn off **Manage automatically**, turn on all three switches |

Also lock Your Time in the Recent apps screen, if your phone can do that.
</details>

<details>
<summary><b>Automatic mode: off everywhere, on only in your chosen apps</b></summary>
<br>

This keeps payment apps happy and uses the least battery. It needs a computer **once**.

1. In the app: **Settings → Payment apps → Open Usage access** → allow Your Time.
2. On the computer: install [Android platform-tools](https://developer.android.com/tools/releases/platform-tools).
3. On the phone: turn on **USB debugging** in Developer options and connect the cable.
4. Run this command (the app has a **Copy command** button for it):

   ```bash
   adb shell pm grant com.yourtime.app android.permission.WRITE_SECURE_SETTINGS
   ```

After this, the Accessibility switch of Your Time looks **off** whenever you are outside your chosen apps. That is normal:
the app switches itself. Android keeps this permission when you update, but removes it when you uninstall.
</details>

---

## How to use it

1. **Add your apps.** Apps tab → **Add app** → choose Instagram, YouTube or any other app.
2. **Choose a mode** on the app's card. Tip: start with **Counter** for a few days to see your real number, then move to
   **Blocked**.
3. **Need to study, work or sleep?** Turn on **Focus mode** on Home. Reels are blocked in every app until you turn it off.
4. **Tired of one topic?** Keywords tab → type a word, for example `gta` → choose what should happen.

<div align="center">
<img src="docs/images/focus.webp" width="190" alt="Focus mode is on" />&nbsp;
<img src="docs/images/keywords.webp" width="190" alt="Adding a keyword" />&nbsp;
<img src="docs/images/keyword-cover.webp" width="190" alt="A reel hidden because of the word gta" />&nbsp;
<img src="docs/images/schedule.webp" width="190" alt="Schedules for study time and sleep" />
</div>

---

## All features

| Feature | What it does for you |
|---|---|
| **Works in any app** | Instagram, YouTube and Muka have their own rules. In every other app Your Time finds the Reels / Shorts screen by itself. |
| **Focus mode** | One switch blocks reels in every app. Also a button in your Quick Settings. |
| **Schedules** | Blocks by itself at fixed times, for example 16:00 to 19:00 for study or 22:00 to 07:00 for sleep. |
| **Global mode** | Sets one mode for all your apps in one tap. You can bring the old modes back. |
| **Keywords** | Hides or skips reels and posts with a word in the title, caption or creator name. For each word: **Cover**, **Auto-swipe** or **Block**, in all apps or only some. |
| **Match log** | Shows what your keywords caught in the last 7 days. |
| **Session limit** | After your number of reels you get a warning, or the app closes and you take a 5 or 10 minute break. |
| **Daily limit** | After 20, 50, 100 or 200 reels in one app, reels there stay blocked until the next day. |
| **Safety countdown** | Every change that makes a rule weaker waits (30 seconds, at least 5). You can cancel. |
| **Stats** | Reels per day, week and month, for each app. |
| **Your own character** | Replace the little counter character with your own Lottie or animated WebP file (up to 500 KB). |
| **Backup** | Saves apps, keywords, settings and stats in one file. Import it on a new phone. |
| **Self-check** | If a permission is missing, Home shows a card with the one step that fixes it. |
| **Light and dark, English and Hindi** | Choose in Settings. |
| **Guide** | 16 animated pages explain the setup and every feature. |

<div align="center">
<img src="docs/images/countdown.webp" width="190" alt="Turning protection off waits 30 seconds" />&nbsp;
<img src="docs/images/settings.webp" width="190" alt="Settings: theme, language and limits" />&nbsp;
<img src="docs/images/light.webp" width="190" alt="Light theme" />&nbsp;
<img src="docs/images/hindi.webp" width="190" alt="The app in Hindi" />
</div>

> **Auto-swipe** scrolls for you. To a platform this can look like a robot, so test it with a spare account first.

---

## Where is what?

| I want to… | Go to |
|---|---|
| Turn everything on or off | Home → **Protection** |
| Block reels everywhere, now | Home → **Focus mode** |
| Add an app or change its mode | **Apps** |
| Hide a topic | **Keywords** |
| See how much I watched | **Stats** |
| Set limits, countdown and break | Settings → **Limits** |
| Block at fixed times | Settings → **Schedule** |
| Change the counter character | Settings → **Character** |
| Add a payment or bank app | Settings → **Payment apps** |
| Move to a new phone | Settings → **Backup and restore** |
| See the guide again | Settings → Help → **Run the setup guide** |

---

## Payment and bank apps

Many payment apps (super.money, PhonePe and others) do not open while an accessibility service is on. Your Time takes care
of this:

- **With automatic mode** (step 5 of the setup): Your Time is on only inside your chosen apps. When you leave them, it
  switches itself off, so payment apps never see it. Tested on a real phone: 28 payment app openings, 0 warnings.
- **Without it:** Your Time switches itself off when a payment app opens, and shows a **turn back on** button.

The list of payment apps is built in, and you can change it: Settings → Payment apps. Your Time only ever switches
**itself**, never another app.

---

## Privacy

- **No internet permission.** The app cannot send anything anywhere. The **Our Store** button only opens a web page in your
  browser.
- **No account, no ads, no tracking.**
- It reads only visible text (titles, captions, tab names), and only inside the apps **you** choose.
- It never reads password fields.
- Settings and stats stay on your phone.

The whole code is here, so anyone can check this.

---

## What's new in 0.7

| New | What it does for you |
|---|---|
| **Daily limit per app** | Reels stay blocked for the rest of the day after 20, 50, 100 or 200. |
| **Reacts faster** | The counter and the covers are there about a second after you open a chosen app. |
| **Comes back by itself** | If the phone stops the app in the background, it starts again on its own. |
| **Much less battery** | It no longer looks again and again which app is open. Android tells it. |
| **Safer with payment apps** | It waits longer while a payment app starts, and looks again before it switches on. |

All versions: [Releases](https://github.com/Skseton007/your-time/releases).

---

## Questions and answers

**Does it block normal videos or my messages?**
No. Only the Reels / Shorts tab, Shorts rows and the short video player. Keywords can also hide posts, if you want that.

**Can I turn it off quickly?**
Yes, after the countdown. You can make it shorter in Settings (at least 5 seconds).

**Does it use a lot of battery?**
No. In automatic mode it is off outside your chosen apps, and it does nothing while the screen is off.

**Does it need root?**
No. Automatic mode needs one command from a computer, once.

**A reel is not blocked. What can I do?**
Instagram and YouTube change their screens from time to time. Install the newest version. If it still happens, please open
an [issue](https://github.com/Skseton007/your-time/issues) with the name and version of the app.

---

## Known limits

- A payment app that you open **directly from a link inside** a chosen app can still see Your Time for a moment. Opening it
  from Home, Recents or a notification is safe.
- If you **force-stop** Your Time while a payment app is open, it comes back when you open it again or restart the phone.
- **Advanced Protection** (Android 16) allows only verified accessibility tools. While it is on, Your Time stays off and
  tells you why.

---

## For developers

Kotlin and Jetpack Compose, no server, no network. How it works inside, the project structure, how to build it and how to
add rules for an app: **[docs/DEVELOPERS.md](docs/DEVELOPERS.md)**.

```bash
git clone https://github.com/Skseton007/your-time.git
cd your-time
./gradlew assembleDebug          # Windows: gradlew.bat assembleDebug
```

Ideas, bug reports and pull requests are welcome.

---

## License

[MIT](LICENSE) © 2026 SK IBRAHIM HOSSAIN. Free to use, change and share. If Your Time gives you back some hours, pass it on.

<sub>Instagram, YouTube and the other names belong to their owners. Your Time is an independent app and has no connection to
them. The Instagram and YouTube pictures on this page are drawn examples with made-up videos; Your Time itself is the real
app.</sub>
