package dev.mariobgsp.tvweather;

import android.service.dreams.DreamService;

public final class WeatherDreamService extends DreamService {
    private WeatherView view;

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        setScreenBright(false);
        view = new WeatherView(this, false);
        setContentView(view);
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        if (view != null) view.start();
    }

    @Override
    public void onDreamingStopped() {
        if (view != null) view.stop();
        super.onDreamingStopped();
    }

    @Override
    public void onDetachedFromWindow() {
        if (view != null) {
            view.stop();
            view = null;
        }
        super.onDetachedFromWindow();
    }
}
