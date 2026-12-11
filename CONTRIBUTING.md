# Contributing to TAG

Thanks for wanting to help. TAG is a small, opinionated project, so a quick note before you start.

## Reporting a bug

Open an issue using the **Bug report** template. The most useful thing you can add is the matching entry from the in-app **Logs** screen (open it from the dashboard). It records which rule or parser looked at a notification and what it decided.

Please include:
- Your device, Android version and TAG version (Settings, About)
- Whether Shizuku is on
- The app whose notification misbehaved, and what you expected the chip to say

Don't paste anything private. Logs can contain notification text, so redact names, numbers and codes.

## Asking for an app or a feature

Open a **Feature request**. For a new app, the notification itself is what matters: a Logs entry of the real notification (redacted) usually lets a rule be written in minutes, and you can often build the rule yourself (see below).

## Adding a rule

Most apps need no code. The easiest way is to let the app write the rule for you:

1. Open **Rules** on the dashboard, pick the app, and choose a recent notification from its log entries (or type one in).
2. Tap the words you want, or describe them to the AI helper if you have turned it on. The preview shows the chip, and the test line says how many of the app's logged notifications it catches. Check that it doesn't catch ones it shouldn't.
3. Open **Fine-tune the rule** if the chip text or length needs work. Keep it short: status-bar pills have room for a handful of characters.
4. Press **Contribute this rule**. That opens a ready-filled issue on this repository with the rule and one redacted sample. Nothing is sent until you press Submit there.

A maintainer turns it into a built-in rule. If you would rather open a pull request yourself, add an entry to `app/src/main/assets/custom_rules.json` (the issue's text is already in that shape):

- `package_name`, the app's package
- `regex`, matched against the notification title and text joined by a space
- `pill_text`, with `$1`, `$2`, ... for capture groups (with no `$n`, the first group is used)
- `icon_name`, optional drawable name; leave it out for the default bolt
- `timeout_seconds`, `0` to follow the source notification
- `tile`, the dashboard toggle that owns the rule, so it switches off with it. An unknown tile name drops the rule

Test it against real notifications, and add the redacted samples you used to the pull request. Your own rules stay on your phone either way; this is only for rules everyone should get.

## Pull requests

1. Open an issue first for anything bigger than a fix, so we agree on the direction.
2. Keep each PR to one change.
3. Describe what you tested and on which Android version. TAG needs Android 16 (API 36). The build is checked in CI, but notification behaviour differs a lot between phones, so say what you ran it on.
4. Follow the existing code style and naming.

### Kotlin naming

- Prefix private backing state with an underscore (for example `_microOn`).
- Never declare two members whose names differ only by the case of their first letter. `microOn` and `MicroOn` both compile to `getMicroOn()` and fail with a platform declaration clash.

### Design

TAG has a deliberate look: straight-cut brutalist shapes, a palette system, and motion with springs. If you add UI, match the existing language and respect the Reduce motion and Haptics settings.

## Building and releasing

Open the project in a recent Android Studio and run it on an Android 16 device or emulator. Releases are built and signed by CI from a version tag; maintainers see [docs/RELEASING.md](docs/RELEASING.md).

## Licensing

By contributing you agree that your work is released under the project's [GPL-3.0](LICENSE) license.
