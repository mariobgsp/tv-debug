# tv-debug

ADB debugging notes, a read-only diagnostic script, and a curated Full-HD mosque
wallpaper pack for an Android TV. Built while debugging a **Polytron POLYTRON2K**
(MediaTek MT5867, Android 11) running the **Gathin / CleanYourTV** launcher
(`com.gathin.tvhome`).

Use this only on a TV you own or are authorized to access. ADB over the network is
a powerful debugging interface — turn it off when you are done.

## What's here

| Path | Purpose |
|---|---|
| `scripts/connect.sh` | Connect to the TV over ADB (port 5555 by default). |
| `scripts/tv-debug.sh` | Read-only health check: identity, storage, memory, Wi-Fi, CPU, processes, crash buffer, logcat, thermals, screenshot. |
| `scripts/push-wallpapers.sh` | Back up the TV's wallpaper folder, push this pack, restart Home. |
| `wallpapers/` | 30 × 1920×1080 JPGs + `captions.txt` with Indonesian captions and credits. |
| `docs/contact-sheet.jpg` | All 30 wallpapers in one preview. |
| `CREDITS.md` | Photographer, license, and source link for every image. |
| `idlix-app/` | IDLIX TV 3.0 — light local browse UI (vanilla JS, site API) plus the site player only for playback; ad suppression, continue watching, idle screen and synced subtitles. See [idlix-app/README.md](idlix-app/README.md). |
| `weather-dream/` | Cuaca TV — an Android TV screensaver with clock, Hijri date, prayer schedule, countdown and AQI, an animated weather icon, and wallpapers that rotate every 30 minutes. See [weather-dream/README.md](weather-dream/README.md). |
| `docs/tv-profile.md` | Snapshot of the current TV (POLYTRON2K): device, network, settings, launcher config, installed apps, and a checklist to recreate the same setup on a replacement TV. |

## Requirements

- Linux or macOS with `adb` (`android-tools` on Arch, `android-platform-tools` on macOS).
  Verified with ADB 1.0.41.
- `python3` for `tv-debug.sh` — it strips two MediaTek log lines that `screencap`
  writes before the PNG data.
- On the TV: Developer options → USB debugging enabled. The first connection shows
  an **Allow USB debugging?** prompt; accept it (and "Always allow from this computer").

## Quick start

```bash
./scripts/connect.sh 192.168.0.50
./scripts/tv-debug.sh 192.168.0.50
./scripts/push-wallpapers.sh 192.168.0.50
```

`192.168.0.50` is an example; use your TV's address. `:5555` is appended when the
port is omitted.

`tv-debug.sh` writes `tv-debug.log` and `tv-screen.png` in the current directory.
Those files can contain the device serial, MAC addresses, and your Wi-Fi SSID, so
they are gitignored on purpose.

## What the diagnostic checks

| Area | Details |
|---|---|
| Identity | model, brand, board, Android/SDK, build, security patch, serial (logged locally only) |
| Load / CPU | `/proc/loadavg`, D-state count, `dumpsys cpuinfo`, `top` |
| Memory | `/proc/meminfo`, zram/swap, top RSS |
| Storage | `/data`, `/cache`, headroom |
| Wi-Fi | `cmd wifi status`, RSSI, link speed, frequency, retry/loss counters, gateway and Internet ping |
| Power / UI | wakefulness, display state, resumed activity |
| Apps | third-party packages, process states, recent low-memory kills |
| Stability | crash buffer, warnings/errors, ANR/watchdog scan, thermals |
| Visual | `screencap`, with the MediaTek log prefix removed |

## Findings from this TV

Sanitized notes from the debug run. They explain why a perfectly working TV can
look "sick" in monitoring tools.

- **Load average is not CPU load.** `loadavg` was ~58 on a 4-core SoC, but ~59
  MediaTek kernel threads sit in `D` state permanently (`mtk_stall_det/*`, `[DISP]`,
  `[DMX]`, `[TSIO]`, `[VDEC_CALLBACK_T]`). The CPU was 60–90% idle. Ignore this
  metric on this platform.
- **RAM is the real constraint.** 1.38 GiB total, ~25 MB free, ~445 MB available,
  ~280 MB of zram in use, ~107 process records. The low-memory killer is working
  normally (cached apps dropped after 30–120 min). Do not stack many streaming apps
  on a 1.4 GB set.
- **No stability problem.** Crash buffer empty, no ANRs/watchdog/dropbox entries,
  CPU thermal ~55 °C.
- **Wi-Fi is healthy.** RSSI −34 dBm, 65 Mbps PHY on 2.4 GHz channel 11, zero
  retried/lost packets, 1–3 ms to the gateway. Internet RTT was ~90 ms with ~40 ms
  jitter, identical from a laptop on the same AP — that is the uplink, not the TV.
- **Firmware is old.** Android 11, build from April 2025, security patch 2025-03-01.
  No OTA package is exposed; the Cast receiver updates independently.
- **Exposed services.** ADB `:5555` (on-screen approval required; `ro.adb.secure=1`),
  Google TV remote `:6466/:6467`, Cast `:8008/:8009/:8443`, and an `NRDP` health
  endpoint on `:9080` that answers `status=ok` to every path.
- **`screencap` has a quirk.** MediaTek writes `Init wrapper sys mutex successful`
  and `open mma dev failed` before the PNG signature. The script finds the
  `\x89PNG` offset and writes a clean image.

## Wallpapers

The launcher reads images from:

```
/sdcard/Android/data/com.gathin.tvhome/files/wallpapers/
```

with one caption per file in `captions.txt`:

```
001.jpg<TAB>Name · Location · Foto: Author · License
```

This pack is 30 images — **12 Indonesian and 18 international** — all **1920×1080**,
cropped to 16:9 and saved as JPEG q88. The first 12 are Indonesian mosques; the
remaining 18 are international icons. The pack that came with the TV mixed
1600×900 files and several soft images, which is why some backgrounds looked blurry
when scaled. The new set is sharp on the TV's 1280×720 panel.

Rotation is controlled by the launcher's `config.json`:

```json
{
  "wallpaper": true,
  "wallpaper_rotation_minutes": 30,
  "wallpaper_order": "sequential",
  "wallpaper_captions": true,
  "wallpaper_dim": 48
}
```

`push-wallpapers.sh` backs up the existing `wallpapers/` directory to
`wallpapers.original-<timestamp>` before replacing it, then restarts Home. To pin
one image instead of rotating, use the launcher's on-TV settings (gear → Wallpaper)
or set `wallpaper_rotation_minutes` to `0` and keep one file.

All photos are from Wikimedia Commons under CC BY 2.0 / CC BY-SA 3.0 / CC BY-SA 4.0.
See **[CREDITS.md](CREDITS.md)** for the author, license, and source of each image.
The launcher displays those credits on screen when `wallpaper_captions` is on.

## License

The scripts and documentation are MIT (see `LICENSE`). The wallpaper images are
**not** MIT; they remain under the CC licenses listed in `CREDITS.md`.
`idlix-app/` is also MIT; the IDLIX name and logo belong to their owner.
