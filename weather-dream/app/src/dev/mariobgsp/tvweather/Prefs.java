package dev.mariobgsp.tvweather;

import android.content.Context;
import android.content.SharedPreferences;

final class Prefs {
    private static final String NAME = "weather";
    private static final String KEY_LAT = "lat";
    private static final String KEY_LON = "lon";
    private static final String KEY_CITY = "city";
    private static final String KEY_GEO_LAT = "geo_lat";
    private static final String KEY_GEO_LON = "geo_lon";
    private static final String KEY_GEO_CITY = "geo_city";
    private static final String KEY_GEO_AT = "geo_at";
    private static final String KEY_LABEL = "geo_label";
    private static final String KEY_LABEL_LAT = "geo_label_lat";
    private static final String KEY_LABEL_LON = "geo_label_lon";
    private static final String KEY_LABEL_REV = "geo_label_rev";
    private static final int LABEL_REV = 3;
    private static final String KEY_WEATHER = "weather";
    private static final String KEY_WEATHER_AT = "weather_at";
    private static final String KEY_PRAYER = "prayer";

    private Prefs() {
    }

    private static SharedPreferences p(Context c) {
        return c.getApplicationContext().getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    static boolean hasOverride(Context c) {
        return p(c).contains(KEY_LAT) && p(c).contains(KEY_LON);
    }

    static double overrideLat(Context c, double fallback) {
        return p(c).getFloat(KEY_LAT, (float) fallback);
    }

    static double overrideLon(Context c, double fallback) {
        return p(c).getFloat(KEY_LON, (float) fallback);
    }

    static String overrideCity(Context c) {
        return p(c).getString(KEY_CITY, "");
    }

    static void setOverride(Context c, double lat, double lon, String city) {
        p(c).edit()
                .putFloat(KEY_LAT, (float) lat)
                .putFloat(KEY_LON, (float) lon)
                .putString(KEY_CITY, city == null ? "" : city)
                .apply();
    }

    static void clearOverride(Context c) {
        p(c).edit().remove(KEY_LAT).remove(KEY_LON).remove(KEY_CITY).apply();
    }

    static void saveGeo(Context c, double lat, double lon, String city) {
        p(c).edit()
                .putFloat(KEY_GEO_LAT, (float) lat)
                .putFloat(KEY_GEO_LON, (float) lon)
                .putString(KEY_GEO_CITY, city == null ? "" : city)
                .putLong(KEY_GEO_AT, System.currentTimeMillis())
                .apply();
    }

    static double[] readGeo(Context c) {
        SharedPreferences s = p(c);
        if (!s.contains(KEY_GEO_LAT) || !s.contains(KEY_GEO_LON)) return null;
        return new double[]{s.getFloat(KEY_GEO_LAT, 0f), s.getFloat(KEY_GEO_LON, 0f),
                s.getLong(KEY_GEO_AT, 0L)};
    }

    static String readGeoCity(Context c) {
        return p(c).getString(KEY_GEO_CITY, "");
    }

    static String readGeoLabel(Context c, double lat, double lon) {
        SharedPreferences s = p(c);
        if (s.getInt(KEY_LABEL_REV, 0) != LABEL_REV) return null;
        if (!s.contains(KEY_LABEL_LAT) || !s.contains(KEY_LABEL_LON)) return null;
        if (Math.abs(s.getFloat(KEY_LABEL_LAT, 999f) - lat) > 0.01f) return null;
        if (Math.abs(s.getFloat(KEY_LABEL_LON, 999f) - lon) > 0.01f) return null;
        return s.getString(KEY_LABEL, null);
    }

    static void saveGeoLabel(Context c, double lat, double lon, String label) {
        p(c).edit()
                .putInt(KEY_LABEL_REV, LABEL_REV)
                .putFloat(KEY_LABEL_LAT, (float) lat)
                .putFloat(KEY_LABEL_LON, (float) lon)
                .putString(KEY_LABEL, label == null ? "" : label)
                .apply();
    }

    static void saveWeather(Context c, WeatherData d) {
        try {
            p(c).edit().putString(KEY_WEATHER, d.toJson().toString())
                    .putLong(KEY_WEATHER_AT, System.currentTimeMillis()).apply();
        } catch (Exception ignored) {
        }
    }

    static WeatherData readWeather(Context c) {
        String raw = p(c).getString(KEY_WEATHER, null);
        if (raw == null) return null;
        WeatherData d = WeatherData.fromJson(raw);
        if (d != null && d.fetchedAt == 0L) d.fetchedAt = p(c).getLong(KEY_WEATHER_AT, 0L);
        return d;
    }

    static void savePrayer(Context c, PrayerData d) {
        try {
            p(c).edit().putString(KEY_PRAYER, d.toJson().toString()).apply();
        } catch (Exception ignored) {
        }
    }

    static PrayerData readPrayer(Context c) {
        return PrayerData.fromJson(p(c).getString(KEY_PRAYER, null));
    }
}
