package tv.idlix.tv;

import android.app.Activity;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.widget.Toast;

/**
 * The only object the page can reach. Every method is defensive: a JS error
 * must never take down the player.
 */
public final class NativeBridge {
    private final Activity activity;
    private final ProgressStore store;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean playerActive = false;
    private volatile long pendingPlayAt = 0;
    private volatile Runnable uiReadyCallback;
    private volatile Runnable playerBackCallback;

    public NativeBridge(Activity activity, ProgressStore store) {
        this.activity = activity;
        this.store = store;
    }

    public void setUiReadyCallback(Runnable callback) {
        uiReadyCallback = callback;
    }

    public void setPlayerBackCallback(Runnable callback) {
        playerBackCallback = callback;
    }

    public boolean isPlayerActive() {
        return playerActive;
    }

    @JavascriptInterface
    public String getHistory() {
        return store.getHistory();
    }

    @JavascriptInterface
    public void saveProgress(String json) {
        try {
            store.saveProgress(json);
        } catch (Exception ignored) {
        }
    }

    @JavascriptInterface
    public void removeProgress(String id) {
        try {
            store.removeProgress(id);
        } catch (Exception ignored) {
        }
    }

    @JavascriptInterface
    public String getSubtitleOffset(String id) {
        try {
            return String.valueOf(store.getSubtitleOffset(id));
        } catch (Exception e) {
            return "0";
        }
    }

    @JavascriptInterface
    public void setSubtitleOffset(String id, int ms) {
        try {
            store.setSubtitleOffset(id, ms);
        } catch (Exception ignored) {
        }
    }

    @JavascriptInterface
    public String getLastMirror() {
        try {
            return store.getLastMirror();
        } catch (Exception e) {
            return "";
        }
    }

    @JavascriptInterface
    public void setLastMirror(String mirror) {
        try {
            store.setLastMirror(mirror);
        } catch (Exception ignored) {
        }
    }

    @JavascriptInterface
    public void setPlayerActive(final boolean active) {
        playerActive = active;
        main.post(new Runnable() {
            @Override
            public void run() {
                if (activity.isFinishing()) return;
                if (Build.VERSION.SDK_INT >= 21) {
                    activity.getWindow().setStatusBarColor(0xff000000);
                }
            }
        });
    }

    @JavascriptInterface
    public void toast(final String message) {
        if (message == null || message.isEmpty()) return;
        main.post(new Runnable() {
            @Override
            public void run() {
                if (activity.isFinishing()) return;
                Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    @JavascriptInterface
    public void log(String message) {
        android.util.Log.d("IDLIX-TV", String.valueOf(message));
    }

    @JavascriptInterface
    public boolean isOnline() {
        return Network.isOnline(activity);
    }

    /**
     * Set before the local UI navigates to the site player. tv.js consumes it
     * after the player page has hydrated and clicks Play once.
     */
    @JavascriptInterface
    public void setPendingPlay(boolean on) {
        pendingPlayAt = on ? System.currentTimeMillis() : 0;
    }

    @JavascriptInterface
    public boolean isPendingPlay() {
        long at = pendingPlayAt;
        return at > 0 && System.currentTimeMillis() - at < 45000;
    }

    @JavascriptInterface
    public void clearPendingPlay() {
        pendingPlayAt = 0;
    }

    @JavascriptInterface
    public void uiReady() {
        Runnable callback = uiReadyCallback;
        if (callback != null) main.post(callback);
    }

    /** Back from the site player returns to the local UI, not the site detail page. */
    @JavascriptInterface
    public void playerClosedByBack() {
        Runnable callback = playerBackCallback;
        if (callback != null) main.post(callback);
    }

    @JavascriptInterface
    public String versionName() {
        return "3.0.0";
    }
}
