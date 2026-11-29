package tv.dumbtv.home;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import java.util.Random;

/**
 * Fond animé : image floue de l'appli sélectionnée qui "respire" (zoom et
 * dérive lents), fondu enchaîné entre deux applis, voiles sombres et
 * particules lumineuses qui montent doucement, comme sur PS5.
 */
class BackgroundView extends View {
    private static final int N = 46;

    private Bitmap cur, prev;
    private int curColor = Palette.FALLBACK, prevColor = Palette.FALLBACK;
    private float fade = 1f;
    private ValueAnimator fadeAnim;

    private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint solid = new Paint();
    private final Paint shadeH = new Paint(Paint.DITHER_FLAG);
    private final Paint shadeV = new Paint(Paint.DITHER_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dst = new RectF();

    private final long t0 = SystemClock.uptimeMillis();
    private long last = 0;
    private boolean running = true;

    private final float[] px = new float[N], py = new float[N], pr = new float[N],
            ps = new float[N], pa = new float[N], pp = new float[N];
    private final Random rnd = new Random();
    private final float d;
    private boolean partsReady = false;

    BackgroundView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        shadeH.setShader(new LinearGradient(0, 0, w, 0,
                new int[]{0xD0000000, 0x60000000, 0x10000000},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        shadeV.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{0x99000000, 0x00000000, 0x00000000, 0xEE000000},
                new float[]{0f, 0.28f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        for (int i = 0; i < N; i++) spawn(i, w, h, true);
        partsReady = true;
    }

    private void spawn(int i, int w, int h, boolean anywhere) {
        px[i] = rnd.nextFloat() * w;
        py[i] = anywhere ? rnd.nextFloat() * h : h + rnd.nextFloat() * 40 * d;
        pr[i] = (0.8f + rnd.nextFloat() * 2.6f) * d;
        ps[i] = 6f + rnd.nextFloat() * 18f;          // dp par seconde
        pa[i] = 25 + rnd.nextFloat() * 85;           // opacité max
        pp[i] = rnd.nextFloat() * 6.283f;            // phase
    }

    void setTarget(Bitmap b, int color) {
        if (b == cur) return;
        prev = cur;
        prevColor = curColor;
        cur = b;
        curColor = color;
        if (fadeAnim != null) fadeAnim.cancel();
        fade = 0f;
        fadeAnim = ValueAnimator.ofFloat(0f, 1f);
        fadeAnim.setDuration(800);
        fadeAnim.setInterpolator(new DecelerateInterpolator(1.6f));
        fadeAnim.addUpdateListener(a -> fade = (float) a.getAnimatedValue());
        fadeAnim.start();
        invalidate();
    }

    void setRunning(boolean r) {
        running = r;
        if (r) {
            last = 0;
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        long now = SystemClock.uptimeMillis();
        float t = (now - t0) / 1000f;
        float dt = last == 0 ? 0f : Math.min(0.05f, (now - last) / 1000f);
        last = now;

        float z = 1.14f + 0.05f * (float) Math.sin(t * 6.283f / 24f);
        float dx = (float) Math.sin(t * 6.283f / 31f) * w * 0.02f;
        float dy = (float) Math.cos(t * 6.283f / 37f) * h * 0.015f;

        layer(c, prev, prevColor, 255, z, dx, dy, w, h);
        layer(c, cur, curColor, Math.round(fade * 255), z, dx, dy, w, h);

        c.drawRect(0, 0, w, h, shadeH);
        c.drawRect(0, 0, w, h, shadeV);

        if (partsReady) {
            for (int i = 0; i < N; i++) {
                py[i] -= ps[i] * dt * d;
                px[i] += (float) Math.sin(t * 0.6f + pp[i]) * dt * d * 6f;
                if (py[i] < -20 * d) spawn(i, w, h, false);
                float tw = 0.55f + 0.45f * (float) Math.sin(t * 1.3f + pp[i] * 3f);
                dot.setColor(Color.argb(Math.round(pa[i] * tw), 255, 255, 255));
                c.drawCircle(px[i], py[i], pr[i], dot);
            }
        }

        if (running) postInvalidateOnAnimation();
    }

    private void layer(Canvas c, Bitmap b, int color, int alpha, float z, float dx, float dy, int w, int h) {
        if (alpha <= 0) return;
        solid.setColor(color);
        solid.setAlpha(alpha);
        c.drawRect(0, 0, w, h, solid);
        if (b == null || b.isRecycled()) return;
        c.save();
        c.translate(w / 2f + dx, h / 2f + dy);
        c.scale(z, z);
        float bw = b.getWidth(), bh = b.getHeight();
        float sc = Math.max(w / bw, h / bh);
        float ww = bw * sc, hh = bh * sc;
        dst.set(-ww / 2f, -hh / 2f, ww / 2f, hh / 2f);
        bmp.setAlpha(alpha);
        c.drawBitmap(b, null, dst, bmp);
        c.restore();
    }
}
