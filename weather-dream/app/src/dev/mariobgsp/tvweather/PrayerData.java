package dev.mariobgsp.tvweather;

import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

final class PrayerData {
    static final String[] LABELS = {"SUBUH", "TERBIT", "DZUHUR", "ASHAR", "MAGHRIB", "ISYA"};
    private static final String[] NAMES = {"SUBUH", "DZUHUR", "ASHAR", "MAGHRIB", "ISYA"};

    String fajr = "";
    String sunrise = "";
    String dhuhr = "";
    String asr = "";
    String maghrib = "";
    String isha = "";
    String tomorrowFajr = "";
    String hijri = "";
    String dayKey = "";
    double lat;
    double lon;
    long fetchedAt;
    boolean available;

    String[] times() {
        return new String[]{fajr, sunrise, dhuhr, asr, maghrib, isha};
    }

    boolean isToday() {
        return dayKey.equals(todayKey());
    }

    static String todayKey() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    Next next(long now) {
        Calendar ref = Calendar.getInstance();
        ref.setTimeInMillis(now);
        long fajrAt = at(fajr, ref);
        long dhuhrAt = at(dhuhr, ref);
        long asrAt = at(asr, ref);
        long maghribAt = at(maghrib, ref);
        long ishaAt = at(isha, ref);
        if (fajrAt < 0 || dhuhrAt < 0 || asrAt < 0 || maghribAt < 0 || ishaAt < 0) return null;

        long[] at = {fajrAt, dhuhrAt, asrAt, maghribAt, ishaAt};
        if (now < fajrAt) {
            return new Next(NAMES[0], fajrAt, ishaAt - 24L * 60L * 60L * 1000L, false);
        }
        for (int i = 0; i < at.length; i++) {
            if (now < at[i]) {
                long prev = i == 0 ? ishaAt - 24L * 60L * 60L * 1000L : at[i - 1];
                return new Next(NAMES[i], at[i], prev, false);
            }
        }
        Calendar tomorrow = (Calendar) ref.clone();
        tomorrow.add(Calendar.DAY_OF_YEAR, 1);
        long nextFajr = at(tomorrowFajr, tomorrow);
        if (nextFajr < 0) return null;
        return new Next(NAMES[0], nextFajr, ishaAt, true);
    }

    private static long at(String value, Calendar day) {
        if (value == null) return -1L;
        String time = value.trim();
        int space = time.indexOf(' ');
        if (space > 0) time = time.substring(0, space);
        String[] parts = time.split(":");
        if (parts.length < 2) return -1L;
        try {
            Calendar c = (Calendar) day.clone();
            c.set(Calendar.HOUR_OF_DAY, Integer.parseInt(parts[0].trim()));
            c.set(Calendar.MINUTE, Integer.parseInt(parts[1].trim()));
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            return c.getTimeInMillis();
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("fajr", fajr);
        o.put("sunrise", sunrise);
        o.put("dhuhr", dhuhr);
        o.put("asr", asr);
        o.put("maghrib", maghrib);
        o.put("isha", isha);
        o.put("tomorrowFajr", tomorrowFajr);
        o.put("hijri", hijri);
        o.put("day", dayKey);
        o.put("lat", lat);
        o.put("lon", lon);
        o.put("at", fetchedAt);
        o.put("available", available);
        return o;
    }

    static PrayerData fromJson(String raw) {
        if (raw == null) return null;
        try {
            JSONObject o = new JSONObject(raw);
            PrayerData d = new PrayerData();
            d.fajr = o.optString("fajr", "");
            d.sunrise = o.optString("sunrise", "");
            d.dhuhr = o.optString("dhuhr", "");
            d.asr = o.optString("asr", "");
            d.maghrib = o.optString("maghrib", "");
            d.isha = o.optString("isha", "");
            d.tomorrowFajr = o.optString("tomorrowFajr", "");
            d.hijri = o.optString("hijri", "");
            d.dayKey = o.optString("day", "");
            d.lat = o.optDouble("lat", 0d);
            d.lon = o.optDouble("lon", 0d);
            d.fetchedAt = o.optLong("at", 0L);
            d.available = o.optBoolean("available", false);
            return d;
        } catch (JSONException e) {
            return null;
        }
    }

    static final class Next {
        final String name;
        final long at;
        final long prev;
        final boolean tomorrow;

        Next(String name, long at, long prev, boolean tomorrow) {
            this.name = name;
            this.at = at;
            this.prev = prev;
            this.tomorrow = tomorrow;
        }

        String label() {
            return name + (tomorrow ? " BESOK" : "") + " \u00B7 "
                    + new SimpleDateFormat("HH:mm", Locale.US).format(new Date(at));
        }

        String countdown(long now) {
            long diff = Math.max(0L, at - now) / 1000L;
            long h = diff / 3600L;
            long m = (diff % 3600L) / 60L;
            long s = diff % 60L;
            return String.format(Locale.US, "%02d:%02d:%02d", h, m, s);
        }

        float progress(long now) {
            long span = at - prev;
            if (span <= 0L) return 0f;
            float value = (now - prev) / (float) span;
            if (value < 0f) return 0f;
            if (value > 1f) return 1f;
            return value;
        }
    }
}
