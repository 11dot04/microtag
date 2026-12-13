# TAG

**Your notifications, promoted to Live Updates.**

TAG listens to the notifications your phone already receives and lifts the ones that deserve it into Android 16 Live Updates: a short, glanceable chip in the status bar and a clean card in the shade. A song changes, a call connects, a code arrives, a workout runs, and the chip shows the one thing you need to know.

<!-- Add real captures in docs/screenshots/ (dashboard.png, stats.png, settings.png, onboarding.png), then uncomment:
<p align="center">
  <img src="docs/screenshots/dashboard.png" width="23%" alt="Dashboard">
  <img src="docs/screenshots/stats.png" width="23%" alt="Interceptions stats">
  <img src="docs/screenshots/settings.png" width="23%" alt="Settings">
  <img src="docs/screenshots/onboarding.png" width="23%" alt="Onboarding">
</p>
-->

## Requirements

- **Android 16 (API 36) or newer.** Live Updates and promoted ongoing notifications don't exist on earlier versions, so TAG has nothing to promote to.
- Notification Listener access and notification permission (both are asked for during onboarding).
- [Shizuku](https://shizuku.rikka.app/) is **optional**. See below.

## What it does

Every tile on the dashboard is a toggle. Lime means on, a chevron means the tile has options of its own. The pause button beside the TAG wordmark disengages everything at once.

### Live chips

| Feature | What the chip shows |
| --- | --- |
| **Discord calls** | Voice state: On VC, Muted, Deafened, Connecting (off by default, since Discord now posts its own call card) |
| **Strava workouts** | Pace, time or distance, your choice, with Pause/Stop actions on the card |
| **ProtonVPN sessions** | The country you're connected to |
| **Weather** | The current temperature, refreshed at an interval you choose |
| **Streaks** | Your current streak from learning and self-improvement apps (will be improved in later versions) |
| **Bluetooth devices** | The device that just connected |
| **Song Up Next** | The song that is playing now |
| **Ambient Music Mod** | The song your phone just recognised |
| **Events** | A countdown to your next calendar event |
| **Sound mode** | Ring, vibrate or silent, as you flip the switch |
| **Downloads / Uploads** | Progress as a percentage |
| **Print in progress** | The job's progress |
| **UPI credit** | Money received, at a glance |
| **OTP / 2FA** | The code itself. Tap the chip to copy it |
| **Pin** | Any short code or string you want kept up in the status bar |
| **Clipboard context** | Useful details about what you just copied (needs Shizuku) |

### Android 17 extras

On Android 17, TAG uses the platform's newer notification styles where they help. Cards for Strava workouts and ProtonVPN sessions use the new **MetricStyle**, which shows up to three values (time, distance and pace; server and speeds) side by side, and statuses such as muted, paused or connected get Android's semantic colours. On Android 16 these are skipped and you get the ordinary card.

### Your own rules

If an app isn't covered, build a rule for it in the app (**Rules** on the dashboard); no code, no files. Pick the app, pick one of its recent notifications from the log, and either tap the words you want or describe them to the optional AI helper. TAG writes the pattern, shows a live preview of the chip, and tells you how many of that app's logged notifications it would catch. **Fine-tune the rule** exposes the pattern, the chip text (`$1`, `$2`… are the bracketed parts), which part of the notification to read, how long the chip stays, and its icon (the app's own, TAG's bolt, or any Material icon). Rules are saved on the phone and work immediately.

Think a rule would help others? **Contribute this rule** opens a ready-filled issue on this repository, with the sample redacted first and nothing sent until you press Submit.

### Inspect

Select text in any app, choose **Microtag** in the text toolbar, and get a helpful result: definitions, colour swatches, unit and currency conversions, in-line arithmetic, and timespans. When a selection could be two things, **When it could be two things** decides which answer wins.

Two optional switches look up a word or a name as soon as you **copy** it: a dictionary definition, or a Wikipedia summary. They are off until you turn them on.

Inspect is a side feature rather than a Live Update, so selecting text is always on.

### Meds, Moments and Stats

- **Meds** remind you of a dose with a chip and Taken, Snooze and Skip buttons, and warn you when about five days of pills are left. They ignore quiet hours, and nothing leaves the phone.
- **Moments** are small surprises the status bar spots on its own, such as a round number. They are collected on their own screen.
- **Stats** is the interceptions poster (below), shareable as an image.

### Logs

The Logs screen shows what TAG decided about each notification and why: promoted, ignored, or unchanged. It keeps the last 500 entries on the phone, with long digit runs masked, and is the first thing to attach to a bug report. Tap an entry to build a rule from it, or to say "not this one" to a rule that caught the wrong thing.

### Interceptions

The counter at the top of the dashboard counts every notification TAG has promoted. Tap it for the stats page: a daily curve, peak hour, best day, streak, a week-at-a-glance grid, time-of-day split, and top sources. One notification is one interception, however many times it updates.

## Shizuku (optional)

TAG works without it. With it, TAG can:

- read your **clipboard in the background** for Clipboard context,
- **stay alive** in the background so the system doesn't kill it,
- be granted the **Read sensitive notifications** permission, which is what lets TAG read OTP codes that other apps hide from listeners.

## Privacy

- Almost everything happens on your device. Rules, the log and your settings never leave it.
- The only network requests are **Wikipedia and dictionary lookups** for Inspect, the **weather** (Open-Meteo, for the Weather tile unless you use the system's), and the **Material icon** you pick in the Rules builder, which is downloaded once from Google's public icon repository.
- The **AI helper is optional and off by default**. If you turn it on with your own key, only a scrubbed copy of a notification is sent (long numbers, emails and names masked first), to the provider you chose.
- Screenshot Inspect is switched off in this version. When it returns it will use ML Kit's text and barcode models, delivered by Google Play services the first time they are used, so none of it is in the APK and images are processed on the phone.
- **No analytics. No accounts. No ads.**

### Permissions

| Permission | Why |
| --- | --- |
| Notification Listener | Reads notifications so TAG knows what to promote |
| Post notifications | Shows its chips |
| Promoted notifications | Requests the Live Update treatment on Android 16 |
| Calendar (read) | Event countdowns |
| Nearby devices | Reads the Bluetooth device's name |
| Approximate location | Optional. Weather for where you are, if you pick "auto" |
| Exact alarms | Meds reminders on time |
| Run at start-up | Picks the listener and reminders back up after a reboot |
| Foreground service | Keeps the Discord call card alive during a call |
| Screenshot detection | The Stats screen offers to share its poster when you screenshot it |
| Internet | Inspect lookups, weather, the Material icon download, and the AI helper if you turn it on |

## Install

Download the latest APK from [**Releases**](../../releases) and install it. TAG is distributed through GitHub Releases only.

On first launch, follow the two onboarding pages: grant the permissions, optionally switch on Shizuku, and step inside.

**If Notification Listener access is greyed out** (Android 13 and newer, for apps installed from outside a store): open *Settings → Apps → TAG*, tap the ⋮ menu and choose **Allow restricted settings**, then grant the listener again.

**If chips stop appearing after a while**, your phone's battery manager is probably putting TAG to sleep. On Xiaomi, Oppo, Vivo, OnePlus, Samsung and similar, set TAG's battery use to *No restrictions* and allow auto-start. [dontkillmyapp.com](https://dontkillmyapp.com) has the steps for each brand.

## Customising

**Settings** has a palette carousel, AMOLED black, appearance (system, light or dark), micrographics, reduce motion, haptics, and a replayable intro. Under Battery, TAG can pause itself overnight and while Battery Saver is on. OTP codes still come through.

### Rules, built in and your own

Your own rules (above) are stored on the phone. Rules that ship with TAG live in `app/src/main/assets/custom_rules.json`, in the same shape; see [CONTRIBUTING.md](CONTRIBUTING.md) if you want to add one for everyone.

## Roadmap

- **Screenshot Inspect, second try.** A first version (share a screenshot, outline what it can read, tap for a card) shipped in the code but is switched off: its flow is weaker than Circle to Search and it misses some clearly readable data. The code is still in `inspect/ImageInspectActivity.kt` and `inspect/ScreenshotScan.kt`, but nothing in the app reaches it. The plan is a flow closer to Circle to Search, and a better detector pass over what the OCR finds.
- **Never miss a day.** Streaks today show your number in the status bar for a little while. In future TAG will do more than display it and work to make sure you never miss a day.
- **One tile per kind of app.** The 2×2 tiles for specific apps will each cover a whole family. If Discord becomes an extensive tile for all messaging apps, then: Strava will take Google Fit and other health apps along with it, and ProtonVPN will take other popular VPN apps, with a fallback to the system VPN notification.
- **Essential Chats.** Discord now posts its own native call notifications, so TAG's Discord call interception is no longer needed. It will be swapped out for an extensive Essential Chats feature that lifts the conversations that matter to you.
- **Shareable Inspect cards.** Share an Inspect card as an image.
- **Profile screen.** A local-only screen that reminds you about your personal things, medication included, with greetings and a bit more room to customise the app. Nothing leaves the phone.
- Hybrid post-quantum APK signing for Android 17 (see `docs/RELEASING.md`).
- Hiding the original notification with Shizuku, once there is a way to do it that does not stop its updates.

## Building

1. Clone the repo and open it in a recent Android Studio.
2. Let Gradle sync.
3. Run on a device or emulator with Android 16.

Release builds are signed in CI from a tag; see [docs/RELEASING.md](docs/RELEASING.md).

## Contributing

Contributions are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md). Bug reports with a log excerpt are the most useful thing you can send.

## Credits

The full list of bundled fonts and libraries, with their licences, is in [NOTICE.md](NOTICE.md).


- [**Shizuku**](https://github.com/RikkaApps/Shizuku) by RikkaApps, for privileged access without root.
- [**Ambient Music Mod**](https://github.com/KieronQuinn/AmbientMusicMod) by Kieron Quinn, whose recognised songs TAG surfaces.
- [**ML Kit**](https://developers.google.com/ml-kit) by Google, for the screenshot scanner that is switched off for now.
- [**Material Symbols**](https://fonts.google.com/icons) by Google (Apache 2.0), the icons you can pick for a rule.
- [**Montserrat**](https://github.com/JulietaUla/Montserrat) by Julieta Ulanovsky and contributors, the app's typeface (SIL Open Font License).
- [**Monomaniac One**](https://fonts.google.com/specimen/Monomaniac+One), a display face (SIL Open Font License, see `docs/licenses`).
- Definitions from [Wiktionary](https://www.wiktionary.org/) and summaries from [Wikipedia](https://www.wikipedia.org/), under CC BY-SA, are fetched on request and shown with their source.
- [**Open-Meteo**](https://open-meteo.com/) for weather data.
- Micrographic design language inspired by the Nothing OS clock face and community micrographics packs.
- Everyone whose notifications taught the parsers their manners.

TAG is an independent project. Discord, Strava, Proton VPN, Google and other names are trademarks of their owners and are used only to describe compatibility.

## License

[GPL-3.0](LICENSE)

**Artwork.** The TAG mark and the TAG wordmark are drawn by 11dot04. The GPL covers the code; the name "TAG" / "MicroTAG", the mark and the wordmark are not licensed for use as the identity of another app. If you fork the project, please give your fork its own name and icon. Third-party fonts and assets are listed in [NOTICE.md](NOTICE.md).
