package tv.idlix.tv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;

/**
 * Local watch history and subtitle offsets. Deliberately tiny: everything is
 * one JSON object in SharedPreferences so a save costs a single apply().
 */
public final class ProgressStore {
    private static final String PREFS = "idlix_tv";
    private static final String KEY_HISTORY = "history";
    private static final String KEY_OFFSETS = "subtitle_offsets";
    private static final String KEY_MIRROR = "last_mirror";
    private static final int MAX_ENTRIES = 30;

    private final SharedPreferences prefs;

    public ProgressStore(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public synchronized String getHistory() {
        JSONObject all = readHistory();
        List<JSONObject> list = new ArrayList<>();
        Iterator<String> keys = all.keys();
        while (keys.hasNext()) {
            JSONObject item = all.optJSONObject(keys.next());
            if (item != null) list.add(item);
        }
        Collections.sort(list, new Comparator<JSONObject>() {
            @Override
            public int compare(JSONObject a, JSONObject b) {
                return Long.compare(b.optLong("updatedAt", 0), a.optLong("updatedAt", 0));
            }
        });
        JSONArray out = new JSONArray();
        for (JSONObject item : list) out.put(item);
        return out.toString();
    }

    public synchronized void saveProgress(String raw) {
        try {
            JSONObject rec = new JSONObject(raw);
            String id = rec.optString("id", "");
            if (id.isEmpty()) return;

            double pos = rec.optDouble("pos", 0);
            double dur = rec.optDouble("dur", 0);
            if (!(dur > 0) || pos < 0) return;

            // Finished: drop it so the row behaves like Netflix.
            if (pos >= dur - 25 || pos >= dur * 0.96) {
                removeProgress(id);
                return;
            }
            // Do not create a row for a title that was only opened.
            if (pos < 12) return;

            JSONObject all = readHistory();
            rec.put("updatedAt", System.currentTimeMillis());
            rec.put("pos", Math.min(pos, dur));
            rec.put("dur", dur);
            all.put(id, rec);
            trim(all, MAX_ENTRIES);
            prefs.edit().putString(KEY_HISTORY, all.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public synchronized void removeProgress(String id) {
        try {
            JSONObject all = readHistory();
            if (all.has(id)) {
                all.remove(id);
                prefs.edit().putString(KEY_HISTORY, all.toString()).apply();
            }
        } catch (Exception ignored) {
        }
    }

    public synchronized void clearHistory() {
        prefs.edit().putString(KEY_HISTORY, "{}").apply();
    }

    public synchronized int getSubtitleOffset(String id) {
        JSONObject all = readOffsets();
        return all.optInt(id, 0);
    }

    public synchronized void setSubtitleOffset(String id, int ms) {
        if (id == null || id.isEmpty()) return;
        int clamped = Math.max(-10000, Math.min(10000, ms));
        JSONObject all = readOffsets();
        try {
            if (clamped == 0) all.remove(id);
            else all.put(id, clamped);
            prefs.edit().putString(KEY_OFFSETS, all.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public synchronized String getLastMirror() {
        return prefs.getString(KEY_MIRROR, "");
    }

    public synchronized void setLastMirror(String mirror) {
        if (mirror == null || mirror.isEmpty()) return;
        prefs.edit().putString(KEY_MIRROR, mirror).apply();
    }

    private JSONObject readHistory() {
        try {
            return new JSONObject(prefs.getString(KEY_HISTORY, "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private JSONObject readOffsets() {
        try {
            return new JSONObject(prefs.getString(KEY_OFFSETS, "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private static void trim(JSONObject all, int max) {
        if (all.length() <= max) return;
        List<String> ids = new ArrayList<>();
        List<Long> times = new ArrayList<>();
        Iterator<String> keys = all.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            JSONObject item = all.optJSONObject(key);
            ids.add(key);
            times.add(item == null ? 0 : item.optLong("updatedAt", 0));
        }
        while (all.length() > max && !ids.isEmpty()) {
            int oldest = 0;
            for (int i = 1; i < times.size(); i++) {
                if (times.get(i) < times.get(oldest)) oldest = i;
            }
            all.remove(ids.remove(oldest));
            times.remove(oldest);
        }
    }
}
