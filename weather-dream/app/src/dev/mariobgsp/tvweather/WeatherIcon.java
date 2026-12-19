package dev.mariobgsp.tvweather;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

final class WeatherIcon {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Path cloud = new Path();
    private final Path moonMain = new Path();
    private final Path moonSmall = new Path();
    private final Path bolt = new Path();
    private final Path star = new Path();

    private Shader halo;
    private Shader cloudLight;
    private Shader cloudBack;
    private Shader cloudRain;
    private Shader cloudStorm;
    private Shader cloudShade;
    private Shader cloudHighlight;
    private Shader sunMain;
    private Shader sunSmall;
    private Shader sunMainGlow;
    private Shader sunSmallGlow;
    private Shader moonMainShade;
    private Shader moonSmallShade;
    private Shader moonGlow;
    private Shader boltShade;
    private int accent = 0xFFAFC4DC;
    private int category = Wmo.CLOUDY;
    private boolean day = true;

    WeatherIcon() {
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);

        cloud.moveTo(22f, 71f);
        cloud.cubicTo(13f, 71f, 6f, 64f, 6f, 55.5f);
        cloud.cubicTo(6f, 47.5f, 12.5f, 41f, 20.5f, 40.5f);
        cloud.cubicTo(23.5f, 30f, 33.5f, 22f, 45.5f, 22f);
        cloud.cubicTo(57.5f, 22f, 67f, 30f, 70f, 41f);
        cloud.cubicTo(80f, 40f, 88f, 47f, 88f, 56f);
        cloud.cubicTo(88f, 64.5f, 82f, 71f, 73f, 71f);
        cloud.close();

        moonMain.addCircle(50f, 48f, 19f, Path.Direction.CW);
        Path cut = new Path();
        cut.addCircle(58f, 41.5f, 15.6f, Path.Direction.CW);
        moonMain.op(cut, Path.Op.DIFFERENCE);

        moonSmall.addCircle(66f, 34f, 13.5f, Path.Direction.CW);
        Path cutSmall = new Path();
        cutSmall.addCircle(71.2f, 30.0f, 11.0f, Path.Direction.CW);
        moonSmall.op(cutSmall, Path.Op.DIFFERENCE);

        bolt.moveTo(52f, 58f);
        bolt.lineTo(42f, 75f);
        bolt.lineTo(50f, 75f);
        bolt.lineTo(45f, 92f);
        bolt.lineTo(60f, 70f);
        bolt.lineTo(52f, 70f);
        bolt.close();

        star.moveTo(0f, -1f);
        star.quadTo(0.18f, -0.18f, 1f, 0f);
        star.quadTo(0.18f, 0.18f, 0f, 1f);
        star.quadTo(-0.18f, 0.18f, -1f, 0f);
        star.quadTo(-0.18f, -0.18f, 0f, -1f);
        star.close();
    }

    void set(int category, boolean day, int accent) {
        this.category = category;
        this.day = day;
        this.accent = accent;
        buildShaders();
    }

    int accent() {
        return accent;
    }

    void draw(Canvas c, float cx, float cy, float size, float t) {
        c.save();
        c.translate(cx - size / 2f, cy - size / 2f);
        c.scale(size / 100f, size / 100f);

        fill.setShader(halo);
        fill.setAlpha(255);
        c.drawCircle(50f, 50f, 68f, fill);

        c.save();
        c.translate(0f, (float) Math.sin(t * 0.55f) * 2.0f);

        switch (category) {
            case Wmo.CLEAR:
                if (day) drawSun(c, 50f, 48f, 18f, t, true, true);
                else drawMoon(c, t, true);
                break;
            case Wmo.PARTLY:
                if (day) {
                    drawSun(c, 65f, 34f, 12.5f, t, true, false);
                    drawCloud(c, 7f, 14f, 0.82f, cloudLight, 255);
                } else {
                    drawMoon(c, t, false);
                    drawCloud(c, 7f, 14f, 0.82f, cloudLight, 255);
                }
                break;
            case Wmo.CLOUDY:
                drawCloud(c, -9f, -10f, 0.72f, cloudBack, 175);
                drawCloud(c, 2f, 3f, 0.9f, cloudLight, 255);
                break;
            case Wmo.FOG:
                drawCloud(c, 0f, -4f, 0.72f, cloudLight, 120);
                drawFog(c, t);
                break;
            case Wmo.DRIZZLE:
                drawCloud(c, 0f, -4f, 1f, cloudRain, 255);
                drawDrizzle(c, t);
                break;
            case Wmo.RAIN:
                drawCloud(c, 0f, -4f, 1f, cloudRain, 255);
                drawRain(c, t);
                break;
            case Wmo.SNOW:
                drawCloud(c, 0f, -4f, 1f, cloudLight, 255);
                drawSnow(c, t);
                break;
            case Wmo.THUNDER:
                drawCloud(c, 0f, -7f, 1f, cloudStorm, 255);
                drawThunder(c, t);
                break;
            default:
                drawCloud(c, 4f, 4f, 0.86f, cloudLight, 255);
                break;
        }

        c.restore();
        c.restore();
    }

    private void drawSun(Canvas c, float x, float y, float r, float t, boolean rays, boolean main) {
        fill.setShader(main ? sunMainGlow : sunSmallGlow);
        fill.setAlpha(255);
        c.drawCircle(x, y, r * (main ? 2.05f : 2.2f), fill);

        if (rays) {
            float rot = (float) Math.sin(t * 0.22f) * 4f;
            line.setStrokeCap(Paint.Cap.ROUND);
            for (int pass = 0; pass < 2; pass++) {
                line.setStrokeWidth(pass == 0 ? 7.5f : 3.4f);
                line.setColor(pass == 0 ? withAlpha(accent, 40) : 0xFFF4CE86);
                for (int i = 0; i < 8; i++) {
                    float a = (float) Math.toRadians(i * 45f + rot);
                    float inner = r * 1.48f;
                    float outer = inner + (i % 2 == 0 ? r * 0.62f : r * 0.44f);
                    c.drawLine(x + (float) Math.cos(a) * inner,
                            y + (float) Math.sin(a) * inner,
                            x + (float) Math.cos(a) * outer,
                            y + (float) Math.sin(a) * outer, line);
                }
            }
        }

        fill.setShader(main ? sunMain : sunSmall);
        fill.setAlpha(255);
        c.drawCircle(x, y, r, fill);
    }

    private void drawMoon(Canvas c, float t, boolean main) {
        float x = main ? 50f : 66f;
        float y = main ? 48f : 34f;
        float r = main ? 19f : 13.5f;

        fill.setShader(moonGlow);
        fill.setAlpha(255);
        c.drawCircle(x, y, r * 2.3f, fill);

        fill.setShader(main ? moonMainShade : moonSmallShade);
        c.drawPath(main ? moonMain : moonSmall, fill);

        if (main) {
            star(c, 26f, 30f, 2.6f, 0.55f + 0.35f * (float) Math.sin(t * 0.7f));
            star(c, 75f, 27f, 2.1f, 0.45f + 0.35f * (float) Math.sin(t * 0.8f + 1.7f));
            star(c, 70f, 68f, 1.8f, 0.4f + 0.3f * (float) Math.sin(t * 0.65f + 3.1f));
            star(c, 31f, 70f, 1.5f, 0.35f + 0.28f * (float) Math.sin(t * 0.9f + 4.4f));
        } else {
            star(c, 32f, 25f, 2.2f, 0.5f + 0.3f * (float) Math.sin(t * 0.75f));
            star(c, 82f, 56f, 1.7f, 0.4f + 0.3f * (float) Math.sin(t * 0.8f + 2.2f));
        }
    }

    private void star(Canvas c, float x, float y, float r, float alpha) {
        fill.setShader(null);
        fill.setColor(0xFFFFFFFF);
        fill.setAlpha((int) (255f * Math.max(0f, Math.min(1f, alpha))));
        c.save();
        c.translate(x, y);
        c.scale(r, r);
        c.drawPath(star, fill);
        c.restore();
    }

    private void drawCloud(Canvas c, float dx, float dy, float scale, Shader shader, int alpha) {
        c.save();
        c.translate(dx, dy);
        c.scale(scale, scale);

        fill.setShader(shader);
        fill.setAlpha(alpha);
        c.drawPath(cloud, fill);

        c.save();
        c.clipPath(cloud);
        fill.setShader(cloudShade);
        fill.setAlpha(alpha);
        c.drawRect(0f, 30f, 100f, 72f, fill);
        fill.setShader(cloudHighlight);
        fill.setAlpha(alpha);
        c.drawRect(0f, 0f, 100f, 72f, fill);
        c.restore();

        c.restore();
    }

    private void drawFog(Canvas c, float t) {
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeWidth(4.2f);
        for (int i = 0; i < 3; i++) {
            float sway = (float) Math.sin(t * 0.4f + i * 1.4f) * 3.5f;
            float y = 64f + i * 9f;
            float x1 = 17f + sway + (i == 1 ? -4f : 0f);
            float x2 = 83f + sway - (i == 2 ? 6f : 0f);
            line.setColor(withAlpha(0xFFE8F1F8, 130 - i * 12));
            c.drawLine(x1, y, x2, y, line);
        }
    }

    private void drawRain(Canvas c, float t) {
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeWidth(3.5f);
        for (int i = 0; i < 4; i++) {
            float phase = (t * 0.42f + i * 0.29f) % 1f;
            float x = 31f + i * 12.7f;
            float y = 72f + phase * 17f;
            int a = (int) (205f * (1f - phase * 0.58f));
            line.setColor(withAlpha(0xFF8CC5F0, a));
            c.drawLine(x, y, x - 1.1f, y + 6.4f, line);
        }
    }

    private void drawDrizzle(Canvas c, float t) {
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeWidth(2.6f);
        for (int i = 0; i < 4; i++) {
            float phase = (t * 0.5f + i * 0.25f) % 1f;
            float x = 34f + i * 11f;
            float y = 72f + phase * 10f;
            int a = (int) (165f * (1f - phase * 0.6f));
            line.setColor(withAlpha(0xFF9CCBEF, a));
            c.drawLine(x, y, x - 0.5f, y + 3.6f, line);
        }
    }

    private void drawSnow(Canvas c, float t) {
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeWidth(1.9f);
        for (int i = 0; i < 3; i++) {
            float phase = (t * 0.2f + i * 0.34f) % 1f;
            float x = 34f + i * 16f + (float) Math.sin(t * 0.5f + i * 2f) * 2.2f;
            float y = 73f + phase * 14f;
            float r = 4.4f;
            int a = (int) (220f * (1f - phase * 0.45f));
            line.setColor(withAlpha(0xFFF1F8FF, a));
            c.save();
            c.rotate(t * 22f + i * 45f, x, y);
            for (int arm = 0; arm < 3; arm++) {
                float ang = (float) Math.toRadians(arm * 60f);
                float dx = (float) Math.cos(ang) * r;
                float dy = (float) Math.sin(ang) * r;
                c.drawLine(x - dx, y - dy, x + dx, y + dy, line);
            }
            c.restore();
        }
    }

    private void drawThunder(Canvas c, float t) {
        float cycle = t % 6.2f;
        float flash = 0f;
        if (cycle > 5.05f && cycle < 5.18f) flash = 1f;
        if (cycle > 5.32f && cycle < 5.45f) flash = 0.8f;

        fill.setShader(boltShade);
        fill.setAlpha((int) (120f + 120f * flash));
        c.drawCircle(51f, 76f, 27f, fill);

        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setColor(withAlpha(0xFFFFD36A, (int) (80f + 120f * flash)));
        line.setStrokeWidth(9f);
        c.drawPath(bolt, line);

        fill.setShader(null);
        fill.setColor(flash > 0.5f ? 0xFFFFF6CE : 0xFFFFD36A);
        fill.setAlpha(255);
        c.drawPath(bolt, fill);

        line.setStrokeWidth(2.8f);
        for (int i = 0; i < 2; i++) {
            float phase = (t * 0.5f + i * 0.47f) % 1f;
            float x = 30f + i * 40f;
            float y = 72f + phase * 14f;
            line.setColor(withAlpha(0xFF8CC5F0, (int) (180f * (1f - phase * 0.6f))));
            c.drawLine(x, y, x - 0.8f, y + 5.4f, line);
        }
    }

    private void buildShaders() {
        halo = new RadialGradient(50f, 50f, 72f,
                new int[]{withAlpha(accent, 42), withAlpha(accent, 9), 0x00000000},
                new float[]{0f, 0.58f, 1f}, Shader.TileMode.CLAMP);

        cloudLight = new LinearGradient(0f, 20f, 0f, 72f,
                new int[]{0xFFFAFDFF, 0xFFB7CBE1}, null, Shader.TileMode.CLAMP);
        cloudBack = new LinearGradient(0f, 20f, 0f, 72f,
                new int[]{0xFFC3D3E3, 0xFF8FA6BC}, null, Shader.TileMode.CLAMP);
        cloudRain = new LinearGradient(0f, 20f, 0f, 72f,
                new int[]{0xFFEAF2FA, 0xFFA7C1D9}, null, Shader.TileMode.CLAMP);
        cloudStorm = new LinearGradient(0f, 20f, 0f, 72f,
                new int[]{0xFFDDE8F4, 0xFF8FA8C2}, null, Shader.TileMode.CLAMP);

        cloudShade = new LinearGradient(0f, 36f, 0f, 72f,
                new int[]{0x00000000, 0x26000000}, null, Shader.TileMode.CLAMP);
        cloudHighlight = new RadialGradient(30f, 25f, 45f,
                0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);

        sunMain = new RadialGradient(50f, 48f, 18f,
                new int[]{0xFFFFF6D8, 0xFFFFD182, 0xFFF2A94F},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        sunSmall = new RadialGradient(65f, 34f, 12.5f,
                new int[]{0xFFFFF6D8, 0xFFFFD182, 0xFFF2A94F},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        sunMainGlow = new RadialGradient(50f, 48f, 37f,
                new int[]{withAlpha(0xFFF6C66E, 62), withAlpha(0xFFF6C66E, 10), 0x00000000},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
        sunSmallGlow = new RadialGradient(65f, 34f, 27f,
                new int[]{withAlpha(0xFFF6C66E, 52), withAlpha(0xFFF6C66E, 8), 0x00000000},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);

        moonMainShade = new LinearGradient(50f, 29f, 50f, 67f,
                new int[]{0xFFFFFAE2, 0xFFD3E0F0}, null, Shader.TileMode.CLAMP);
        moonSmallShade = new LinearGradient(66f, 21f, 66f, 47f,
                new int[]{0xFFFFFAE2, 0xFFD3E0F0}, null, Shader.TileMode.CLAMP);
        moonGlow = new RadialGradient(50f, 48f, 45f,
                new int[]{withAlpha(0xFFC9D6F2, 55), 0x00C9D6F2},
                null, Shader.TileMode.CLAMP);

        boltShade = new RadialGradient(51f, 76f, 27f,
                new int[]{withAlpha(0xFFFFD36A, 95), 0x00FFD36A},
                null, Shader.TileMode.CLAMP);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }
}
