package dev.mariobgsp.tvweather;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Choreographer;
import android.view.View;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FilenameFilter;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

final class WeatherView extends View {
    private static final String TAG = "WeatherView";
    private static final int INK = 0xFFF4F8FD;
    private static final int GOLD = 0xFFE6C17E;
    private static final String DEFAULT_CREDIT =
            "Masjid Hassan II \u00B7 Casablanca, Maroko \u00B7 Foto: Milamber's portfolio \u00B7 CC BY 2.0";
    private static final long REFRESH_MS = 10L * 60L * 1000L;
    private static final long ROTATE_MS = 30L * 60L * 1000L;
    private static final long FRAME_MS = 33L * 1000L * 1000L;
    private static final float[] PRAYER_X = {0f, 117f, 229f, 341f, 454f, 579f};

    private final boolean preview;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint scrim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint particle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final WeatherIcon icon = new WeatherIcon();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat clockFormat = new SimpleDateFormat("HH:mm", Locale.US);
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("EEEE d MMMM", new Locale("id", "ID"));
    private final RectF pill = new RectF();
    private final RectF dst = new RectF();
    private final Random random = new Random(17L);
    private final float[] moteX = new float[16];
    private final float[] moteY = new float[16];
    private final float[] moteR = new float[16];
    private final float[] motePhase = new float[16];
    private final float[] moteSpeed = new float[16];

    private final Typeface thin;
    private final Typeface light;
    private final Typeface regular;
    private final Typeface medium;
    private final Typeface semibold;

    private WeatherData data;
    private PrayerData prayer;
    private String nextLabel = "";
    private String countdown = "";
    private float progress;
    private long lastPrayerRequestAt;
    private volatile String credit = DEFAULT_CREDIT;
    private Bitmap wallpaper;
    private long wallpaperSlot = Long.MIN_VALUE;
    private boolean wallpaperLoading;
    private Map<String, String> captionMap;
    private boolean running;
    private boolean demo;
    private long startedNanos;
    private long lastFrameNanos;
    private String clockText = "--:--";
    private String dateText = "";

    private final PrayerRepo.Callback prayerCallback = new PrayerRepo.Callback() {
        @Override
        public void onPrayer(PrayerData d) {
            prayer = d;
            updatePrayerUi();
            invalidate();
        }
    };

    private final Runnable secondTick = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            String before = clockText;
            updateClock();
            updatePrayerUi();
            maybeRotateWallpaper();
            if (!before.equals(clockText)) invalidate();
            handler.postDelayed(this, 1000L);
        }
    };

    private final Runnable refreshTick = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            if (!demo) WeatherRepo.load(getContext(), new WeatherRepo.Callback() {
                @Override
                public void onWeather(WeatherData d) {
                    applyData(d);
                }
            });
            handler.postDelayed(this, REFRESH_MS);
        }
    };

    private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!running) return;
            if (frameTimeNanos - lastFrameNanos >= FRAME_MS) {
                lastFrameNanos = frameTimeNanos;
                invalidate();
            }
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    WeatherView(Context context, boolean preview) {
        super(context);
        this.preview = preview;
        setKeepScreenOn(true);
        setFocusable(false);

        thin = typeface("fonts/Manrope-200.ttf", Typeface.create("sans-serif-thin", Typeface.NORMAL));
        light = typeface("fonts/Manrope-300.ttf", Typeface.create("sans-serif-light", Typeface.NORMAL));
        regular = typeface("fonts/Manrope-400.ttf", Typeface.create("sans-serif", Typeface.NORMAL));
        medium = typeface("fonts/Manrope-500.ttf", Typeface.create("sans-serif-medium", Typeface.NORMAL));
        semibold = typeface("fonts/Manrope-600.ttf", Typeface.create("sans-serif-medium", Typeface.NORMAL));

        text.setTypeface(regular);
        particle.setStyle(Paint.Style.FILL);
        updateClock();
        icon.set(Wmo.CLOUDY, true, 0xFFAFC4DC);

        for (int i = 0; i < moteX.length; i++) {
            moteX[i] = random.nextFloat();
            moteY[i] = random.nextFloat();
            moteR[i] = 0.7f + random.nextFloat() * 1.4f;
            motePhase[i] = random.nextFloat() * 6.283f;
            moteSpeed[i] = 0.006f + random.nextFloat() * 0.012f;
        }
    }

    private Typeface typeface(String asset, Typeface fallback) {
        try {
            return Typeface.createFromAsset(getContext().getAssets(), asset);
        } catch (Throwable t) {
            return fallback;
        }
    }

    void start() {
        if (running) return;
        running = true;
        startedNanos = System.nanoTime();
        lastFrameNanos = 0L;
        updateClock();
        PrayerRepo.loadCached(getContext(), prayerCallback);
        if (!demo) WeatherRepo.load(getContext(), new WeatherRepo.Callback() {
            @Override
            public void onWeather(WeatherData d) {
                applyData(d);
            }
        });
        handler.removeCallbacks(secondTick);
        handler.post(secondTick);
        handler.removeCallbacks(refreshTick);
        handler.postDelayed(refreshTick, REFRESH_MS);
        Choreographer.getInstance().removeFrameCallback(frameCallback);
        Choreographer.getInstance().postFrameCallback(frameCallback);
        loadWallpaper(false);
        invalidate();
    }

    void stop() {
        running = false;
        handler.removeCallbacks(secondTick);
        handler.removeCallbacks(refreshTick);
        Choreographer.getInstance().removeFrameCallback(frameCallback);
    }

    void setDemo(int code, boolean day) {
        demo = true;
        WeatherData d = new WeatherData();
        d.code = code;
        d.day = day;
        d.tempC = 26d;
        d.feelsC = 32d;
        d.humidity = 94;
        d.wind = 8;
        d.aqi = 125;
        d.city = "Gunung Sindur, Bogor";
        d.available = true;
        d.fetchedAt = System.currentTimeMillis();
        applyData(d);
    }

    private void applyData(WeatherData d) {
        if (d == null) return;
        data = d;
        icon.set(d.available && d.code >= 0 ? Wmo.icon(d.code) : Wmo.CLOUDY,
                d.day, d.accent());
        if (d.available) {
            PrayerRepo.load(getContext(), d.lat, d.lon, prayerCallback);
        }
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        loadWallpaper(true);
    }

    private void maybeRotateWallpaper() {
        long slot = System.currentTimeMillis() / ROTATE_MS;
        if (slot != wallpaperSlot) loadWallpaper(false);
    }

    private void loadWallpaper(boolean force) {
        if (getWidth() <= 0 || getHeight() <= 0) return;
        long slot = System.currentTimeMillis() / ROTATE_MS;
        if (!force && slot == wallpaperSlot) return;
        if (wallpaperLoading) return;

        wallpaperLoading = true;
        wallpaperSlot = slot;
        final int w = getWidth();
        final int h = getHeight();
        final long loadSlot = slot;
        new Thread(new Runnable() {
            @Override
            public void run() {
                Bitmap bm = null;
                Bitmap src = null;
                String loadedCredit = DEFAULT_CREDIT;
                try {
                    WallpaperSource source = pickWallpaper(loadSlot);
                    loadedCredit = source.credit;
                    if (source.file != null) {
                        src = BitmapFactory.decodeFile(source.file.getAbsolutePath());
                    } else if (source.asset != null) {
                        InputStream in = getContext().getAssets().open(source.asset);
                        src = BitmapFactory.decodeStream(in);
                        in.close();
                    }
                    if (src != null) {
                        bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                        Canvas c = new Canvas(bm);
                        c.drawColor(0xFF060A10);
                        float scale = Math.max(w / (float) src.getWidth(), h / (float) src.getHeight());
                        c.save();
                        c.translate((w - src.getWidth() * scale) / 2f,
                                (h - src.getHeight() * scale) / 2f);
                        c.scale(scale, scale);
                        c.drawBitmap(src, 0f, 0f, null);
                        c.restore();
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "wallpaper tidak bisa dibaca: " + t);
                } finally {
                    if (src != null) src.recycle();
                }
                final Bitmap out = bm;
                final String outCredit = loadedCredit;
                post(new Runnable() {
                    @Override
                    public void run() {
                        wallpaperLoading = false;
                        if (out == null) {
                            if (wallpaper == null) wallpaperSlot = Long.MIN_VALUE;
                            return;
                        }
                        credit = outCredit;
                        if (wallpaper != null) wallpaper.recycle();
                        wallpaper = out;
                        invalidate();
                    }
                });
            }
        }, "wallpaper").start();
    }

    private WallpaperSource pickWallpaper(long slot) {
        File base = getContext().getExternalFilesDir(null);
        File dir = new File(base, "wallpapers");
        File[] files = dir.listFiles(new FilenameFilter() {
            @Override
            public boolean accept(File d, String name) {
                String n = name.toLowerCase(Locale.US);
                return n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png");
            }
        });
        if (files != null && files.length > 0) {
            Arrays.sort(files, new Comparator<File>() {
                @Override
                public int compare(File a, File b) {
                    return a.getName().compareTo(b.getName());
                }
            });
            int index = (int) (slot % files.length);
            if (index < 0) index = 0;
            File file = files[index];
            String caption = captions().get(file.getName());
            return new WallpaperSource(file, null, caption == null ? "" : caption);
        }

        File custom = new File(base, "wallpaper.jpg");
        if (custom.isFile()) {
            String loadedCredit = DEFAULT_CREDIT;
            File creditFile = new File(base, "credit.txt");
            if (creditFile.isFile()) {
                try {
                    BufferedReader reader = new BufferedReader(new FileReader(creditFile));
                    String line = reader.readLine();
                    reader.close();
                    if (line != null && !line.trim().isEmpty()) loadedCredit = line.trim();
                } catch (Throwable ignored) {
                }
            }
            return new WallpaperSource(custom, null, loadedCredit);
        }

        return new WallpaperSource(null, "wallpaper.jpg", DEFAULT_CREDIT);
    }

    private Map<String, String> captions() {
        if (captionMap != null) return captionMap;
        Map<String, String> map = new HashMap<>();
        try {
            File base = getContext().getExternalFilesDir(null);
            File file = new File(new File(base, "wallpapers"), "captions.txt");
            if (!file.isFile()) file = new File(base, "captions.txt");
            if (file.isFile()) {
                BufferedReader reader = new BufferedReader(new FileReader(file));
                String line;
                while ((line = reader.readLine()) != null) {
                    int tab = line.indexOf('\t');
                    if (tab > 0) {
                        map.put(line.substring(0, tab).trim(), line.substring(tab + 1).trim());
                    }
                }
                reader.close();
            }
        } catch (Throwable t) {
            Log.w(TAG, "caption tidak bisa dibaca: " + t);
        }
        captionMap = map;
        return map;
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        if (wallpaper != null) {
            wallpaper.recycle();
            wallpaper = null;
        }
        wallpaperSlot = Long.MIN_VALUE;
        wallpaperLoading = false;
        captionMap = null;
        super.onDetachedFromWindow();
    }

    private static final class WallpaperSource {
        final File file;
        final String asset;
        final String credit;

        WallpaperSource(File file, String asset, String credit) {
            this.file = file;
            this.asset = asset;
            this.credit = credit == null ? "" : credit;
        }
    }

    private void updateClock() {
        Date now = new Date();
        clockText = clockFormat.format(now);
        dateText = dateFormat.format(now).toUpperCase(new Locale("id", "ID"));
    }

    private void updatePrayerUi() {
        long now = System.currentTimeMillis();
        if (prayer != null && prayer.available && prayer.isToday()) {
            PrayerData.Next n = prayer.next(now);
            if (n != null) {
                nextLabel = n.label();
                countdown = n.countdown(now);
                progress = n.progress(now);
                return;
            }
        }
        nextLabel = "";
        countdown = "";
        progress = 0f;
        if (data != null && data.available && now - lastPrayerRequestAt > 60_000L) {
            lastPrayerRequestAt = now;
            PrayerRepo.load(getContext(), data.lat, data.lon, prayerCallback);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;
        float s = h / 720f;
        float t = running ? (System.nanoTime() - startedNanos) / 1_000_000_000f : 0f;

        drawBackdrop(canvas, w, h, s, t);
        drawMotes(canvas, w, h, t);

        float driftX = (float) Math.sin(t * 0.045f) * 3f * s;
        float driftY = (float) Math.cos(t * 0.037f) * 2f * s;
        canvas.save();
        canvas.translate(driftX, driftY);
        drawLeftBlock(canvas, w, h, s);
        drawAqiPill(canvas, w, h, s);
        drawWeatherBlock(canvas, w, h, s, t);
        drawCredit(canvas, w, h, s);
        if (preview) {
            text.setTypeface(medium);
            text.setTextSize(11f * s);
            text.setColor(INK);
            text.setAlpha(125);
            text.setShadowLayer(0f, 0f, 0f, 0);
            drawTracked(canvas, "Tekan Back untuk keluar", 96f * s, 104f * s, 1.2f * s, ALIGN_LEFT);
        }
        canvas.restore();
    }

    private void drawBackdrop(Canvas canvas, float w, float h, float s, float t) {
        canvas.drawColor(0xFF05080E);
        if (wallpaper != null) {
            dst.set(0f, 0f, w, h);
            canvas.drawBitmap(wallpaper, null, dst, null);
        } else {
            paint.setShader(new LinearGradient(0f, 0f, 0f, h,
                    new int[]{0xFF05080E, 0xFF091422, 0xFF102033}, null, Shader.TileMode.CLAMP));
            canvas.drawRect(0f, 0f, w, h, paint);
        }

        paint.setShader(null);
        paint.setColor(0x26000000);
        canvas.drawRect(0f, 0f, w, h, paint);

        scrim.setShader(new LinearGradient(0f, 0f, w, 0f,
                new int[]{0xC7050B14, 0x8A050B14, 0x42050B14, 0x8F08111D},
                new float[]{0f, 0.38f, 0.7f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h, scrim);

        scrim.setShader(new LinearGradient(0f, h, 0f, h * 0.68f,
                new int[]{0x80000000, 0x00000000}, null, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h, scrim);

        scrim.setShader(new RadialGradient(w - 280f * s, 280f * s, 215f * s,
                new int[]{0x4D000000, 0x00000000}, null, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h, scrim);

        scrim.setShader(new RadialGradient(w - 280f * s, 480f * s, 260f * s,
                new int[]{0x4D000000, 0x00000000}, null, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h, scrim);
    }

    private void drawMotes(Canvas canvas, float w, float h, float t) {
        float s = h / 720f;
        particle.setColor(0xFFFFFFFF);
        for (int i = 0; i < moteX.length; i++) {
            float y = (moteY[i] - t * moteSpeed[i]) % 1f;
            if (y < 0f) y += 1f;
            float x = moteX[i] + (float) Math.sin(t * 0.2f + motePhase[i]) * 0.006f;
            float alpha = 0.09f + 0.06f * (float) Math.sin(t * 0.55f + motePhase[i]);
            particle.setAlpha((int) (255f * alpha));
            canvas.drawCircle(x * w, y * h, moteR[i] * s, particle);
        }
    }

    private void drawLeftBlock(Canvas canvas, float w, float h, float s) {
        float x = 96f * s;
        text.setShadowLayer(10f * s, 0f, 2f * s, 0x8C000000);

        text.setTypeface(thin);
        text.setTextSize(112f * s);
        text.setColor(INK);
        text.setAlpha(248);
        text.setFontFeatureSettings("tnum");
        canvas.drawText(clockText, x, 250f * s, text);
        text.setFontFeatureSettings(null);

        text.setTypeface(semibold);
        text.setTextSize(24f * s);
        text.setColor(INK);
        text.setAlpha(218);
        drawTracked(canvas, dateText, x, 324f * s, 2.4f * s, ALIGN_LEFT);

        if (prayer != null && prayer.available && prayer.isToday()) {
            text.setTypeface(medium);
            text.setTextSize(16.5f * s);
            text.setColor(GOLD);
            text.setAlpha(225);
            drawTracked(canvas, prayer.hijri, x, 356f * s, 0.4f * s, ALIGN_LEFT);

            String[] times = prayer.times();
            for (int i = 0; i < times.length; i++) {
                float col = x + PRAYER_X[i] * s;
                text.setTypeface(semibold);
                text.setTextSize(12.5f * s);
                text.setColor(INK);
                text.setAlpha(150);
                drawTracked(canvas, PrayerData.LABELS[i], col, 408f * s, 2.0f * s, ALIGN_LEFT);

                text.setTypeface(regular);
                text.setTextSize(26f * s);
                text.setColor(INK);
                text.setAlpha(242);
                text.setFontFeatureSettings("tnum");
                canvas.drawText(times[i], col, 444f * s, text);
                text.setFontFeatureSettings(null);
            }

            if (!nextLabel.isEmpty()) {
                text.setTypeface(semibold);
                text.setTextSize(18f * s);
                text.setColor(GOLD);
                text.setAlpha(232);
                float labelWidth = trackedWidth(nextLabel, 2.0f * s);
                drawTracked(canvas, nextLabel, x, 504f * s, 2.0f * s, ALIGN_LEFT);

                text.setTypeface(thin);
                text.setTextSize(40f * s);
                text.setColor(INK);
                text.setAlpha(246);
                text.setFontFeatureSettings("tnum");
                canvas.drawText(countdown, x + labelWidth + 22f * s, 512f * s, text);
                text.setFontFeatureSettings(null);

                float barWidth = 558f * s;
                paint.setShader(null);
                paint.setColor(0x3DFFFFFF);
                canvas.drawRoundRect(x, 550f * s, x + barWidth, 553.5f * s, 2f * s, 2f * s, paint);
                paint.setColor(0xFFE6C17E);
                float fill = Math.max(2.5f * s, barWidth * progress);
                canvas.drawRoundRect(x, 550f * s, x + fill, 553.5f * s, 2f * s, 2f * s, paint);
            }
        } else {
            text.setTypeface(medium);
            text.setTextSize(15f * s);
            text.setColor(INK);
            text.setAlpha(150);
            text.setShadowLayer(0f, 0f, 0f, 0);
            drawTracked(canvas, "Memuat jadwal salat", x, 444f * s, 0.8f * s, ALIGN_LEFT);
        }
    }

    private void drawAqiPill(Canvas canvas, float w, float h, float s) {
        if (data == null) return;
        String city = data.city == null ? "" : data.city.trim();
        String location = city.isEmpty() ? "" : city.toUpperCase(new Locale("id", "ID"));
        boolean hasAqi = data.aqi >= 0;
        String aqi = hasAqi
                ? "AQI " + data.aqi + " " + data.aqiLabel().toUpperCase(new Locale("id", "ID"))
                : "";
        if (location.isEmpty() && aqi.isEmpty()) return;

        text.setShadowLayer(0f, 0f, 0f, 0);
        text.setTypeface(semibold);
        float size = 18f * s;
        float tracking = 0.4f * s;
        text.setTextSize(size);
        float wLoc = trackedWidth(location, tracking);
        float wSep = location.isEmpty() || aqi.isEmpty() ? 0f : trackedWidth(" \u00B7 ", tracking);
        float wAqi = trackedWidth(aqi, tracking);
        float pad = 22f * s;
        float total = pad * 2f + wLoc + wSep + wAqi;
        float max = w - 120f * s;
        if (total > max) {
            float ratio = max / total;
            size *= ratio;
            tracking *= ratio;
            pad *= ratio;
            text.setTextSize(size);
            wLoc = trackedWidth(location, tracking);
            wSep = location.isEmpty() || aqi.isEmpty() ? 0f : trackedWidth(" \u00B7 ", tracking);
            wAqi = trackedWidth(aqi, tracking);
            total = pad * 2f + wLoc + wSep + wAqi;
        }

        float height = 46f * s;
        float right = w - 20f * s;
        float top = 40f * s;
        pill.set(right - total, top, right, top + height);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xC0141922);
        canvas.drawRoundRect(pill, height / 2f, height / 2f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1f * s);
        paint.setColor(0x1FFFFFFF);
        canvas.drawRoundRect(pill, height / 2f, height / 2f, paint);
        paint.setStyle(Paint.Style.FILL);

        float baseline = top + 30f * s;
        float x = pill.left + pad;
        text.setColor(INK);
        text.setAlpha(228);
        drawTracked(canvas, location, x, baseline, tracking, ALIGN_LEFT);
        x += wLoc;
        if (wSep > 0f) {
            text.setColor(INK);
            text.setAlpha(110);
            drawTracked(canvas, " \u00B7 ", x, baseline, tracking, ALIGN_LEFT);
            x += wSep;
        }
        if (!aqi.isEmpty()) {
            text.setColor(data.aqiColor());
            text.setAlpha(245);
            drawTracked(canvas, aqi, x, baseline, tracking, ALIGN_LEFT);
        }
    }

    private void drawWeatherBlock(Canvas canvas, float w, float h, float s, float t) {
        float cx = w - 280f * s;
        icon.draw(canvas, cx, 280f * s, 210f * s, t);
        text.setShadowLayer(12f * s, 0f, 2f * s, 0x99000000);

        boolean has = data != null && data.available;
        if (has) {
            text.setTypeface(thin);
            text.setTextSize(58f * s);
            text.setColor(INK);
            text.setAlpha(255);
            text.setFontFeatureSettings("tnum");
            drawCentered(canvas, data.tempText(), cx, 440f * s);
            text.setFontFeatureSettings(null);
        }

        String condition = data == null ? "Memuat cuaca" : data.conditionText();
        text.setTypeface(medium);
        text.setTextSize(19f * s);
        text.setColor(INK);
        text.setAlpha(has ? 242 : 200);
        float cw = text.measureText(condition);
        if (cw > 340f * s) text.setTextSize(19f * s * (340f * s) / cw);
        drawCentered(canvas, condition, cx, 478f * s);

        if (has) {
            StringBuilder details = new StringBuilder();
            if (!data.feelsText().isEmpty()) details.append(data.feelsText());
            if (!data.humidityText().isEmpty()) {
                if (details.length() > 0) details.append("  \u00B7  ");
                details.append(data.humidityText());
            }
            if (details.length() > 0) {
                text.setTypeface(regular);
                text.setTextSize(12f * s);
                text.setColor(INK);
                text.setAlpha(205);
                drawCentered(canvas, details.toString(), cx, 506f * s);
            }
        }
    }

    private void drawCredit(Canvas canvas, float w, float h, float s) {
        if (credit == null || credit.trim().isEmpty()) return;
        text.setShadowLayer(0f, 0f, 0f, 0);
        text.setTypeface(regular);
        text.setTextSize(12f * s);
        text.setColor(INK);
        text.setAlpha(165);
        text.setTextAlign(Paint.Align.RIGHT);
        float cw = text.measureText(credit);
        if (cw > 640f * s) text.setTextSize(12f * s * (640f * s) / cw);
        canvas.drawText(credit, w - 96f * s, 690f * s, text);
        text.setTextAlign(Paint.Align.LEFT);
    }

    private static final int ALIGN_LEFT = 0;
    private static final int ALIGN_CENTER = 1;

    private void drawCentered(Canvas canvas, String s, float cx, float baseline) {
        text.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(s, cx, baseline, text);
        text.setTextAlign(Paint.Align.LEFT);
    }

    private void drawTracked(Canvas canvas, String s, float x, float baseline,
                             float tracking, int align) {
        if (s == null || s.isEmpty()) return;
        float width = trackedWidth(s, tracking);
        float start = x;
        if (align == ALIGN_CENTER) start = x - width / 2f;
        for (int i = 0; i < s.length(); i++) {
            canvas.drawText(s, i, i + 1, start, baseline, text);
            start += text.measureText(s, i, i + 1) + tracking;
        }
    }

    private float trackedWidth(String s, float tracking) {
        if (s == null || s.isEmpty()) return 0f;
        float width = 0f;
        for (int i = 0; i < s.length(); i++) {
            width += text.measureText(s, i, i + 1) + tracking;
        }
        return width - tracking;
    }
}
