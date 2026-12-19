package dev.mariobgsp.tvweather;

import org.json.JSONException;
import org.json.JSONObject;

final class WeatherData {
    double tempC = Double.NaN;
    double feelsC = Double.NaN;
    int humidity = -1;
    int wind = -1;
    int code = -1;
    boolean day = true;
    int aqi = -1;
    String city = "";
    double lat = -6.2088d;
    double lon = 106.8456d;
    long fetchedAt = 0L;
    boolean stale = false;
    boolean available = false;

    String tempText() {
        return Math.round(tempC) + "\u00B0";
    }

    String feelsText() {
        return Double.isNaN(feelsC) ? "" : "Terasa " + Math.round(feelsC) + "\u00B0";
    }

    String humidityText() {
        return humidity < 0 ? "" : "Lembap " + humidity + "%";
    }

    String conditionText() {
        return available && code >= 0 ? Wmo.label(code) : "Cuaca belum tersedia";
    }

    String aqiText() {
        if (aqi < 0) return "";
        return "AQI " + aqi + " \u00B7 " + aqiLabel();
    }

    String aqiLabel() {
        if (aqi < 0) return "";
        if (aqi <= 50) return "Baik";
        if (aqi <= 100) return "Sedang";
        if (aqi <= 150) return "Tidak sehat (sensitif)";
        if (aqi <= 200) return "Tidak sehat";
        if (aqi <= 300) return "Sangat tidak sehat";
        return "Berbahaya";
    }

    int aqiColor() {
        if (aqi < 0) return 0xFF9AA8BA;
        if (aqi <= 50) return 0xFF7FC48B;
        if (aqi <= 100) return 0xFFE8C56A;
        if (aqi <= 150) return 0xFFE8A45C;
        if (aqi <= 200) return 0xFFE07A6A;
        if (aqi <= 300) return 0xFFB18AE0;
        return 0xFFC85A7A;
    }

    int accent() {
        if (!available || code < 0) return 0xFFAFC4DC;
        switch (Wmo.icon(code)) {
            case Wmo.CLEAR:
                return day ? 0xFFF5C66E : 0xFFC9D6F2;
            case Wmo.PARTLY:
                return day ? 0xFFE6C489 : 0xFFC9D6F2;
            case Wmo.FOG:
                return 0xFFB9C8D8;
            case Wmo.DRIZZLE:
            case Wmo.RAIN:
                return 0xFF86B9E8;
            case Wmo.SNOW:
                return 0xFFDCEBFF;
            case Wmo.THUNDER:
                return 0xFFC9A8F0;
            default:
                return 0xFFAFC4DC;
        }
    }

    JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("temp", tempC);
        o.put("feels", feelsC);
        o.put("humidity", humidity);
        o.put("wind", wind);
        o.put("code", code);
        o.put("day", day);
        o.put("aqi", aqi);
        o.put("city", city);
        o.put("lat", lat);
        o.put("lon", lon);
        o.put("at", fetchedAt);
        o.put("available", available);
        return o;
    }

    static WeatherData fromJson(String raw) {
        try {
            JSONObject o = new JSONObject(raw);
            WeatherData d = new WeatherData();
            d.tempC = o.optDouble("temp", Double.NaN);
            d.feelsC = o.optDouble("feels", Double.NaN);
            d.humidity = o.optInt("humidity", -1);
            d.wind = o.optInt("wind", -1);
            d.code = o.optInt("code", -1);
            d.day = o.optBoolean("day", true);
            d.aqi = o.optInt("aqi", -1);
            d.city = o.optString("city", "");
            d.lat = o.optDouble("lat", -6.2088d);
            d.lon = o.optDouble("lon", 106.8456d);
            d.fetchedAt = o.optLong("at", 0L);
            d.available = o.optBoolean("available", d.code >= 0);
            return d;
        } catch (JSONException e) {
            return null;
        }
    }
}
