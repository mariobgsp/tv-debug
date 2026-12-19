# Cuaca TV

Screensaver Android TV dengan jam, tanggal Hijriah, jadwal salat, hitung mundur, dan AQI. Di sisi kanan ada ikon cuaca animasi, suhu, kondisi, dan kelembapan.

![Cuaca TV](docs/screensaver.jpg)

## Yang tampil

- Jam dan tanggal.
- Tanggal Hijriah.
- Jadwal Subuh, Terbit, Dzuhur, Ashar, Maghrib, dan Isya.
- Hitung mundur ke salat berikutnya, plus bilah kemajuan.
- Lokasi dan AQI.
- Ikon cuaca, suhu, kondisi, suhu terasa, dan kelembapan.
- Wallpaper yang berganti tiap 30 menit, lengkap dengan kreditnya.

Susunan ini mengikuti screensaver Gathin sebelumnya. Jadwal salat, hitung mundur, dan bilah kemajuan tetap ada. Ikon cuaca adalah tambahan.

## Sumber data

- Cuaca dan AQI: Open-Meteo.
- Jadwal salat: Aladhan, metode 20 (Kemenag), mazhab Syafi'i.
- Lokasi: lokasi perangkat dari jaringan. Kalau tidak ada, aplikasi memakai perkiraan dari IP.
- Nama kota: Photon, lalu Nominatim, lalu Geocoder Android.

Semua data disimpan di perangkat. Tidak ada akun atau kunci API.

## Build

Butuh JDK 17 dan Android SDK 34. Skrip build memakai toolchain yang sama dengan IDLIX TV di `~/.cache/idlix-tv-toolchain`. Kalau belum ada, jalankan `idlix-app/scripts/bootstrap-toolchain.sh`.

```bash
./scripts/build.sh
```

Hasilnya ada di `build/Cuaca-TV-1.0.0.apk`.

## Pasang

```bash
./scripts/install.sh 192.168.0.50
```

Skrip ini memasang APK, memberi izin lokasi, lalu menjadikan Cuaca TV sebagai screensaver. Skrip juga menyalakan jalur screensaver sistem dan mematikan jam idle Gathin supaya layar lama tidak menutupi Cuaca TV. Alamat TV bisa memakai port, misalnya `192.168.0.50:5555`.

Opsi lain:

- `--start` langsung membuka screensaver.
- `--preview` membuka pratinjau tanpa menunggu idle.
- `--no-activate` hanya memasang APK.
- `--restore` mengembalikan screensaver sebelumnya.

Komponen screensaver sebelumnya disimpan di `.last-screensaver`. Di TV ini isinya `com.gathin.tvhome/.ClockDream`. Nilai pengaturan layar sebelum diubah disimpan di `.last-activation` dan dipakai oleh `--restore`.

## Kapan screensaver mulai

Cuaca TV memakai jalur screensaver sistem. Installer mengatur:

- `screensaver_components` ke `dev.mariobgsp.tvweather/.WeatherDreamService`.
- `screensaver_enabled` ke `1`.
- `stay_on_while_plugged_in` ke `0` supaya layar bisa idle walau TV tercolok.
- `screen_off_timeout` ke `300000`, jadi screensaver mulai setelah 5 menit.
- `home_idle_clock_minutes` Gathin ke `1440`. Ini mematikan jam idle launcher yang dulu menutupi screensaver.

Cek komponen aktif dengan:

```bash
adb shell settings get secure screensaver_components
# dev.mariobgsp.tvweather/.WeatherDreamService
```

`--restore` mengembalikan komponen, tiga pengaturan layar, dan jam idle Gathin ke nilai sebelumnya.

## Ubah lokasi

Lokasi perangkat dipakai lebih dulu. Kalau kamu ingin mengunci lokasi, buka pratinjau dengan koordinat sendiri:

```bash
adb shell am start -n dev.mariobgsp.tvweather/.PreviewActivity \
  --es lat -6.3635 --es lon 106.6856 \
  --es city "Gunung Sindur, Bogor"
```

Tekan Back untuk menutup pratinjau. Screensaver memakai lokasi baru pada fetch berikutnya.

Untuk kembali ke lokasi otomatis:

```bash
adb shell am start -n dev.mariobgsp.tvweather/.PreviewActivity --ez reset true
```

## Wallpaper

Installer menyalin paket wallpaper dari folder Gathin di TV ke folder aplikasi. Kalau folder itu tidak ada, installer memakai `../wallpapers/` dari repo. Screensaver memilih satu gambar dari paket itu dan berganti tiap 30 menit. Urutannya sesuai nama file, jadi `001.jpg` sampai `030.jpg`. Kredit di kanan bawah mengikuti nama file di `captions.txt`.

Perputaran ini berjalan sendiri tiap 30 menit. Indeksnya tidak disinkronkan dengan wallpaper home Gathin.

Folder tujuan:

```text
/sdcard/Android/data/dev.mariobgsp.tvweather/files/wallpapers/
```

Kalau kamu menambah atau mengganti gambar, taruh file baru di folder itu dan perbarui `captions.txt`. Formatnya satu baris per file:

```text
001.jpg	Masjid 99 Kubah · Makassar, Sulawesi Selatan · Foto: Volstand · CC BY-SA 4.0
```

Kalau folder `wallpapers/` kosong, aplikasi memakai satu file `wallpaper.jpg` di folder `files/`, dengan kredit dari `credit.txt`. Kalau keduanya tidak ada, aplikasi memakai wallpaper bawaan di dalam APK.

## Sudah diuji

Perangkat: Polytron POLYTRON2K, Android 11, layar 1280 × 720.

- Build dan pasang berhasil.
- `settings get secure screensaver_components` mengembalikan `dev.mariobgsp.tvweather/.WeatherDreamService`.
- `dumpsys dreams` mencatat `WeatherDreamService` sebagai dream aktif.
- Lokasi perangkat terbaca di `-6.3635, 106.6856` dan nama kota menjadi `Gunung Sindur, Bogor`.
- Jadwal salat cocok dengan tampilan sebelumnya: Subuh 04:06, Terbit 05:31, Dzuhur 11:46, Ashar 15:13, Maghrib 18:00, Isya 19:17. Hitung mundur menuju Subuh 04:07.
- Uji idle sistem dengan `stay_on_while_plugged_in=0` dan `screen_off_timeout=60000`: setelah 75 detik, `dumpsys dreams` mencatat `WeatherDreamService` dan wakefulness berubah ke `Dreaming`. Nilai akhirnya 5 menit.
- Paket wallpaper disalin ke folder aplikasi. Saat diperiksa, layar memuat `008.jpg` dengan kredit "Masjid Sumatera Barat · Padang · Foto: Undeka 11 · CC BY-SA 4.0".
- Tampilan diperiksa lewat screenshot. Tidak ada teks yang bertabrakan.

## Catatan

Launcher Gathin menampilkan kredit wallpaper di layar utama. Teks itu bertabrakan dengan baris AQI karena pengaturan `wallpaper_captions` di launcher, bukan di aplikasi ini. Kalau mau menghilangkannya, matikan `wallpaper_captions` di `config.json` launcher Gathin.

Font Manrope memakai lisensi SIL OFL; salinannya ada di `app/assets/OFL.txt`.
