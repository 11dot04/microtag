# Changelog

## 2.0.0

- **System, Network and Health.** Discord's tile makes way for System (off until you turn it on), ProtonVPN's becomes Network and Strava's becomes Health, with your switches carried over. System and Network open their own screens with a switch for each thing: volume, Do Not Disturb, torch, charging, heat, alarms and timers; VPN, connection changes, live speed and data used. Network also takes other VPN apps, and Health other workout apps.
- **Sequences and ongoing rules.** A sequence turns an app's notifications, in the order they arrive, into one progress chip. An ongoing rule follows a persistent notification for as long as it stays. The Rules builder now keeps the chip in view while you work.
- **Streaks.** Its own screen, and with usage access TAG knows when today is done: in the evening one chip lists what is left, and the last two hours count down to midnight one app at a time. Tap a streak number to set it yourself. Nothing leaves the phone.
- **Stats, redone.** Rounded tiles, a promoted-rate pill and a tappable ring for By Type.
- **What's new.** A sheet after each update lists what changed.
- **Gemini Nano.** The on-device model, as a choice in AI settings. No key needed.
- **Share a card as a picture.** From any Inspect card.
- **Staying alive.** Settings shows whether TAG may run unrestricted, and opens the page to change it.

### Fixes

- Old notifications and stale OTP messages are no longer lifted again after a restart.
- Music chips only return when the song changes, and crash reports are no longer read as songs.
- Torch-in-the-dark, Do Not Disturb, and Network chips stay in sync and clear properly.
- Long Inspect labels like DEFINE and OPEN are no longer clipped.
- Smaller UI and reliability fixes across Streaks, Stats, sequences, and sheets.

## 1.1.1

- **Streak notices.** A "streak extended" notice from an app was being read as a lost streak. It now reads as the new count.
- **Wikipedia card.** A short description that starts with a lone adjective, such as "Thin, flat object", keeps its short phrase as the subtitle instead of one word.
- **Streaks list.** The app list in the Streaks sheet now fades out at the bottom instead of ending on a hard cut.
- **Rules builder.** Step 02 stays in view, dimmed, until there is a sample, so the numbering no longer skips.

## 1.1.0

- **Updates inside the app.** TAG looks once a day for a newer release and shows a banner on the main screen with an Update button. It checks the download against the release before handing it to Android. Settings > Updates turns the check off.
- **Two app icons.** The brand icon (black mark on lime) is now the default. The earlier icon, which follows your system colours and themed icons, is a choice in Settings > App icon. Some launchers drop the home-screen icon when it changes; add TAG again from the app drawer if that happens.
- **Disengage means it.** It now stops everything TAG does by itself: the events countdown, clipboard Inspect, Pin offers and OTP codes, and takes down chips already showing. Medication reminders still come through, unless you turn on Settings > Disengage silences medication. Night hours and Battery Saver still let OTP codes through.
- **Medicines.** One repeat choice (every day, certain weekdays, or every few days) instead of two that fought each other. Pills per pack and a Restocked button, also on the refill chip.
- **Rules builder.** Save and Delete float beside Back, and Back asks before discarding changes.
- **Wikipedia card.** One text colour for both passages, the same gap under the title as above it, fuller subtitles and no empty strip at the foot.

## 1.0.0

The first public release.

- Turns the notifications you care about into status-bar chips and Live Updates on Android 16: Discord calls, Strava, UPI, OTP codes, print progress, events, streaks, weather, earbuds, sound mode, the song up next, and more.
- **Rules builder:** make a chip for any app from its logged notifications, by tapping words or describing them to the optional AI helper. Material icons, live preview, and a Contribute button that opens a redacted issue.
- **Inspect:** select text anywhere for definitions, units, currency, calculations, dates, time zones, colours, UPI and bank codes, PIN codes, food, dimensions, Wikipedia and links. Optional lookups when you copy.
- **Meds, Pin, Moments, Stats and Logs.**
- One-handed layout, with the controls on your side. Disengage everything with one tap.
- Nothing leaves the phone except the lookups you trigger. No analytics, no accounts, no ads.
