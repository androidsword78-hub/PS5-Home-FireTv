package tv.dumbtv.home;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

/** Fonds néon animés, générés en code : ville, synthwave, aurore, galaxie. */
class NeonBackground extends View {
    static final String[] NAMES = {"Ville néon", "Synthwave", "Aurore boréale", "Galaxie"};

    private int decor = 0;
    private float dim = 0f;
    private ValueAnimator dimAnim;
    private boolean running = true;
    private final long t0 = SystemClock.uptimeMillis();
    private long last = 0;
    private final float d;
    private int W, H;
    private final Random rnd = new Random(7);

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sky = new Paint(Paint.DITHER_FLAG);
    private final Paint vignette = new Paint(Paint.DITHER_FLAG);
    private final Paint bottomShade = new Paint(Paint.DITHER_FLAG);
    private final Paint topShade = new Paint(Paint.DITHER_FLAG);
    private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint glowA = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowB = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fog = new Paint(Paint.DITHER_FLAG);
    private final Path path = new Path();

    // étoiles
    private static final int NS = 170;
    private final float[] sx = new float[NS], sy = new float[NS], sr = new float[NS], sp = new float[NS];
    // pluie
    private static final int NR = 110;
    private final float[] rx = new float[NR], ry = new float[NR], rl = new float[NR], rv = new float[NR];
    // galaxie
    private static final int NG = 460;
    private final float[] ga = new float[NG], gd = new float[NG], gs = new float[NG];
    private final int[] gc = new int[NG];
    // voitures volantes
    private final float[] cx = new float[4], cy = new float[4], cv = new float[4];

    private Bitmap[] city;
    private final float[] citySpeed = {5f, 11f, 20f};
    private Bitmap sun;
    private Path mountains1, mountains2;

    NeonBackground(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
    }

    int getDecor() { return decor; }

    void setDecor(int dc, boolean animate) {
        final int target = ((dc % NAMES.length) + NAMES.length) % NAMES.length;
        if (!animate || W == 0) {
            decor = target;
            buildSky();
            invalidate();
            return;
        }
        if (dimAnim != null) dimAnim.cancel();
        dimAnim = ValueAnimator.ofFloat(0f, 1f, 0f);
        dimAnim.setDuration(900);
        final boolean[] switched = {false};
        dimAnim.addUpdateListener(a -> {
            dim = (float) a.getAnimatedValue();
            if (!switched[0] && a.getAnimatedFraction() >= 0.5f) {
                switched[0] = true;
                decor = target;
                buildSky();
            }
        });
        dimAnim.start();
    }

    void setRunning(boolean r) {
        running = r;
        if (r) {
            last = 0;
            invalidate();
        }
    }

    // ------------------------------------------------------------------ préparation

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        W = w;
        H = h;
        if (w == 0 || h == 0) return;
        for (int i = 0; i < NS; i++) {
            sx[i] = rnd.nextFloat() * w;
            sy[i] = rnd.nextFloat() * h * 0.6f;
            sr[i] = (0.5f + rnd.nextFloat() * 1.4f) * d;
            sp[i] = rnd.nextFloat() * 6.28f;
        }
        for (int i = 0; i < NR; i++) {
            rx[i] = rnd.nextFloat() * w;
            ry[i] = rnd.nextFloat() * h;
            rl[i] = (10 + rnd.nextFloat() * 18) * d;
            rv[i] = (420 + rnd.nextFloat() * 380) * d;
        }
        int[] pal = {0xFFB794FF, 0xFF7DD3FC, 0xFFF0ABFC, 0xFFFFFFFF, 0xFF93C5FD, 0xFFFDA4AF};
        for (int i = 0; i < NG; i++) {
            int arm = i % 3;
            gd[i] = (float) Math.pow(rnd.nextFloat(), 0.7f);
            ga[i] = arm * 2.094f + (rnd.nextFloat() - 0.5f) * 0.8f;
            gs[i] = (0.6f + rnd.nextFloat() * 1.8f) * d;
            gc[i] = pal[rnd.nextInt(pal.length)];
        }
        for (int i = 0; i < 4; i++) resetCar(i, true);

        vignette.setShader(new RadialGradient(w / 2f, h * 0.45f, Math.max(w, h) * 0.75f,
                new int[]{0x00000000, 0x00000000, 0xAA000000}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        bottomShade.setShader(new LinearGradient(0, h * 0.38f, 0, h,
                new int[]{0x00000000, 0x99000000, 0xE6000000}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        topShade.setShader(new LinearGradient(0, 0, 0, h * 0.25f, 0x99000000, 0x00000000, Shader.TileMode.CLAMP));

        buildCity();
        buildSun();
        buildMountains();
        buildSky();
    }

    private void resetCar(int i, boolean anywhere) {
        cv[i] = (rnd.nextBoolean() ? 1 : -1) * (40 + rnd.nextFloat() * 70) * d;
        cy[i] = H * (0.18f + rnd.nextFloat() * 0.22f);
        cx[i] = anywhere ? rnd.nextFloat() * W : (cv[i] > 0 ? -40 * d : W + 40 * d);
    }

    private void buildSky() {
        if (H == 0) return;
        switch (decor) {
            case 0:
                sky.setShader(new LinearGradient(0, 0, 0, H,
                        new int[]{0xFF04030F, 0xFF140A36, 0xFF3A0F5C, 0xFFB0206E, 0xFF1A0726},
                        new float[]{0f, 0.35f, 0.55f, 0.68f, 0.8f}, Shader.TileMode.CLAMP));
                glowA.setShader(new RadialGradient(W * 0.72f, H * 0.30f, H * 0.32f,
                        new int[]{0x99FF4FD8, 0x33A855F7, 0x00000000}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
                fog.setShader(new LinearGradient(0, H * 0.52f, 0, H * 0.78f,
                        new int[]{0x00FF5FC8, 0x44FF5FC8, 0x00FF5FC8}, null, Shader.TileMode.CLAMP));
                break;
            case 1:
                sky.setShader(new LinearGradient(0, 0, 0, H * 0.6f,
                        new int[]{0xFF0D0221, 0xFF261447, 0xFF7A1A6B, 0xFFFF3864},
                        new float[]{0f, 0.45f, 0.8f, 1f}, Shader.TileMode.CLAMP));
                glowA.setShader(new RadialGradient(W / 2f, H * 0.48f, H * 0.42f,
                        new int[]{0x88FF2E97, 0x22FF8A3D, 0x00000000}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
                break;
            case 2:
                sky.setShader(new LinearGradient(0, 0, 0, H,
                        new int[]{0xFF01030B, 0xFF041227, 0xFF07243A, 0xFF0B1F2E},
                        new float[]{0f, 0.4f, 0.75f, 1f}, Shader.TileMode.CLAMP));
                break;
            default:
                sky.setShader(new LinearGradient(0, 0, 0, H, 0xFF020108, 0xFF0A0420, Shader.TileMode.CLAMP));
                glowA.setShader(new RadialGradient(W * 0.32f, H * 0.38f, H * 0.6f,
                        new int[]{0x55C026D3, 0x00000000}, null, Shader.TileMode.CLAMP));
                glowB.setShader(new RadialGradient(W * 0.7f, H * 0.6f, H * 0.55f,
                        new int[]{0x553B82F6, 0x00000000}, null, Shader.TileMode.CLAMP));
        }
    }

    private void buildCity() {
        int lh = Math.round(H * 0.62f);
        city = new Bitmap[3];
        int[] body = {0xFF221447, 0xFF150B30, 0xFF090614};
        int[][] win = {{0x6639E1FF, 0x55FF4FD8, 0x44FFCF6B}, {0x9939E1FF, 0x88FF4FD8, 0x77FFCF6B}, {0xCC39E1FF, 0xBBFF4FD8, 0xAAFFCF6B}};
        float[][] hr = {{0.30f, 0.62f}, {0.22f, 0.50f}, {0.12f, 0.36f}};
        for (int L = 0; L < 3; L++) {
            Bitmap b = Bitmap.createBitmap(W, lh, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG);
            Paint wp = new Paint();
            float x = -rnd.nextFloat() * 40 * d;
            while (x < W) {
                float bw = (28 + rnd.nextFloat() * (L == 2 ? 70 : 50)) * d;
                float bh = lh * (hr[L][0] + rnd.nextFloat() * (hr[L][1] - hr[L][0]));
                for (int pass = 0; pass < 2; pass++) {
                    float ox = pass == 0 ? x : x - W;
                    if (pass == 1 && x + bw <= W) break;
                    float top = lh - bh;
                    bp.setColor(body[L]);
                    c.drawRect(ox, top, ox + bw, lh, bp);
                    // antenne
                    if (rnd.nextFloat() < 0.25f) c.drawRect(ox + bw * 0.45f, top - 14 * d, ox + bw * 0.5f, top, bp);
                    // fenêtres
                    float cs = (L == 2 ? 6f : 4.5f) * d, gap = cs * 0.9f;
                    for (float wy = top + gap; wy < lh - gap; wy += cs + gap) {
                        for (float wx = ox + gap; wx < ox + bw - cs; wx += cs + gap) {
                            if (rnd.nextFloat() < 0.42f) {
                                wp.setColor(win[L][rnd.nextInt(3)]);
                                c.drawRect(wx, wy, wx + cs, wy + cs * 0.8f, wp);
                            }
                        }
                    }
                    // enseigne néon verticale
                    if (L >= 1 && rnd.nextFloat() < 0.35f) {
                        int nc = rnd.nextBoolean() ? 0xFFFF4FD8 : 0xFF39E1FF;
                        float sxx = ox + bw * 0.15f, sh = bh * 0.35f, st = top + bh * 0.12f;
                        wp.setColor((nc & 0x00FFFFFF) | 0x44000000);
                        c.drawRect(sxx - 3 * d, st - 3 * d, sxx + 7 * d, st + sh + 3 * d, wp);
                        wp.setColor(nc);
                        c.drawRect(sxx, st, sxx + 4 * d, st + sh, wp);
                    }
                    // bord lumineux du toit
                    if (L == 2 && rnd.nextFloat() < 0.5f) {
                        wp.setColor(0x99FF4FD8);
                        c.drawRect(ox, top, ox + bw, top + 1.5f * d, wp);
                    }
                }
                x += bw + (L == 0 ? 2 : 6) * d * rnd.nextFloat();
            }
            city[L] = b;
        }
    }

    private void buildSun() {
        int s = Math.round(H * 0.36f);
        sun = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(sun);
        Paint sp2 = new Paint(Paint.ANTI_ALIAS_FLAG);
        sp2.setShader(new LinearGradient(0, 0, 0, s, 0xFFFFE259, 0xFFFF2E97, Shader.TileMode.CLAMP));
        c.drawCircle(s / 2f, s / 2f, s / 2f, sp2);
        Paint clear = new Paint();
        clear.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        for (int i = 0; i < 7; i++) {
            float y = s * (0.55f + i * 0.065f);
            float th = s * (0.008f + i * 0.006f);
            c.drawRect(0, y, s, y + th, clear);
        }
    }

    private void buildMountains() {
        mountains1 = ridge(H * 0.60f, H * 0.12f, 9);
        mountains2 = ridge(H * 0.60f, H * 0.07f, 15);
    }

    private Path ridge(float base, float amp, int peaks) {
        Path pa = new Path();
        pa.moveTo(0, base);
        float step = (float) W / peaks;
        for (int i = 0; i <= peaks; i++) {
            float x = i * step;
            float y = base - amp * (0.35f + rnd.nextFloat() * 0.65f);
            pa.lineTo(x - step * 0.5f, y);
            pa.lineTo(x, base - amp * 0.15f * rnd.nextFloat());
        }
        pa.lineTo(W, base);
        pa.close();
        return pa;
    }

    // ------------------------------------------------------------------ dessin

    @Override
    protected void onDraw(Canvas c) {
        if (W == 0) return;
        long now = SystemClock.uptimeMillis();
        float t = (now - t0) / 1000f;
        float dt = last == 0 ? 0f : Math.min(0.05f, (now - last) / 1000f);
        last = now;

        switch (decor) {
            case 0: drawCity(c, t, dt); break;
            case 1: drawSynth(c, t); break;
            case 2: drawAurora(c, t); break;
            default: drawGalaxy(c, t);
        }

        c.drawRect(0, 0, W, H, topShade);
        c.drawRect(0, 0, W, H, bottomShade);
        c.drawRect(0, 0, W, H, vignette);
        if (dim > 0.001f) {
            p.setShader(null);
            p.setColor(Color.argb(Math.round(dim * 255), 0, 0, 0));
            c.drawRect(0, 0, W, H, p);
        }
        if (running) postInvalidateOnAnimation();
    }

    private void stars(Canvas c, float t, float maxY) {
        p.setShader(null);
        for (int i = 0; i < NS; i++) {
            if (sy[i] > maxY) continue;
            float tw = 0.45f + 0.55f * (float) Math.sin(t * 1.7f + sp[i]);
            p.setColor(Color.argb(Math.round(40 + 170 * tw), 255, 255, 255));
            c.drawCircle(sx[i], sy[i], sr[i], p);
        }
    }

    private void drawCity(Canvas c, float t, float dt) {
        c.drawRect(0, 0, W, H, sky);
        stars(c, t, H * 0.4f);
        c.drawCircle(W * 0.72f, H * 0.30f, H * 0.32f, glowA);
        p.setShader(null);
        p.setColor(0xFFFFD6F2);
        c.drawCircle(W * 0.72f, H * 0.30f, H * 0.07f, p);

        // voitures volantes
        for (int i = 0; i < 4; i++) {
            cx[i] += cv[i] * dt;
            if (cx[i] < -60 * d || cx[i] > W + 60 * d) resetCar(i, false);
            float dir = Math.signum(cv[i]);
            line.setStrokeWidth(2 * d);
            line.setShader(null);
            line.setColor(0x55FF9AE6);
            c.drawLine(cx[i] - dir * 30 * d, cy[i], cx[i], cy[i], line);
            p.setColor(0xFFFFE3F7);
            c.drawCircle(cx[i], cy[i], 2.2f * d, p);
        }

        int lh = city[0].getHeight();
        float top = H - lh;
        for (int L = 0; L < 3; L++) {
            float off = (t * citySpeed[L] * d) % W;
            c.drawBitmap(city[L], -off, top, bmp);
            c.drawBitmap(city[L], W - off, top, bmp);
            if (L == 0) {
                c.save();
                c.translate((float) Math.sin(t * 0.15f) * W * 0.05f, 0);
                c.drawRect(-W * 0.1f, H * 0.5f, W * 1.1f, H * 0.8f, fog);
                c.restore();
            }
        }

        // pluie
        line.setStrokeWidth(1.1f * d);
        line.setColor(0x40BFD9FF);
        for (int i = 0; i < NR; i++) {
            ry[i] += rv[i] * dt;
            rx[i] -= rv[i] * dt * 0.18f;
            if (ry[i] > H) { ry[i] = -rl[i]; rx[i] = rnd.nextFloat() * W * 1.2f; }
            c.drawLine(rx[i], ry[i], rx[i] - rl[i] * 0.18f, ry[i] + rl[i], line);
        }
    }

    private void drawSynth(Canvas c, float t) {
        float hz = H * 0.60f;
        c.drawRect(0, 0, W, hz, sky);
        stars(c, t, hz * 0.6f);
        c.drawCircle(W / 2f, H * 0.48f, H * 0.42f, glowA);
        int s = sun.getWidth();
        float bob = (float) Math.sin(t * 0.4f) * 4 * d;
        c.drawBitmap(sun, W / 2f - s / 2f, hz - s * 0.78f + bob, bmp);

        p.setShader(null);
        p.setColor(0xFF2A0B4A);
        c.drawPath(mountains1, p);
        p.setColor(0xFF180630);
        c.drawPath(mountains2, p);
        line.setShader(null);
        line.setStrokeWidth(1.5f * d);
        line.setColor(0x88FF4FD8);
        c.drawPath(mountains2, line);

        // sol + grille en perspective
        p.setShader(new LinearGradient(0, hz, 0, H, 0xFF12002A, 0xFF2A0445, Shader.TileMode.CLAMP));
        c.drawRect(0, hz, W, H, p);
        p.setShader(null);
        float phase = (t * 0.55f) % 1f;
        int N = 14;
        for (int k = 0; k < N; k++) {
            float z = (k + phase) / N;
            float y = hz + (H - hz) * z * z;
            int a = Math.round(40 + 180 * z);
            line.setStrokeWidth((1f + 2f * z) * d);
            line.setColor(Color.argb(a, 255, 46, 214));
            c.drawLine(0, y, W, y, line);
        }
        for (int j = -14; j <= 14; j++) {
            float xb = W / 2f + j * W * 0.09f;
            float xt = W / 2f + j * W * 0.012f;
            line.setStrokeWidth(1.4f * d);
            line.setColor(0x99FF2ED6);
            c.drawLine(xt, hz, xb, H, line);
        }
        // reflet de l'horizon
        line.setStrokeWidth(2.5f * d);
        line.setColor(0xDDFF7AE0);
        c.drawLine(0, hz, W, hz, line);
    }

    private void drawAurora(Canvas c, float t) {
        c.drawRect(0, 0, W, H, sky);
        stars(c, t, H * 0.6f);
        int[] cols = {0xFF3DFFA8, 0xFF2DE2E6, 0xFFB26BFF};
        for (int k = 0; k < 3; k++) {
            float base = H * (0.18f + k * 0.09f);
            float thick = H * (0.20f - k * 0.03f);
            int col = cols[k];
            p.setShader(new LinearGradient(0, base - H * 0.06f, 0, base + thick,
                    new int[]{(col & 0x00FFFFFF), (col & 0x00FFFFFF) | 0x88000000, (col & 0x00FFFFFF)},
                    new float[]{0f, 0.25f, 1f}, Shader.TileMode.CLAMP));
            path.reset();
            int steps = 48;
            float sw = (float) W / steps;
            for (int i = 0; i <= steps; i++) {
                float x = i * sw;
                float y = base + H * 0.05f * (float) Math.sin(x * 0.004f / d + t * (0.35f + 0.1f * k) + k)
                        + H * 0.025f * (float) Math.sin(x * 0.011f / d - t * 0.6f);
                if (i == 0) path.moveTo(x, y);
                else path.lineTo(x, y);
            }
            for (int i = steps; i >= 0; i--) {
                float x = i * sw;
                float y = base + thick + H * 0.03f * (float) Math.sin(x * 0.006f / d + t * 0.4f + k * 2);
                path.lineTo(x, y);
            }
            path.close();
            c.drawPath(path, p);
        }
        p.setShader(null);
        // montagnes et lac
        p.setColor(0xFF030A12);
        c.drawPath(mountains1, p);
        p.setColor(0xFF02060C);
        c.drawRect(0, H * 0.60f, W, H, p);
        p.setShader(new LinearGradient(0, H * 0.60f, 0, H * 0.75f, 0x332DE2E6, 0x002DE2E6, Shader.TileMode.CLAMP));
        c.drawRect(0, H * 0.60f, W, H * 0.75f, p);
        p.setShader(null);
    }

    private void drawGalaxy(Canvas c, float t) {
        c.drawRect(0, 0, W, H, sky);
        c.save();
        c.translate((float) Math.sin(t * 0.1f) * 30 * d, (float) Math.cos(t * 0.08f) * 20 * d);
        c.drawCircle(W * 0.32f, H * 0.38f, H * 0.6f, glowA);
        c.drawCircle(W * 0.7f, H * 0.6f, H * 0.55f, glowB);
        c.restore();
        stars(c, t, H);

        float gx = W * 0.62f, gy = H * 0.40f, R = H * 0.55f;
        p.setShader(new RadialGradient(gx, gy, R * 0.35f, new int[]{0xCCFFF1FF, 0x44C084FC, 0x00000000},
                new float[]{0f, 0.35f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(gx, gy, R * 0.35f, p);
        p.setShader(null);
        for (int i = 0; i < NG; i++) {
            float dist = gd[i];
            float ang = ga[i] + dist * 3.2f + t * (0.05f + 0.12f * (1f - dist));
            float x = gx + (float) Math.cos(ang) * dist * R;
            float y = gy + (float) Math.sin(ang) * dist * R * 0.42f;
            float tw = 0.6f + 0.4f * (float) Math.sin(t * 2f + i);
            p.setColor((gc[i] & 0x00FFFFFF) | (Math.round(200 * tw * (1.1f - dist)) << 24));
            c.drawCircle(x, y, gs[i], p);
        }
    }
}
