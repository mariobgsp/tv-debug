# TV profile — Polytron POLYTRON2K

A snapshot of the current TV so the same setup can be recreated on a
replacement TV. Verified on the TV itself over ADB on 2026-12-19.
Commands and paths below are the ones that were used; re-run them on
the new TV instead of trusting this file blindly.

Deliberately not in this file: device serial, MAC addresses, Wi-Fi
SSID. `tv-debug.log` and `tv-screen.png` contain those, which is why
both are gitignored. Keep them local.

## Device

| Item | Value at snapshot |
|---|---|
| Model | POLYTRON2K (brand POLYTRON, device codename `hirano`) |
| SoC | MediaTek MT5867 (Android TV platform `emeishan_POLYTRON_2K`) |
| Android | 11 (SDK 30) |
| Build | `RTM9.241015.213`, built 2025-04-09 |
| Security patch | 2025-03-01 |
| Display | 1280×720 physical, density 213 |
| RAM | 1,442,964 kB total (~1.38 GiB); ~432 MB available at snapshot |
| Storage | `/data` 4.0 GB total, ~1.2 GB free, 69% used at snapshot |
| Locale / timezone | `id-ID` / `Asia/Jakarta` |
| Input method | Google LatinIME (`com.google.android.inputmethod.latin`) |

RAM and storage are the real limits on this TV. Do not stack several
streaming apps; cached apps being dropped after 30–120 minutes is the
low-memory killer working normally.

## Network and ADB

- Home Wi-Fi, 2.4 GHz (2462 MHz), link speed 65 Mbps, RSSI about
  −29 dBm at snapshot. Healthy; no retry/loss counters of note.
- TV address on the home LAN at snapshot: `192.168.0.104` (DHCP, may
  change — set a DHCP reservation for the new TV). ADB port 5555.
- Network debugging is on: `adb_enabled=1`. Connect with:

```bash
./scripts/connect.sh <tv-ip>
adb devices -l   # expect POLYTRON2K
```

- Baseline health check (read-only, writes a local gitignored log and
  screenshot):

```bash
./scripts/tv-debug.sh <tv-ip>
```

## Settings to replicate

Verified with `adb shell settings get` at snapshot:

| Setting | Value | Why |
|---|---|---|
| `secure screensaver_enabled` | `1` | system screensaver path on |
| `secure screensaver_components` | `dev.mariobgsp.tvweather/.WeatherDreamService` | Cuaca TV is the screensaver |
| `system screen_off_timeout` | `300000` | screensaver/display idle after 5 minutes |
| `global stay_on_while_plugged_in` | `0` | idle still happens while plugged in |
| `global adb_enabled` | `1` | network debugging on |
| `system user_rotation` / `accelerometer_rotation` | `0` / `1` | landscape TV, rotation sensor allowed |
| `global wifi_sleep_policy` | `2` | Wi-Fi does not sleep for power saving |

Do not set most of these by hand. `weather-dream/scripts/install.sh`
sets the screensaver ones (and Gathin's idle clock to 1440) and can
restore the previous values with `--restore`. Use the table above only
to verify:

```bash
adb shell settings get secure screensaver_components
adb shell settings get system screen_off_timeout
```

## Home launcher: Gathin (CleanYourTV)

- Default home app: `com.gathin.tvhome/.MainActivity`, version 2.7.
  Verify with:

```bash
adb shell cmd package resolve-activity --brief \
  -a android.intent.action.MAIN -c android.intent.category.HOME
```

- Launcher config lives at
  `/sdcard/Android/data/com.gathin.tvhome/files/config.json`.
  The full snapshot is in the appendix. The values that matter:
  wallpaper rotation 30 minutes sequential with captions, dim 48,
  6 columns, dock apps (Netflix, YouTube TV, Prime Video, Vidio,
  YouTube Music, Play Store), and `home_idle_clock_minutes: 1440`
  so the launcher idle clock does not cover the Cuaca TV screensaver.
- Wallpapers: 30 JPGs (`001.jpg`–`030.jpg`) plus `captions.txt` in
  `/sdcard/Android/data/com.gathin.tvhome/files/wallpapers/`.
  Push the pack from this repo with:

```bash
./scripts/push-wallpapers.sh <tv-ip>
```

  The script backs up the TV's existing wallpaper folder first.
  Pack and credits: `wallpapers/`, `CREDITS.md`, `docs/contact-sheet.jpg`.

## Apps at snapshot

Third-party packages on the TV (`adb shell pm list packages -3`):

| Package | Version | First installed | Role |
|---|---|---|---|
| `tv.idlix.tv` | 3.0.2 (versionCode 5) | 2026-12-06 | IDLIX TV, see below |
| `dev.mariobgsp.tvweather` | 1.0.0 | 2026-12-10 | Cuaca TV screensaver |
| `com.gathin.tvhome` | 2.7 | 2026-10-25 | Home launcher |
| `com.tencent.qqlivei18n` | 3.2.9.59271 | 2026-01-13 | WeTV |
| `com.vidio.android.tv` | 2612.1.7 | 2026-01-13 | Vidio |
| `in.startv.hotstar.dplus.tv` | 26.06.22.3 | 2026-01-13 | Disney+ Hotstar TV |
| `com.stremio.one` | 1.14.1 | 2026-08-14 | Stremio |

Store app versions will drift; reinstall the ones still wanted and
note the new dates. The two apps built from this repo are the ones
that need local care (next two sections).

## Screensaver: Cuaca TV (`weather-dream/`)

Build and install with its own scripts; see
[weather-dream/README.md](../weather-dream/README.md) for behaviour,
data sources, location handling and preview commands:

```bash
cd weather-dream
./scripts/build.sh
./scripts/install.sh <tv-ip>
```

The installer installs the APK, grants location, activates
`WeatherDreamService` as the screensaver, sets the settings in the
table above, and copies the wallpaper pack into
`/sdcard/Android/data/dev.mariobgsp.tvweather/files/wallpapers/`.

## IDLIX TV (`idlix-app/`)

- Package `tv.idlix.tv`, currently 3.0.2. Build and install:

```bash
cd idlix-app
./scripts/build.sh
./scripts/install.sh <tv-ip>
```

- Keep the signing key `.keystore/idlix-tv.jks`. Android only accepts
  updates signed with the same key; losing it means a fresh install
  and lost watch history. `adb install -r` over the old version
  keeps `SharedPreferences` history (firstInstallTime stayed
  2026-12-06 across 3.0.0 → 3.0.2 updates).
- Toolchain (JDK 17 + Android SDK 34) is shared with Cuaca TV under
  `~/.cache/idlix-tv-toolchain`; bootstrap with
  `idlix-app/scripts/bootstrap-toolchain.sh` when missing.
- Current site mirror is `z4.idlixku.com`. The old `z1`–`z3` hosts are
  dead two ways: they 301 to z4 without CORS headers, and XL's DNS on
  the TV network resolves them to a blockpage IP. App 3.0.2 maps
  stored old mirrors to z4 at startup and proxies the UI's `/api`
  calls following redirects. If browsing breaks again, check from the
  TV shell first (`ping z4.idlixku.com` should show a real Cloudflare
  address, not `blockpage.xlaxiata.id`), then update `MIRRORS[0]` in
  `MainActivity.java`. Detail: [idlix-app/docs/verification.md](../idlix-app/docs/verification.md).
- Measured on this TV (2026-12-19, home screen): cold start ~1 s to
  activity, PSS ~81 MiB app + ~64 MiB WebView renderer (~10% of RAM),
  idle CPU 0%. Playback (site player page) is heavier than browsing;
  it was not part of that measurement.

## Known quirks — do not chase these

- Load average sits around 60. That is ~59 MediaTek kernel threads
  permanently in D state on this SoC, not CPU load. CPU is mostly idle.
- `screencap` writes MediaTek log lines before the PNG signature.
  `tv-debug.sh` finds the PNG offset and writes a clean image.
- Firmware is old (Android 11, April 2025 build, patch 2025-03-01) and
  no OTA package is exposed. Expect no system updates.
- Blocked domains may look reachable by ping while TLS closes
  immediately — that is the ISP blockpage answering, not the origin.
  Compare `ping` output from the TV against DNS from a laptop.

## Recreate on a new TV

1. If the model differs, run `./scripts/tv-debug.sh <tv-ip>` first and
   diff against the table above (display, RAM, Android, storage).
2. Join the home Wi-Fi. Set locale `id-ID` and timezone
   `Asia/Jakarta`. Reserve the TV's DHCP lease so its IP stays put.
3. Enable developer options and network debugging. Connect with
   `./scripts/connect.sh <tv-ip>` and accept the prompt on the TV.
4. Run `./scripts/tv-debug.sh <tv-ip>` for a baseline snapshot.
5. Make Gathin the home app, restore `config.json` from the appendix,
   then `./scripts/push-wallpapers.sh <tv-ip>`.
6. Build IDLIX TV (bootstrap the toolchain first if needed) and run
   `idlix-app/scripts/install.sh <tv-ip>`. Open it and confirm the
   home rows load; play a few seconds of one title to check the
   player handoff.
7. Run `weather-dream/scripts/install.sh <tv-ip>`, grant location,
   and open the preview once to confirm clock, prayer times and
   weather render.
8. Reinstall wanted store apps (WeTV, Vidio, Disney+ Hotstar TV,
   Stremio). Check `/data` headroom before adding more.
9. Verify the settings table above, wait for the 5-minute idle to
   confirm the screensaver replaces the launcher idle clock, and
   confirm wallpaper rotation after 30 minutes.
10. Decide on ADB deliberately: this TV currently leaves
    `adb_enabled=1`. Turn network debugging off when done if the new
    TV does not need it.

## Appendix: Gathin `config.json` snapshot

`/sdcard/Android/data/com.gathin.tvhome/files/config.json` on
2026-12-19:

```json
{
 "dock_apps": [
  "com.netflix.ninja",
  "com.google.android.youtube.tv",
  "com.amazon.amazonvideo.livingroom",
  "com.vidio.android.tv",
  "com.google.android.youtube.tvmusic",
  "com.android.vending"
 ],
 "columns": 6,
 "rows_below_dock": 1,
 "background_color": "#05070C",
 "wallpaper": true,
 "wallpaper_rotation_minutes": 30,
 "wallpaper_order": "sequential",
 "wallpaper_captions": true,
 "cinematic_home": false,
 "dock_title": false,
 "dock_glass": true,
 "dock_opacity": 55,
 "dock_even_padding": true,
 "icon_only_buttons": true,
 "icon_only_inputs": true,
 "ambient_glow": false,
 "app_glow": false,
 "fade_rows": true,
 "focus_overshoot": false,
 "advanced_effects": true,
 "hidden_apps": [
  "com.mediatek.wwtv.tvcenter",
  "com.mediatek.wwtv.mediaplayer",
  "com.cvte.overlay.MMP",
  "com.android.tv.settings",
  "com.gathin.tvhome"
 ],
 "home_idle_clock_minutes": 1440,
 "wallpaper_dim": 48
}
```
