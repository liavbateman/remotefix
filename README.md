<p align="center"><img src="docs/icon.svg" width="128" alt="RemoteFix icon"></p>
<h1 align="center">RemoteFix</h1>
<p align="center"><img src="docs/banner.svg" width="480" alt="RemoteFix banner on the Android TV home screen"></p>

A small Android TV app that blocks or remaps buttons on the remote, with no limit on how many. It was built for the TiVo Stream 4K, because the popular remapping app only lets free users change two buttons.

## What it does
- **Learn a button:** open RemoteFix and press any button on the remote.
- **Pick what it does:** leave it alone, block it, or make it open another app.
- **The Netflix button:** TiVo's firmware handles it before any app can see it. RemoteFix catches the system's "start Netflix" event and opens the app you chose instead, in about a quarter of a second.
- **Can't lock you out:** navigation keys (D-pad, OK, Back, Home) can never be blocked.
- The UI comes in 8 languages: English, Hebrew, Spanish, Polish, Russian, Swedish, French and Greek.

## How it works
- `KeyService` is an accessibility service, so it sees every key press before other apps do.
- Rules are stored per key code (`block`, or `app:<package>`).
- The settings screen is an HTML page in a WebView with a small Java bridge. On a PC the same page runs with `assets/mock.js`, which fakes the TV, so the UI can be designed in a browser.
- D-pad navigation is done in JavaScript, and only the changed parts re-render, so focus never jumps.

## Build and install
No Gradle: `remotefix/build.sh` runs aapt2 → javac → d8 → zipalign → apksigner. You need JDK 17 and Android SDK platform 34 with build-tools 34.0.0. Edit the paths at the top of the script first.

1. Turn on USB debugging on the TV (Settings → Device Preferences → About → click "Build" 7 times).
2. Connect with `adb connect <tv-ip>:5555`, then run `adb install -r remotefix/build/RemoteFix.apk`.
3. Turn on the service under Settings → Device Preferences → Accessibility → RemoteFix.
4. For the Netflix button only: `adb shell pm grant com.liav.remotefix android.permission.READ_LOGS`.

Built with AI-assisted development ("vibe coding") by [Liav Bateman](https://liavbateman.com).
