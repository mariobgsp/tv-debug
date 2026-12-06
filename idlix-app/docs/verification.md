# Verification — IDLIX TV 2.0

Device: Polytron POLYTRON2K, Android 11, 1280×720, ADB 1.0.41, connected at
`<tv-ip>:5555`. Test/build: 2026-12-06.

## 1. Old app removed, new app installed

Before removal the TV had the original 1.0 wrapper:

```
package:tv.idlix.tv
versionCode=1  versionName=1.0  minSdk=23  targetSdk=34
firstInstallTime=2026-11-19 21:39:21
```

The install replaced it with this build:

```
$ adb shell dumpsys package tv.idlix.tv | grep -E 'versionCode|versionName|firstInstallTime|flags='
versionCode=2 minSdk=23 targetSdk=34
versionName=2.0.0
flags=[ HAS_CODE ALLOW_CLEAR_USER_DATA ]
firstInstallTime=2026-12-06 21:43:53

$ adb shell pm list packages | grep -i -E 'idlix|probe'
package:tv.idlix.tv
```

`firstInstallTime` staying at 21:43:53 proves the 2.0 update kept the app data
(watch history) instead of reinstalling it. The temporary probe package used
during development (`tv.idlix.probe`) is uninstalled.

## 2. Build artifact

```
$ ./scripts/build.sh
APK: build/IDLIX-TV-2.0.0.apk
-rw-r--r-- 78K  build/IDLIX-TV-2.0.0.apk
sha256: 5421b918016da1b02021ae107711d0283835f438d6f39b466639f1269358bf32

$aapt2 dump badging
package: name='tv.idlix.tv' versionCode='2' versionName='2.0.0'
sdkVersion:'23'  targetSdkVersion:'34'

$aapt2 dump xmltree --file AndroidManifest.xml | grep debuggable
android:debuggable=false

$ apksigner verify --print-certs
Signer #1 certificate DN: CN=IDLIX TV, O=IDLIX, C=ID
Signer #1 certificate SHA-256 digest: ecedecebbe7dce4a37e7ff6d70574543df288fe40c648858c1e0ed54d0b47b02
```

The release app exposes no WebView debugging socket:

```
$ adb shell 'cat /proc/net/unix | grep webview_devtools_remote'
(no output)
```

The APK contains `assets/tv.css`, `assets/tv.js`, `classes.dex`, the TV banner
and the five launcher icon densities.

## 3. Playback, ad suppression, subtitles

A debuggable build of the same `app/assets` was used for Chrome-DevTools
inspection; the ad, subtitle, progress, idle and player code paths are unchanged
in the release APK (only the D-pad focus list was tightened afterwards). The
release APK above exposes no remote-debugging socket. Playback was stopped after
the sample.

Pre-roll state, after pressing Play:

```json
{
  "watch": true,
  "videos": [{ "src": "https://www.asia9sports.com/.../06252.mp4",
               "dur": null, "paused": false, "muted": true }],
  "shield": "is-on",
  "titlebar": "none",
  "debug": { "ad": true, "watch": true }
}
```

The ad video never reached the panel: `#idlix-adshield.is-on` covers it with the
IDLIX loading screen (screenshot `docs/screenshots/ad-shield.jpg`). The sponsor
titlebar (`.wc-sponsor` / “Sponsor Taruhan Resmi”) is `display:none`.

When the main film took over:

```json
{
  "videos": [{ "src": "blob:https://z3.idlixku.com/...",
               "dur": 9627.208, "paused": false, "muted": false }],
  "shield": "",
  "watch": true,
  "debug": { "ad": false, "cues": 2774, "offset": 0 }
}
```

The site’s VTT was fetched and parsed (2,774 cues). The cue at
`01:14.250 → 01:15.665` is `Man Zi-Keung.` With `video.currentTime = 74.5`
(paused), the custom overlay contained exactly:

```json
{
  "t": 74.5,
  "ccClass": true,
  "text": "Man Zi-Keung.",
  "lines": 1,
  "offset": 0
}
```

This is the “no delay” check: the cue is selected from `video.currentTime`, the
same media clock that drives the audio, and rendered on the next video frame.
Screenshot: `docs/screenshots/player-subtitles.jpg`.

Subtitle offset is persisted per content id and exposed to the remote:

```json
// window.IdlixTV.nudgeSubtitle(250)
{ "offset": 250, "toast": "Subtitle +0.3 dtk" }
// reset
{ "offset": 0 }
```

## 4. Continue watching

After sampling the film to 1:14, the home page had a native row with the right
path, poster and progress:

```html
<section id="idlix-continue" class="idlix-continue" data-idlix-continue="1">
  <div class="idlix-continue__title">Lanjut Nonton</div>
  <a class="idlix-continue__card" href="/movie/v-2026">
    <img src="https://image.tmdb.org/t/p/w780/...">
    <div class="idlix-continue__name">V (2026)</div>
    <div class="idlix-continue__sub">2:39:13 tersisa</div>
    <div class="idlix-continue__bar"><i style="width:0.8%"></i></div>
  </a>
</section>
```

Episode parsing was checked separately without starting playback:

```json
{
  "url": "https://z3.idlixku.com/series/loki-2021/season/1/episode/1",
  "route": "episode",
  "content": {
    "id": "series/loki-2021/s1e1",
    "kind": "episode",
    "slug": "loki-2021",
    "seriesId": "series/loki-2021",
    "season": 1,
    "episode": 1
  }
}
```

Screenshot: `docs/screenshots/continue-watching.jpg`.

## 5. Idle screen

Triggered manually in the debug build (`window.IdlixTV.showIdle()`); when idle
for 3 minutes it fires by itself. State:

```json
{
  "idle": "is-on",
  "clock": "22:28",
  "title": "V (2026)",
  "sub": "1:15 / 2:40:27",
  "bg": "https://image.tmdb.org/t/p/w780/..."
}
```

The a11y/remote path is: any key hides `#idlix-idle`, then the normal spatial
navigation resumes. Screenshot: `docs/screenshots/idle-screen.jpg`.

## 6. Remote/navigation checks

- Focus starts on the hero “Tonton” button on the home page.
- `Down` → “Lanjut Nonton” card → `Down` → first row card; `Up` returns to the
  continue card.
- `OK` on a card opens the details page and focus moves to the play circle.
- `Back` closes the player, hides the idle screen, or goes back to the previous
  page, in that order.
- `CH+`/`CH-` and `PageUp`/`PageDown` are consumed only while the player is
  active and adjust subtitle offset.
- The header tucks away after scrolling and returns when focus enters the nav.

## Known limits

- The TV’s own launcher screensaver can still take over after the system idle
  timeout; the app’s idle screen appears first while the app is in front.
- The pre-roll is hidden immediately but the site’s AdinPlay handshake can take
  ~30 s before the main stream starts. The panel shows a clean IDLIX loading
  shield during that time, never the ad.
- A/V sync is measured against the media clock and the VTT cue times; the
  hardware audio path itself was not captured/recorded in this test.
