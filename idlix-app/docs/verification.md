# Verification — IDLIX TV

## 3.0.2 (2026-12-19) — "Failed to fetch" fix

Reported on the TV: the local UI loaded but every screen failed with
`TypeError: Failed to fetch`.

Root cause: the site moved its mirrors. `z3.idlixku.com` (and z1/z2)
now answer every path, `/api/...` included, with a 301 to
`z4.idlixku.com`. The 301 carries no `Access-Control-Allow-Origin`, so
the browser `fetch()` in the local UI — same-origin on z3, then
redirected cross-origin to z4 — rejects before any JSON arrives.
Main-frame navigation follows the same 301 fine; only `fetch` breaks.

On the TV's network there is a second layer: XL's DNS resolves
z1/z2/z3 to `blockpage.xlaxiata.id` (43.173.57.48), whose TLS
endpoint closes the handshake. From the TV:

```
$ ping -c1 z3.idlixku.com
PING blockpage.xlaxiata.id (43.173.57.48)
$ ping -c1 z4.idlixku.com
PING z4.idlixku.com (172.67.73.54)   # real Cloudflare, 34-45 ms
```

So on the TV the stored z3 mirror never reached Cloudflare at all.

Evidence from the laptop on the same ISP:

```
$ curl -sI https://z3.idlixku.com/api/homepage
HTTP/2 301
location: https://z4.idlixku.com/api/homepage
(no access-control-allow-origin header)

$ curl -s -o /dev/null -w '%{http_code} %{size_download}' https://z4.idlixku.com/api/homepage
200 99786

# /api/movies, /api/series, /api/search?q=loki, /api/movies/v-2026,
# /api/series/loki-2021 on z4: all 200 application/json
```

Reproduced in headless Chromium (fetch of the z3 API URL):
`FETCH-ERROR TypeError: Failed to fetch` with console line
"No 'Access-Control-Allow-Origin' header is present".

Fix in 3.0.1/3.0.2 (versionCode 5):

- `MIRRORS[0]` is now `https://z4.idlixku.com`.
- The local UI's `GET /api/...` requests are proxied in
  `shouldInterceptRequest`: the app follows redirects itself and
  returns the body as a same-origin response, so the next mirror move
  does not break browsing. Only UI-referer API GETs are proxied; the
  site player keeps calling its own API natively.
- A landed `.idlixku.com` host now also updates `uiBase`, so the saved
  mirror and the UI base cannot drift apart after a redirect.
- `ui.js` maps a network rejection to an Indonesian message instead of
  showing the browser's raw "Failed to fetch".
- `mirrorRoot()` maps the dead z1/z2/z3 hosts to `MIRRORS[0]`, so a
  stored z3 mirror from 3.0.0 cannot poison the next launch.

Build:

```
$ ./scripts/build.sh
APK: build/IDLIX-TV-3.0.2.apk (98K)
sha256: 5d3f01e65b678ea0cff5295079783c5c7d281a0d73f1eeb4dd9eab1f022e6fe1
package: name='tv.idlix.tv' versionCode='5' versionName='3.0.2'
```

TV-side result (192.168.0.104, POLYTRON2K):

- 3.0.1 installed over 3.0.0 still failed on the stored z3 mirror:
  logcat showed the proxy dying with `SSLHandshakeException:
  connection closed` to the blockpage IP, and the UI showed the new
  Indonesian error card (proving `ui.js` works).
- 3.0.2 then installed cleanly (`versionName=3.0.2`,
  `firstInstallTime` unchanged since 2026-12-06, so watch history
  survived). Home loaded with hero and Film Pilihan rows in a
  screenshot, and a cold restart reproduced it with no
  `api proxy failed` lines in logcat — the proxy to z4 now succeeds
  from the TV.

## 3.0 (2026-12-07)

Device: Polytron POLYTRON2K, Android 11, 1280×720, ADB 1.0.41, WebView
158.0.8127.92, connected at `<tv-ip>:5555`.

### Build

```
$ ./scripts/build.sh
APK: build/IDLIX-TV-3.0.0.apk
-rw-r--r-- 98K  build/IDLIX-TV-3.0.0.apk
sha256: 299d3a6987f0e4d32458b319bd33949909c0f1399890eddf66f06af13788e1b8

$ aapt2 dump badging build/IDLIX-TV-3.0.0.apk | head -1
package: name='tv.idlix.tv' versionCode='3' versionName='3.0.0'
sdkVersion:'23' targetSdkVersion:'34'
```

### Install over 2.0 (data kept)

```
$ adb install -r build/IDLIX-TV-3.0.0.apk
Success

$ adb shell dumpsys package tv.idlix.tv | grep -E 'versionCode|versionName|firstInstallTime|flags='
versionCode=3 minSdk=23 targetSdk=34
versionName=3.0.0
flags=[ HAS_CODE ALLOW_CLEAR_USER_DATA ]

$ adb shell run-as tv.idlix.tv id
run-as: package not debuggable: tv.idlix.tv
$ adb shell 'cat /proc/net/unix | grep webview_devtools_remote'
(no output)
```

`firstInstallTime` stayed at `2026-12-06 21:43:53` through the debug and release
updates, so the 2.0 `SharedPreferences` watch history survived.

### Local browse UI

The release UI is served from `https://z3.idlixku.com/__idlix_tv__/` by
`shouldInterceptRequest`; assets are the APK's `assets/ui/` files. The local page
fetches the site's JSON same-origin. On the TV:

```json
{
  "url": "https://z3.idlixku.com/__idlix_tv__/#/home",
  "inner": [961, 541],
  "visual": [961.5, 540.8],
  "dpr": 1.33125,
  "hero": { "height": 335.0 },
  "continue": { "top": 288.0, "bottom": 499.0 },
  "gridColumns": 4
}
```

The viewport meta is `width=device-width`; the old `width=1280` made the layout
viewport 1280×720 while the visual viewport was 961×541, clipping the rows and
breaking focus scrolling. Fixed in this build.

Screens:

- Home: billboard + “Lanjut Nonton” + `Film Pilihan` / Trending rows.
- Film list: `/api/movies?page=1&limit=24` → 24 cards in 6×4, pagination to
  `/api/movies?page=2` verified.
- Serial list: `/api/series?page=1&limit=24` → 24 cards, 5,221 titles.
- Detail: `/api/movies/{slug}` and `/api/series/{slug}`; series seasons load
  `/api/series/{slug}/season/{n}`. Example: Loki, 2 seasons, 6 episodes in S1.
- Search: `loki` → `851 hasil`, 20 cards, first result `Loki`; Back closes the
  IME and Down focuses the first result.
- Idle: `IdlixUI.showIdle()` → `19:40`, `Senin, 7 Desember`,
  `V (2026)`, `1:15 / 2:40:27`.

### Playback handoff

Continue card for `V (2026)` at 1:14:

```json
{
  "url": "https://z3.idlixku.com/movie/v-2026",
  "watch": true,
  "content": { "id": "movie/v-2026", "kind": "movie" },
  "videos": [{
    "src": "blob:https://z3.idlixku.com/...",
    "dur": 9627.208,
    "paused": false,
    "muted": false,
    "volume": 1,
    "t": 291
  }],
  "cues": 2774,
  "cc": "Kerugiannya masih dihitung.",
  "shield": ""
}
```

- The site's Play action was clicked automatically after hydration, the ad
  shield covered the gate, and the main video started unmuted. The programmatic
  click starts muted; `tv.js` now unmutes the main video (ad videos excluded).
- Back paused/muted the video, saved progress, and returned to the local UI. A
  Loki episode test left the history at `34.18 s`; it was still `34.18 s` 12 s
  after Back, proving the BFCache page is not playing in the background.
- One episode test (`My Wife's Gunslinger God`) made the site's own player
  navigate to `Loki S1E1`; that is the site's fallback behavior. Back still
  returned to the app and stopped the video.
- The test history was restored afterwards (only `V (2026)` at 74.5 s), so the
  TV was left with the pre-test continue state.

### Known limits

- The site gate/preroll can take 30–60 s on this TV before the main stream
  starts; the panel shows the IDLIX shield, never the ad.
- The player page still loads the site's Next.js bundle at playback time. Only
  browsing is local.
- The system TV IME handles search input; Back closes it, then Down enters the
  results.
- A site-side fallback can change the title of an unavailable episode; the
  local UI and Back behavior are unchanged.

## 2.0 (2026-12-06)

Device: Polytron POLYTRON2K, Android 11, 1280×720, ADB 1.0.41, connected at
`<tv-ip>:5555`. Test/build: 2026-12-06.

### 1. Old app removed, new app installed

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

### 2. Build artifact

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

### 3. Playback, ad suppression, subtitles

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

### 4. Continue watching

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

### 5. Idle screen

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

### 6. Remote/navigation checks

- Focus starts on the hero “Tonton” button on the home page.
- `Down` → “Lanjut Nonton” card → `Down` → first row card; `Up` returns to the
  continue card.
- `OK` on a card opens the details page and focus moves to the play circle.
- `Back` closes the player, hides the idle screen, or goes back to the previous
  page, in that order.
- `CH+`/`CH-` and `PageUp`/`PageDown` are consumed only while the player is
  active and adjust subtitle offset.
- The header tucks away after scrolling and returns when focus enters the nav.

### Known limits

- The TV’s own launcher screensaver can still take over after the system idle
  timeout; the app’s idle screen appears first while the app is in front.
- The pre-roll is hidden immediately but the site’s AdinPlay handshake can take
  ~30 s before the main stream starts. The panel shows a clean IDLIX loading
  shield during that time, never the ad.
- A/V sync is measured against the media clock and the VTT cue times; the
  hardware audio path itself was not captured/recorded in this test.
