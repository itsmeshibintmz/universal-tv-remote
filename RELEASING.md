# Publishing an Android update

Use JDK 21, Android SDK 37 with Build Tools 36.0.0, Git and the GitHub CLI. Set JAVA_HOME and ANDROID_HOME and authenticate gh as a repository maintainer.

Keep the original release.p12 and password files in ~/.android/universal-tv-remote or set REMOTE_KEYS to a private directory containing them. Back them up securely. A different key cannot update existing installations.

1. Raise versionName and versionCode in build.gradle.kts.
2. Write releases/vX.Y.Z.md with a short title on line one and friendly installation and change notes below it.
3. Run `./scripts/release.sh` to test, build, sign and verify. Install the APK from build/distribution over the last version and check pairing, reconnect and controls on a TV.
4. Commit and push main. Run `./scripts/release.sh --publish` from a clean checkout. This creates a GitHub release at the pushed commit with the APK and SHA256SUMS.

Keep the APK filename stable for the README download link. The reference video, signing credentials and build outputs stay out of Git.

## Protocol references

The local client uses Android TV Remote v2. Wire field numbers and behaviour were checked against [androidtvremote2](https://github.com/tronikos/androidtvremote2) and its Polo and remote message definitions. This is an independent app. TV service updates may affect compatibility.
