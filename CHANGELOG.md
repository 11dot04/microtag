# Changelog

## Next

- **More on Network.** Weak Wi-Fi, roaming and private DNS switching off; a live speed chip while something is transferring, and mobile data used today in 500 MB steps (both off until you turn them on; data used needs usage access).
- **System and Network, tidied.** Related switches are joined into blocks. Charging is three switches (time to full, 80%, full), and Network has a Wi-Fi icon.
- **Torch from the card.** On phones whose torch has levels, step it down or up, or turn it off. Torch in the dark now also offers after you unlock.
- **More VPN apps.** Any installed VPN app that says which country it is connected to gets a chip with the country's code.
- **Stopwatches.** A clock app that posts a running chronometer gets a chip.
- **Sequences.** A new kind of rule in the Rules builder: tap an app's logged notifications in the order they arrive (placed, preparing, out for delivery, arrived) and they become one progress chip that only moves forward, with a bar split into your stages and the minutes left when the app says them. A replay shows what your logged notifications would have done before you save.
- **Streaks know when today is done.** Allow usage access from the Streaks sheet and TAG learns how long each streak app has to be open to finish a streak. In the evening, if a streak you still have has not been done, one chip says so, with a Done button for when TAG got it wrong. It only reads when the apps you picked were open, and nothing leaves the phone.
- **Streak freeze reminders.** A notice like "A streak freeze saved your streak. Practice today to keep it going" now shows as a reminder for today, not as a plain freeze.
- **Stats, redone.** The numbers sit in one block of rounded grey tiles. The promoted rate is a lime pill that springs out, and By Type is a ring of rounded segments you can tap.
- **What's new after an update.** The first time you open TAG after updating, a sheet lists what changed since the version you last had, with a button to the release page on GitHub and a tick to close it, hung from the corner beside the title.
- **No stale chips after a restart.** When Android restarts TAG, it no longer lifts notifications that were already sitting in the shade; they were handled the first time.
- **Crash reports are not songs.** A notification that just says an app crashed is no longer read as a track from Now Playing or Ambient Music Mod.
- **Even filter chips.** The All apps chip is as tall as the app chips.
- **Streaks has its own screen.** Open it from the Streaks tile. It shows the usage access switch, then a card for each app you watch: the streak, today's recorded sessions, how long it has to be open to count and how that was learned, with buttons to forget it or stop watching. Adding apps is a folded list with search.
- **Gemini Nano.** In AI settings, pick Gemini Nano to use the small model that Android keeps on some phones. It needs no key and nothing leaves the phone. Its window is short, which suits writing a rule; it only answers while TAG is open, so shortening chips in the background may not work.
- **Streaks read at-risk notices.** A reminder such as "Your 2 day streak is waiting" now counts as seeing the streak, so the Streaks screen no longer says it has seen nothing.
- **Streaks, laid out properly.** Each app's card shows the streak, the best and the done-after time as three tiles, today's sittings marked enough or short, and you can set the done-after time yourself by tapping its tile (Auto or Set by me); TAG keeps learning underneath. Times read as m:ss, and the third tile says how many days the time is based on.
- **The streak tells TAG when it ticked.** A streak notice that arrives while the app is open teaches the time from when you opened it, not the whole sitting, and an app taking its own reminder down counts as confirmation.
- **The rule builder keeps the chip in view.** The preview is pinned at the top while you work; the test is one compact list; name, icon, chip length and stays-up sit in a Look step, and the pattern, chip text and sharing are under Advanced.
- **Sequences use the same builder.** Each stage can be picked by tapping words from its logged notification (the pattern is built for you) and can have an icon of its own; the preview shows the progress chip, and Save and Delete float like in rules.
- **Ongoing rules.** A third kind of rule, from the arrow next to New rule: it follows one persistent notification (a timer, a download, a ride), only matches while it is ongoing, keeps its chip up as long as the app does and updates it as it changes (at most every five seconds).
- **New rule has an arrow.** New sequence now lives in the menu of a Material split button next to New rule.
- **Sequences are easier to read.** The stage fields are visible, and the replay lists only the notifications that move the sequence.
- **Interceptions no longer touches the numeral** on the docked stats header; it sits on two lines beside it.
- **Back-to-back sessions are one sitting.** Leaving an app and coming back within half a minute (a puzzle, then the next one) counts as the same session, not two short ones.
- **A minute is the starting guess, and the floor.** A streak counts as done after a minute open, and TAG only ever raises that: when a reminder or a used-up freeze shows a session was not enough, and from quiet days the app never complained about.
- **Music only when the song changes.** Pausing, resuming or a player re-posting its controls no longer lifts the same song again.
- **Staying alive.** Settings shows whether TAG is allowed unrestricted battery, and opens the system page to change it.
- **Smoother sheets.** The notch at the bottom of the sheets has rounded corners now.
- **OPEN on long labels.** The OPEN button on a Wikipedia disambiguation card is no longer clipped.
- **Share an Inspect card as a picture.** The share arrow on a card now sends the card as an image (kept in Pictures/TAG), with its text beside it.
- **Streaks tell you what is left.** The evening chip now lists every watched streak that is not done, including apps that never send a streak notice, with a Done button for each. The Streaks screen says how many are left, and every card has a Done today button that teaches TAG. Duolingo's "I froze your streak! ... Practice today or you'll lose your 12 day streak" is now read.
- **A floating preview.** The chip preview in the builders floats over the page and fades into black, with no caption. In sequences, tapping words sets the stage's pattern straight away. Step numbers no longer skip.
- **Lighter builders.** The preview is just the chip, with no box or caption around it. A sequence stage shows its icon as one line with Change, and the picker and its note only open when asked.
- **System, Network and Health tiles.** Discord's tile is gone, since the system already promotes its calls. ProtonVPN becomes Network and reads other VPN apps too; Strava becomes Health and takes other workout apps. Your switches carry over.
- **System and Network have their own screens.** Tap the arrow on the tile: one switch each, with its own icon. System (off until you turn it on): volume number, torch with its level, charging, Do Not Disturb, next alarm, timers, phone is hot, and an optional torch offer in the dark. Network: VPN sessions, VPN dropped, no internet, Wi-Fi sign-in and falling back to mobile data.
- **New icons** for System, Network, Health and Inspect's Food.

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
