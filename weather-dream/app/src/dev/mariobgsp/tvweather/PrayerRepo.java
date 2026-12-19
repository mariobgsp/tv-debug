package dev.mariobgsp.tvweather;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

final class PrayerRepo {
    interface Callback {
        void onPrayer(PrayerData data);
    }

    private static final String TAG = "PrayerRepo";
    private static final Object LOCK = new Object();
    private static boolean loading = false;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private PrayerRepo() {
    }

    static void loadCached(Context context, Callback callback) {
        PrayerData d = Prefs.readPrayer(context);
        if (d != null && d.available && d.isToday()) callback.onPrayer(d);
    }

    static void load(Context context, double lat, double lon, Callback callback) {
        final Context app = context.getApplicationContext();
        PrayerData cached = Prefs.readPrayer(app);
        if (cached != null && cached.available && cached.isToday()
                && Math.abs(cached.lat - lat) < 0.02d && Math.abs(cached.lon - lon) < 0.02d) {
            callback.onPrayer(cached);
            return;
        }

        synchronized (LOCK) {
            if (loading) return;
            loading = true;
        }

        final double flat = lat;
        final double flon = lon;
        new Thread(new Runnable() {
            @Override
            public void run() {
                PrayerData fresh = null;
                try {
                    fresh = fetch(flat, flon);
                } catch (Throwable t) {
                    Log.w(TAG, "fetch gagal: " + t);
                }
                synchronized (LOCK) {
                    loading = false;
                }
                if (fresh != null) {
                    Prefs.savePrayer(app, fresh);
                    final PrayerData out = fresh;
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            callback.onPrayer(out);
                        }
                    });
                }
            }
        }, "salat-fetch").start();
    }

    private static PrayerData fetch(double lat, double lon) throws Exception {
        Calendar now = Calendar.getInstance();
        SimpleDateFormat apiDate = new SimpleDateFormat("dd-MM-yyyy", Locale.US);
        SimpleDateFormat keyDate = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        String timezone = TimeZone.getDefault().getID();

        JSONObject root = Http.get(url(lat, lon, apiDate.format(now.getTime()), timezone));
        JSONObject data = root.getJSONObject("data");
        JSONObject timings = data.getJSONObject("timings");

        PrayerData d = new PrayerData();
        d.fajr = time(timings, "Fajr");
        d.sunrise = time(timings, "Sunrise");
        d.dhuhr = time(timings, "Dhuhr");
        d.asr = time(timings, "Asr");
        d.maghrib = time(timings, "Maghrib");
        d.isha = time(timings, "Isha");

        JSONObject hijri = data.getJSONObject("date").getJSONObject("hijri");
        String month = hijri.getJSONObject("month").optString("en", "");
        d.hijri = hijri.optString("day", "") + " " + month + " " + hijri.optString("year", "") + " H";
        d.dayKey = keyDate.format(now.getTime());

        Calendar tomorrow = (Calendar) now.clone();
        tomorrow.add(Calendar.DAY_OF_YEAR, 1);
        JSONObject tomorrowRoot = Http.get(url(lat, lon, apiDate.format(tomorrow.getTime()), timezone));
        d.tomorrowFajr = time(tomorrowRoot.getJSONObject("data").getJSONObject("timings"), "Fajr");

        d.lat = lat;
        d.lon = lon;
        d.fetchedAt = System.currentTimeMillis();
        d.available = !d.fajr.isEmpty() && !d.dhuhr.isEmpty() && !d.isha.isEmpty()
                && !d.tomorrowFajr.isEmpty();
        return d;
    }

    private static String time(JSONObject timings, String key) {
        String value = timings.optString(key, "").trim();
        int space = value.indexOf(' ');
        if (space > 0) value = value.substring(0, space);
        return value;
    }

    private static String url(double lat, double lon, String date, String timezone) {
        return String.format(Locale.US,
                "https://api.aladhan.com/v1/timings/%s?latitude=%.6f&longitude=%.6f"
                        + "&method=20&school=0&timezonestring=%s",
                date, lat, lon, timezone);
    }
}
