# IDLIX TV 2.0

A clean, Netflix-style Android TV shell for the IDLIX web app. Built for a
Polytron POLYTRON2K (MediaTek MT5867, Android 11, 1280×720, 1.4 GB RAM), but it
runs on any Android TV with a modern WebView.

The old `tv.idlix.tv` 1.0 wrapper (41 KB WebView + `ads.js`) was removed from
the TV and replaced by this app (same package name, version 2.0.0, new signing
key). The old app is kept out of this folder on purpose; this is a from-scratch
implementation.

| | |
|---|---|
| Package | `tv.idlix.tv` |
| Version | 2.0.0 (versionCode 2) |
| APK | `build/IDLIX-TV-2.0.0.apk` (~80 KB) |
| Min / target | API 23 / API 34 |
| Built with | JDK 17, Android SDK 34, `aapt2` + `d8` + `apksigner` (no Gradle) |

## Screenshots

| Home | Continue watching |
|---|---|
| ![Home](docs/screenshots/home.jpg) | ![Continue](docs/screenshots/continue-watching.jpg) |

| Idle screen | Detail page |
|---|---|
| ![Idle](docs/screenshots/idle-screen.jpg) | ![Detail](docs/screenshots/detail-play.jpg) |

| Pre-roll replaced by a clean loading shield | Custom subtitles |
|---|---|
| ![Ad shield](docs/screenshots/ad-shield.jpg) | ![Subtitles](docs/screenshots/player-subtitles.jpg) |

## What it does

- **No ads on screen.** Sponsor cards, the “Sponsor Taruhan Resmi” player
  titlebar, popunders, ad iframes, chat widgets and analytics are removed by
  CSS, DOM cleanup and native request blocking. Pre-roll/mid-roll video ads are
  muted, skipped and covered by a black IDLIX loading shield, so the ad frame is
  never shown. The AdinPlay/asia9sports handshake is deliberately not blocked;
  blocking it makes the main film stall (the old app hit the same wall).
- **Netflix-TV layout.** Full-height billboard, one accent colour (`#e50914`),
  10-foot type scale, rounded cards, clean rows, focus rings, header that tucks
  away when scrolling, and a custom D-pad spatial-navigation layer so the remote
  moves between rows predictably.
- **Continue watching.** Movies and series episodes are stored locally in
  `SharedPreferences` with title, season/episode, artwork, position and
  duration. Episodes are grouped by series (latest episode wins), the row sits
  directly under the billboard, and playback resumes automatically with a
  “Melanjutkan dari …” toast.
- **Idle screen.** After 3 minutes without input (90 s while a video is paused)
  the app shows a full-screen ambient screen: rotating TMDB backdrops, IDLIX
  TELEVISION wordmark, clock, Indonesian date, and the last unfinished title
  with its progress. Any remote key returns to the app.
- **Subtitles with zero built-in delay.** The site’s VTT is fetched from the
  active subtitle request, parsed locally, and drawn at
  `video.currentTime + offset` every video frame (`requestVideoFrameCallback`,
  falling back to `requestAnimationFrame`). It does not wait for Shaka’s
  lower-frequency `timeupdate` repaint, and all CSS transitions/animations on
  subtitle elements are disabled. Default offset is 0. `CH+`/`CH-`,
  `PageUp`/`PageDown`, the red/green colour keys, or `[`/`]` on a keyboard nudge
  the offset by 250 ms; the value is persisted per movie/episode.
- **Practical TV behaviour.** Landscape lock, immersive fullscreen, keep-screen
  on while foreground, back closes the player or the idle screen, WebView
  process-crash recovery, and mirror fallback (z3 → z2 → z1 → idlixian →
  idlix.com).

## Build

```bash
cd idlix-app
./scripts/bootstrap-toolchain.sh     # JDK 17 + SDK 34 into ~/.cache/idlix-tv-toolchain
./scripts/build.sh                   # release APK
./scripts/build.sh --debug           # debuggable APK + WebView remote debugging
```

`build.sh` accepts `ANDROID_SDK_ROOT`, `ANDROID_HOME`, `JAVA_HOME` and
`TOOLCHAIN_DIR`. The signing key is created once at `.keystore/idlix-tv.jks`
(gitignored). Keep it; Android only accepts updates signed with the same key.
The default password is `idlix-tv-2026` and can be overridden with
`IDLIX_KEY_PASS`.

## Install

```bash
# First install replaces the old tv.idlix.tv (different key):
./scripts/install.sh --fresh 192.168.0.50

# Later updates keep watch history:
./scripts/install.sh 192.168.0.50
```

The port is optional; `:5555` is appended. The TV must have ADB debugging on and
the “Allow USB debugging?” prompt accepted.

## Remote controls

| Key | Action |
|---|---|
| D-pad | Move focus between nav, billboard and rows |
| OK / Enter | Activate focused item; play/pause inside the player |
| Left / Right | Seek ±10 s inside the player |
| Up / Down | Show player controls, then move between them |
| Back | Close idle screen → close player → previous page → exit |
| `CH+` / `CH-` or `PageUp` / `PageDown` | Subtitle offset −/+ 250 ms |
| Red / Green colour keys | Subtitle offset −/+ 250 ms |
| `[` / `]` (keyboard) | Subtitle offset −/+ 250 ms |

The site’s own subtitle menu (`CC` inside the player) still selects the language
and turns subtitles on/off; the custom renderer obeys that state.

## Layout

```
idlix-app/
├── app/
│   ├── AndroidManifest.xml
│   ├── assets/tv.css              # 10-foot shell, ad hiding, player, idle, CC
│   ├── assets/tv.js               # ads, progress, idle, subtitles, focus
│   ├── res/                       # banner, icons, theme, network config
│   └── src/tv/idlix/tv/
│       ├── MainActivity.java      # WebView, mirrors, ad-block, key handling
│       ├── NativeBridge.java      # JS ↔ SharedPreferences bridge
│       ├── ProgressStore.java     # watch history + subtitle offsets
│       └── Network.java
├── scripts/
│   ├── bootstrap-toolchain.sh
│   ├── build.sh
│   └── install.sh
├── docs/
│   ├── screenshots/
│   └── verification.md
└── build/                         # generated, gitignored
```

## Notes

- This app is a client for a third-party streaming site; it does not host or
  bundle any content. Use it only on a TV you own and for content you are
  authorized to watch.
- The IDLIX name and logo belong to their owner. The code in this folder is
  covered by the repository’s MIT license.
- The TV’s own launcher screensaver can still take over after the system’s own
  idle timeout; the app’s idle screen is shown first while the app is in front.
- `docs/verification.md` has the actual build/install/adb/CDP outputs used to
  verify this build.
