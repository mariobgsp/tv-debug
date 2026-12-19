package dev.mariobgsp.tvweather;

import android.content.Context;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

final class WeatherRepo {
    interface Callback {
        void onWeather(WeatherData data);
    }

    private static final String TAG = "WeatherRepo";
    private static final long FRESH_MS = 10L * 60L * 1000L;
    private static final long GEO_TTL_MS = 12L * 60L * 60L * 1000L;
    private static final double DEFAULT_LAT = -6.2088d;
    private static final double DEFAULT_LON = 106.8456d;

    private static final Object LOCK = new Object();
    private static boolean loading = false;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private WeatherRepo() {
    }

    static void load(Context context, Callback callback) {
        final Context app = context.getApplicationContext();
        final WeatherData cached = Prefs.readWeather(app);
        if (cached != null) {
            cached.stale = System.currentTimeMillis() - cached.fetchedAt > FRESH_MS;
            callback.onWeather(cached);
            if (!cached.stale) return;
        }

        synchronized (LOCK) {
            if (loading) return;
            loading = true;
        }

        new Thread(new Runnable() {
            @Override
            public void run() {
                WeatherData fresh = null;
                try {
                    fresh = fetch(app);
                } catch (Throwable t) {
                    Log.w(TAG, "fetch gagal: " + t);
                }
                synchronized (LOCK) {
                    loading = false;
                }
                if (fresh != null) {
                    Prefs.saveWeather(app, fresh);
                    final WeatherData out = fresh;
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            callback.onWeather(out);
                        }
                    });
                } else if (cached == null) {
                    final WeatherData empty = new WeatherData();
                    empty.stale = true;
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            callback.onWeather(empty);
                        }
                    });
                }
            }
        }, "cuaca-fetch").start();
    }

    private static WeatherData fetch(Context app) throws Exception {
        double lat;
        double lon;
        String city;

        if (Prefs.hasOverride(app)) {
            lat = Prefs.overrideLat(app, DEFAULT_LAT);
            lon = Prefs.overrideLon(app, DEFAULT_LON);
            city = Prefs.overrideCity(app);
        } else {
            Geo device = fromDevice(app);
            if (device != null) {
                lat = device.lat;
                lon = device.lon;
                city = device.city;
                Prefs.saveGeo(app, lat, lon, city);
            } else {
                double[] geo = Prefs.readGeo(app);
                boolean freshGeo = geo != null && System.currentTimeMillis() - geo[2] < GEO_TTL_MS;
                if (freshGeo) {
                    lat = geo[0];
                    lon = geo[1];
                    city = Prefs.readGeoCity(app);
                } else {
                    Geo found = locate();
                    if (found == null && geo != null) {
                        lat = geo[0];
                        lon = geo[1];
                        city = Prefs.readGeoCity(app);
                    } else if (found != null) {
                        lat = found.lat;
                        lon = found.lon;
                        city = found.city;
                        Prefs.saveGeo(app, lat, lon, city);
                    } else {
                        lat = DEFAULT_LAT;
                        lon = DEFAULT_LON;
                        city = "Jakarta";
                    }
                }
            }
        }
        Log.d(TAG, "lokasi " + lat + "," + lon + " " + city);

        String weatherUrl = String.format(Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                        + "&current=temperature_2m,relative_humidity_2m,apparent_temperature,"
                        + "is_day,weather_code,wind_speed_10m&timezone=auto", lat, lon);
        JSONObject root = Http.get(weatherUrl);
        JSONObject current = root.getJSONObject("current");

        WeatherData d = new WeatherData();
        d.tempC = current.optDouble("temperature_2m", Double.NaN);
        d.feelsC = current.optDouble("apparent_temperature", Double.NaN);
        d.humidity = current.optInt("relative_humidity_2m", -1);
        d.wind = (int) Math.round(current.optDouble("wind_speed_10m", -1d));
        d.code = current.optInt("weather_code", -1);
        d.day = current.optInt("is_day", 1) == 1;
        d.city = city;
        d.lat = lat;
        d.lon = lon;
        d.fetchedAt = System.currentTimeMillis();
        d.available = !Double.isNaN(d.tempC) && d.code >= 0;

        String airUrl = String.format(Locale.US,
                "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=%.4f&longitude=%.4f"
                        + "&current=us_aqi&timezone=auto", lat, lon);
        try {
            JSONObject air = Http.get(airUrl);
            double aqi = air.getJSONObject("current").optDouble("us_aqi", -1d);
            if (!Double.isNaN(aqi) && aqi >= 0) d.aqi = (int) Math.round(aqi);
        } catch (Throwable t) {
            Log.w(TAG, "AQI gagal: " + t);
        }
        return d;
    }

    private static Geo fromDevice(Context ctx) {
        try {
            LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) return null;
            Location best = null;
            long cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L;
            for (String provider : lm.getProviders(true)) {
                Location l;
                try {
                    l = lm.getLastKnownLocation(provider);
                } catch (SecurityException e) {
                    return null;
                }
                if (l == null || l.getTime() < cutoff) continue;
                if (best == null || l.getTime() > best.getTime()) best = l;
            }
            if (best == null) return null;
            double lat = best.getLatitude();
            double lon = best.getLongitude();
            String label = Prefs.readGeoLabel(ctx, lat, lon);
            if (label == null) {
                label = reverseGeocode(ctx, lat, lon);
                Prefs.saveGeoLabel(ctx, lat, lon, label);
            }
            return new Geo(lat, lon, label);
        } catch (Throwable t) {
            Log.w(TAG, "lokasi perangkat gagal: " + t);
            return null;
        }
    }

    private static String reverseGeocode(Context ctx, double lat, double lon) {
        String photon = photon(lat, lon);
        if (!photon.isEmpty()) return photon;
        String osm = nominatim(lat, lon);
        if (!osm.isEmpty()) return osm;
        String label = "";
        try {
            if (Geocoder.isPresent()) {
                label = geocode(ctx, lat, lon, new Locale("id", "ID"));
                if (label.isEmpty()) label = geocode(ctx, lat, lon, Locale.getDefault());
            }
        } catch (Throwable t) {
            Log.w(TAG, "geocoder gagal: " + t);
        }
        return label;
    }

    private static String photon(double lat, double lon) {
        try {
            String url = String.format(Locale.US,
                    "https://photon.komoot.io/reverse?lat=%.6f&lon=%.6f&limit=1", lat, lon);
            JSONObject o = Http.get(url, 3000, 3500);
            JSONArray features = o.optJSONArray("features");
            if (features == null || features.length() == 0) return "";
            JSONObject props = features.getJSONObject(0).optJSONObject("properties");
            if (props == null) return "";
            String primary = first(props.optString("city"), props.optString("town"),
                    props.optString("village"), props.optString("municipality"));
            String parent = stripRegion(first(props.optString("county"), props.optString("state")));
            if (!primary.isEmpty() && !parent.isEmpty() && !parent.equalsIgnoreCase(primary)) {
                return primary + ", " + parent;
            }
            return !primary.isEmpty() ? primary : parent;
        } catch (Throwable t) {
            Log.w(TAG, "photon gagal: " + t);
            return "";
        }
    }

    private static String nominatim(double lat, double lon) {
        try {
            String url = String.format(Locale.US,
                    "https://nominatim.openstreetmap.org/reverse?lat=%.5f&lon=%.5f"
                            + "&format=jsonv2&accept-language=id&zoom=14", lat, lon);
            JSONObject o = Http.get(url, 3000, 3000);
            JSONObject a = o.optJSONObject("address");
            if (a == null) return "";
            String primary = first(a.optString("town"), a.optString("city"),
                    a.optString("municipality"), a.optString("village"), a.optString("suburb"));
            String county = first(a.optString("county"), a.optString("state_district"));
            if (!primary.isEmpty() && !county.isEmpty() && !county.equalsIgnoreCase(primary)) {
                return primary + ", " + county;
            }
            return !primary.isEmpty() ? primary
                    : first(a.optString("county"), a.optString("state"));
        } catch (Throwable t) {
            Log.w(TAG, "nominatim gagal: " + t);
            return "";
        }
    }

    private static String geocode(Context ctx, double lat, double lon, Locale locale) {
        try {
            Geocoder geocoder = new Geocoder(ctx, locale);
            List<Address> list = geocoder.getFromLocation(lat, lon, 1);
            if (list == null || list.isEmpty()) return "";
            Address a = list.get(0);
            String sub = clean(a.getSubLocality());
            String locality = clean(a.getLocality());
            String subAdmin = clean(a.getSubAdminArea());
            String admin = clean(a.getAdminArea());

            String district;
            String parent;
            if (isDistrict(locality)) {
                district = stripRegion(locality);
                parent = first(sub, subAdmin, admin);
            } else if (isDistrict(subAdmin)) {
                district = stripRegion(subAdmin);
                parent = first(sub, admin, locality);
            } else if (isDistrict(sub)) {
                district = stripRegion(sub);
                parent = first(locality, subAdmin, admin);
            } else {
                district = first(locality, sub, subAdmin, admin);
                parent = "";
            }
            if (parent.equalsIgnoreCase(district)) parent = "";
            if (district.isEmpty()) return parent;
            if (parent.isEmpty()) return district;
            return district + ", " + parent;
        } catch (Throwable t) {
            return "";
        }
    }

    private static boolean isDistrict(String s) {
        if (s == null) return false;
        String t = s.trim().toLowerCase(Locale.ROOT);
        return t.startsWith("kecamatan ") || t.startsWith("kec. ")
                || t.startsWith("kelurahan ") || t.startsWith("desa ")
                || t.startsWith("district ");
    }

    private static String first(String... values) {
        if (values == null) return "";
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) return v.trim();
        }
        return "";
    }

    private static String clean(String s) {
        return s == null ? "" : s.trim();
    }

    private static String stripRegion(String s) {
        if (s == null) return "";
        String out = s.trim();
        String lower = out.toLowerCase(Locale.ROOT);
        for (String prefix : new String[]{"kecamatan ", "kelurahan ", "desa ", "kabupaten ",
                "kab. ", "kab ", "kota ", "provinsi ", "regency ", "city ", "district "}) {
            if (lower.startsWith(prefix)) return out.substring(prefix.length()).trim();
        }
        return out;
    }

    private static Geo locate() {
        Geo g = fromIpapi();
        if (g != null) return g;
        g = fromIpwhois();
        if (g != null) return g;
        return fromIpinfo();
    }

    private static Geo fromIpapi() {
        try {
            JSONObject o = Http.get("https://ipapi.co/json/");
            if (o.optBoolean("error", false)) return null;
            double lat = o.optDouble("latitude", Double.NaN);
            double lon = o.optDouble("longitude", Double.NaN);
            String city = o.optString("city", "");
            if (valid(lat, lon)) return new Geo(lat, lon, city);
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Geo fromIpwhois() {
        try {
            JSONObject o = Http.get("https://ipwho.is/");
            if (!o.optBoolean("success", false)) return null;
            double lat = o.optDouble("latitude", Double.NaN);
            double lon = o.optDouble("longitude", Double.NaN);
            String city = o.optString("city", "");
            if (valid(lat, lon)) return new Geo(lat, lon, city);
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Geo fromIpinfo() {
        try {
            JSONObject o = Http.get("https://ipinfo.io/json");
            String loc = o.optString("loc", "");
            String[] parts = loc.split(",");
            if (parts.length != 2) return null;
            double lat = Double.parseDouble(parts[0].trim());
            double lon = Double.parseDouble(parts[1].trim());
            String city = o.optString("city", "");
            if (valid(lat, lon)) return new Geo(lat, lon, city);
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static boolean valid(double lat, double lon) {
        return !Double.isNaN(lat) && !Double.isNaN(lon)
                && lat >= -90d && lat <= 90d && lon >= -180d && lon <= 180d;
    }

    private static final class Geo {
        final double lat;
        final double lon;
        final String city;

        Geo(double lat, double lon, String city) {
            this.lat = lat;
            this.lon = lon;
            this.city = city == null ? "" : city;
        }
    }
}
