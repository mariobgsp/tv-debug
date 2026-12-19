# IDLIX TV 3.0

A light Android TV client for IDLIX. **Browsing no longer renders the site's
Next.js app**: a local vanilla-JS UI reads the site's own JSON API, and the real
site page is opened only for playback, where its gate, preroll and Shaka player
already work.

Built for a Polytron POLYTRON2K (MediaTek MT5867, Android 11, 1280×720, 1.4 GB
RAM), but it runs on any Android TV with a modern WebView.

| | |
|---|---|
| Package | `tv.idlix.tv` |
| Version | 3.0.2 (versionCode 5) |
| APK | `build/IDLIX-TV-3.0.2.apk` (~98 KB) |
| Min / target | API 23 / API 34 |
| Built with | JDK 17, Android SDK 34, `aapt2` + `d8` + `apksigner` (no Gradle/AndroidX) |
| Runtime | Java 8 + one WebView; local UI is plain HTML/CSS/JS (no framework) |

## Why 3.0

2.0 loaded the full IDLIX site in the WebView and injected a TV shell over it.
On this TV that means the site's Next.js runtime, ~1.3 MB of JavaScript, ~485 KB
of CSS, React re-renders and the site's DOM on every screen — before the app's
own focus code. The D-pad felt stiff even when the player itself was fine.

3.0 splits the job:

- **Browse locally.** Home, Film, Serial, search, movie/series detail and
  episode lists are rendered from the site's `/api` (currently
  `z4.idlixku.com/api`) by a small local UI. No
  React, no Next.js, no ad DOM, no web fonts.
- **Play on the site.** Pressing Play navigates the same WebView to the real
  `/movie/...` or `/series/.../episode/...` page. The site's Turnstile gate,
  7-second preroll, ad handshake and Shaka player stay exactly as the site
  implements them; the app only injects the existing ad shield, watch layout,
  subtitle renderer and watch-progress bridge.
- **Return locally.** Back from the player pauses/mutes the site video, pops
  past the site page and returns to the local UI. The site page cannot keep
  playing audio from the WebView back/forward cache.

The local UI is served under the site origin
(`https://z4.idlixku.com/__idlix_tv__/`) by `shouldInterceptRequest`, so
`fetch('/api/...')` is same-origin with the WebView's cookies and user agent.
The UI's `/api` calls are then proxied in `shouldInterceptRequest`: the
mirrors answer with a 301 to the current host (z3 → z4) and that redirect
carries no CORS headers, which made `fetch()` reject with
“TypeError: Failed to fetch”. The proxy follows redirects natively and
returns the body as a same-origin response, so the next host move does
not break browsing again.

```
local UI (assets/ui) ── fetch /api ──> proxy ──> z4.idlixku.com/api
        │
        └─ Play ─> site page in the same WebView
                     └─ injected tv.css/tv.js: shield, watch layout,
                        subtitles, progress, idle, ad suppression
```

## Screenshots

| Home | Continue watching |
|---|---|
| ![Home](docs/screenshots/home.jpg) | ![Continue](docs/screenshots/continue-watching.jpg) |

| Series detail + episodes | Search |
|---|---|
| ![Detail](docs/screenshots/detail-play.jpg) | ![Search](docs/screenshots/search.jpg) |

| Site player + custom subtitles | Idle screen |
|---|---|
| ![Player](docs/screenshots/player-subtitles.jpg) | ![Idle](docs/screenshots/idle-screen.jpg) |

| Player gate replaced by the IDLIX shield |
|---|
| ![Ad shield](docs/screenshots/ad-shield.jpg) |

## What it does

- **Local home.** Featured billboard, “Lanjut Nonton” row from local history,
  then the curated rows from `/api/homepage`. Cards, titles, ratings, quality,
  season counts, episode stills.
- **Film / Serial lists.** `/api/movies?page=N` and `/api/series?page=N`, 24
  per page, pagination, and the same focus model.
- **Search.** `/api/search?q=...`, 4-column result grid. The TV keyboard opens
  on the search view; Back closes it, Down moves into the results.
- **Detail.** Movie/series hero, metadata, overview, Play. Series detail loads
  seasons and episode stills from `/api/series/{slug}/season/{n}`, resumes the
  last watched season, and plays any episode directly.
- **Playback handoff.** The local UI sets a native “pending play” flag, opens
  the site page and the injected `tv.js` clicks the site's Play action once the
  page has hydrated. Because a programmatic click starts the film muted, the
  app unmutes the main video after it starts (never the ad).
- **Back from playback.** One Back press pauses and mutes every video, saves
  progress, and returns to the last local-UI page (not the site's detail page).
- **No ads on screen.** The existing `tv.css`/`tv.js` still hides sponsor cards,
  the sponsor player titlebar, popunders, ad iframes and analytics; pre-roll
  video is muted/skipped and covered by the IDLIX loading shield. The
  AdinPlay/asia9sports handshake is deliberately not blocked (blocking it
  stalls the main film).
- **Subtitles with zero built-in delay.** The site's VTT is fetched, parsed and
  drawn at `video.currentTime + offset` on the next video frame. `CH+`/`CH-`,
  `PageUp`/`PageDown`, the red/green keys or `[`/`]` nudge the offset by 250 ms;
  the value is persisted per movie/episode.
- **Continue watching.** Watch history stays in `SharedPreferences` (the same
  store as 2.0, so an update keeps it). Movies and episodes are grouped by
  series; playback resumes automatically with a “Melanjutkan dari …” toast.
- **Idle screen.** After 3 minutes without input, a local ambient screen shows
  the clock, Indonesian date, last unfinished title and progress. Any key
  returns to the UI.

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
# Update 2.0 or an earlier 3.0 build; watch history is kept:
./scripts/install.sh 192.168.0.50

# First install replacing a differently signed app:
./scripts/install.sh --fresh 192.168.0.50
```

The port is optional; `:5555` is appended. The TV must have ADB debugging on and
the “Allow USB debugging?” prompt accepted.

## Remote controls

| Key | Action |
|---|---|
| D-pad | Move focus between nav, hero, rows, grids and episodes |
| OK / Enter | Open the focused item; play/pause inside the player |
| Back (local UI) | Close search keyboard / previous page / exit |
| Back (player) | Pause, mute, save progress and return to the local UI |
| Left / Right (player) | Seek ±10 s inside the player |
| Up / Down (player) | Show player controls, then move between them |
| `CH+` / `CH-` or `PageUp` / `PageDown` | Subtitle offset −/+ 250 ms |
| Red / Green colour keys | Subtitle offset −/+ 250 ms |
| `[` / `]` (keyboard) | Subtitle offset −/+ 250 ms |

The site's own subtitle menu (`CC` inside the player) still selects the language
and turns subtitles on/off; the custom renderer obeys that state.

## Layout

```
idlix-app/
├── app/
│   ├── AndroidManifest.xml
│   ├── assets/
│   │   ├── tv.css              # site player shell: shield, watch layout, CC, idle
│   │   ├── tv.js               # site player: ads, progress, idle, subtitles, focus
│   │   └── ui/                 # 3.0 local browse UI (served under the site origin)
│   │       ├── index.html
│   │       ├── ui.css
│   │       └── ui.js
│   ├── res/                    # banner, icons, theme, network config
│   └── src/tv/idlix/tv/
│       ├── MainActivity.java   # WebView, local-UI interception, handoff, back
│       ├── NativeBridge.java   # history, pending play, UI ready/back callbacks
│       ├── ProgressStore.java  # watch history + subtitle offsets
│       └── Network.java
├── scripts/                    # bootstrap, build, install
├── docs/                       # screenshots + verification
└── build/                      # generated, gitignored
```

## Notes

- This app is a client for a third-party streaming site; it does not host or
  bundle any content. Use it only on a TV you own and for content you are
  authorized to watch.
- The site's player page still loads the site's Next.js bundle at playback
  time. That is intentional: the gate and player are the site's, and the load is
  covered by the native splash / IDLIX shield. Browsing never loads it.
- The IDLIX name and logo belong to their owner. The code in this folder is
  covered by the repository’s MIT license.
- `docs/verification.md` contains the actual build/install/adb outputs used to
  verify 3.0 on the TV.

## Known limits

- The site's preroll/gate can take 30–60 s before the main stream starts on this
  TV; the panel shows the clean IDLIX shield during that time, never the ad.
- An unavailable episode can make the site's player fall back/redirect to a
  different title (observed once); that is the site's behavior, not the local
  UI's. Back always returns to the app.
- Search uses the system TV keyboard. Back closes the keyboard; Down then moves
  into the results.
- The TV's own launcher screensaver can still take over after the system idle
  timeout; the app's idle screen appears first while the app is in front.
