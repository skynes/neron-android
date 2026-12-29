# Neron-Android

Neron for Android 11 and newer runs on an existing phone without replacing
the OS. Start with **Community** to build the WebView client and test the
native chat bridge without a publisher key or a Firebase project.

[Build](#build-neron-community) · [WebView API](WEB_API.md) ·
[Optional NetBird module](native/netbird/README.md) · [Security](SECURITY.md) ·
[Third-party components](THIRD_PARTY.md)

## Distributions

The standalone app uses public Android APIs, user permissions and roles.
This repository also contains the shared assistant commands, account linking
and optional NetBird worker.

NeronOS is the separate LineageOS project. It reuses the common Android
code and adds Home, a Binder interface, a system service and firmware changes.
For a firmware build use the Android revision and resource checksums pinned
by NeronOS, not an arbitrary checkout of the default branch.

This Gradle project has three distributions:

- `community` — `com.f2p.neron.community`, the default standalone client.
  No Firebase, Play Review, publisher credentials or NeronOS checkout required.
- `portable` — `com.f2p.neron`, the standalone Google Play client with Firebase
  and Play Review support. It always uses the stock Android adapter.
- `neronos` — `net.skynes.neronos`, a standalone compatibility build without
  GMS. Its system service status stays `not_connected`. Build the actual
  firmware client and its companion `net.skynes.neronos.system` in the
  NeronOS repository under `NeronOS-Source`.

## Build Neron Community

Use JDK 21, Android SDK Platform 36 and Build Tools 35.0.0. Set `ANDROID_HOME`
to your SDK directory. Node.js 22 is only needed for the bridge tests.

```sh
sh ./gradlew -PneronDistribution=community :app:testCommunityDebugUnitTest :app:assembleCommunityDebug :app:assembleCommunityRelease
python3 scripts/check-community-apk.py
node --test scripts/test-chat-bridge.mjs
```

Add `-PnavigationTests` to the Community Gradle command to include the
Robolectric screen-stack tests used by CI. No emulator is required.

In PowerShell replace `sh ./gradlew` with `.\gradlew.bat` and `python3` with
`python` (Python 3.10+). The debug APK is
`app/build/outputs/apk/community/debug/app-community-debug.apk`.
`:app:assembleCommunityRelease` produces an unsigned APK. The optional NetBird
worker is not bundled unless `-PnetbirdEmbeddedAar` is supplied.

## Network and privacy

Chat requires a server. The default `-PneronRegion=auto` can contact Statica,
Country.is, MyIP and IPWho for country detection and check service availability
on `neron.one` and `neron-ai.ru`. Those requests disclose your IP address.
Build with `-PneronRegion=global` or `-PneronRegion=ru` to skip automatic
discovery. Only the selected top-level chat origin gets the native bridge.
Camera and microphone access require Android permissions. This is not an
offline assistant. The Play variant can send an Android ID and push token
to the chat. Native NetBird registration sends a random per-install identifier
and the device model. Existing enrollments without an installation ID retain
their original Android ID so that re-registration does not create a second
device. App backups and device-to-device transfer of local app state are
disabled. Sign in again on a new phone. [Live Connect](WEB_API.md#live-connect)
is a proposal.

## Other variants

Gradle enables one distribution per invocation. Android Studio defaults to
`community`; set `neronDistribution` in your local Gradle properties and sync
to change it. For `portable`, supply your own `app/google-services.json`.

```powershell
./gradlew.bat -PneronDistribution=portable testPortableDebugUnitTest assemblePortableDebug
./gradlew.bat -PneronDistribution=neronos testNeronosDebugUnitTest assembleNeronosDebug
```

## Source status

This is a development checkout, not an official signed release. No project
license has been selected yet. Third-party notices apply only to their
respective components. Do not use the official signing identity for a fork.

If your applicable terms call for a notice, use the [License notice form](https://github.com/skynes/neron-android/issues/new?template=license-notice.yml).
Update the same issue for later changes. The form does not grant rights or impose new terms.
For vulnerabilities use [private reporting](SECURITY.md), never a public notice.
