package dev.mariobgsp.tvweather;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

final class Http {
    private Http() {
    }

    static JSONObject get(String url) throws Exception {
        return get(url, 4500, 7000);
    }

    static JSONObject get(String url, int connectMs, int readMs) throws Exception {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(connectMs);
            conn.setReadTimeout(readMs);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("User-Agent", "CuacaTV/1.0 (Android TV)");
            int status = conn.getResponseCode();
            InputStream in = (status >= 200 && status < 300) ? conn.getInputStream() : conn.getErrorStream();
            if (in == null) throw new IllegalStateException("HTTP " + status);
            ByteArrayOutputStream out = new ByteArrayOutputStream(8192);
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > 512 * 1024) throw new IllegalStateException("respons terlalu besar");
            }
            in.close();
            if (status < 200 || status >= 300) throw new IllegalStateException("HTTP " + status);
            return new JSONObject(out.toString("UTF-8"));
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}
