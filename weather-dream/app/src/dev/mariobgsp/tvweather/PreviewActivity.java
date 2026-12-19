package dev.mariobgsp.tvweather;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;

public final class PreviewActivity extends Activity {
    private WeatherView view;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        hideSystemUi();
        applyExtras(getIntent());
        view = new WeatherView(this, true);
        setContentView(view);
    }

    private void applyExtras(Intent intent) {
        if (intent == null) return;
        Bundle b = intent.getExtras();
        if (b == null) return;
        if (b.getBoolean("reset", false)) {
            Prefs.clearOverride(this);
            return;
        }
        String lat = b.getString("lat");
        String lon = b.getString("lon");
        if (lat != null && lon != null) {
            try {
                Prefs.setOverride(this, Double.parseDouble(lat), Double.parseDouble(lon),
                        b.getString("city", ""));
            } catch (NumberFormatException ignored) {
            }
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        recreate();
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemUi();
        if (view == null) return;
        Bundle b = getIntent() == null ? null : getIntent().getExtras();
        if (b != null && b.containsKey("demo")) {
            view.setDemo(b.getInt("demo", 3), b.getBoolean("day", true));
        }
        view.start();
    }

    @Override
    protected void onPause() {
        if (view != null) view.stop();
        super.onPause();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUi();
    }

    private void hideSystemUi() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }
}
