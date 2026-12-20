# Releasing

1. Make a private release key once (keep it and its passwords outside the repo, and back them up):
   `keytool -genkeypair -keystore release.jks -alias tag -keyalg RSA -keysize 4096 -validity 10000`
2. In the repo's Settings > Secrets and variables > Actions add: `TAG_KEYSTORE_BASE64` (`base64 -w0 release.jks`),
   `TAG_KEYSTORE_PASSWORD`, `TAG_KEY_ALIAS`, `TAG_KEY_PASSWORD`.
3. Raise `versionCode` and `versionName` in `app/build.gradle.kts`, and add a `## x.y.z` section to `CHANGELOG.md`.
   `sh tools/changelog.sh` prints the commit titles since the last tag as bullets to start from. With no section for the tag,
   the workflow builds the notes from the commit titles itself. The in-app updater compares the release tag with the
   installed `versionName`, so the tag (`v1.1.0`) and `versionName` (`1.1.0`) must match.
4. `git tag v1.0.0 && git push origin v1.0.0`. The Release workflow builds the minified, signed APK, verifies its
   signature and attaches it to a GitHub release.

Builds signed with the old committed `keystore/signing.jks` cannot be updated in place by a release signed with the new key:
anyone with those installed has to uninstall first. Remove `keystore/signing.jks` from the repo once the debug workflow no longer needs it.
