package tv.dumbtv.home;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.DecelerateInterpolator;

/** Une tuile d'appli : fond dégradé, logo, reflet de verre, halo pulsé quand sélectionnée. */
class TileView extends View {
    final Home.AppEntry app;
    private final float S, m, rad;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gloss = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint flashP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final RectF tmp = new RectF();
    private final Path clip = new Path();

    private boolean sel = false;
    private float glow = 0f, shinePos = -2f, flash = 0f;
    private ValueAnimator pulse, shineAnim, flashAnim;

    TileView(Context c, Home.AppEntry a, float S, float m) {
        super(c);
        app = a;
        this.S = S;
        this.m = m;
        rad = S * 0.11f;
        r.set(m, m, m + S, m + S);
        clip.addRoundRect(r, rad, rad, Path.Direction.CW);
        fill.setShader(new LinearGradient(m, m, m + S, m + S,
                Palette.shift(a.color, 1.30f), Palette.shift(a.color, 0.50f), Shader.TileMode.CLAMP));
        gloss.setShader(new LinearGradient(0, m, 0, m + S * 0.55f,
                0x33FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        stroke.setStyle(Paint.Style.STROKE);
        shadow.setColor(Color.BLACK);
    }

    void setSelectedTile(boolean s) {
        if (s == sel) return;
        sel = s;
        if (s) {
            startPulse();
            startShine();
        } else {
            if (pulse != null) pulse.cancel();
            glow = 0f;
        }
        invalidate();
    }

    private void startPulse() {
        if (pulse != null) pulse.cancel();
        pulse = ValueAnimator.ofFloat(0f, 1f);
        pulse.setDuration(1500);
        pulse.setRepeatMode(ValueAnimator.REVERSE);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        pulse.setInterpolator(new AccelerateDecelerateInterpolator());
        pulse.addUpdateListener(an -> {
            glow = (float) an.getAnimatedValue();
            invalidate();
        });
        pulse.start();
    }

    private void startShine() {
        if (shineAnim != null) shineAnim.cancel();
        shineAnim = ValueAnimator.ofFloat(-0.7f, 1.7f);
        shineAnim.setStartDelay(200);
        shineAnim.setDuration(950);
        shineAnim.setInterpolator(new AccelerateDecelerateInterpolator());
        shineAnim.addUpdateListener(an -> {
            shinePos = (float) an.getAnimatedValue();
            invalidate();
        });
        shineAnim.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator x) {
                shinePos = -2f;
                invalidate();
            }
        });
        shineAnim.start();
    }

    /** Éclair blanc quand on lance l'appli. */
    void pressFlash() {
        if (flashAnim != null) flashAnim.cancel();
        flashAnim = ValueAnimator.ofFloat(1f, 0f);
        flashAnim.setDuration(500);
        flashAnim.setInterpolator(new DecelerateInterpolator());
        flashAnim.addUpdateListener(an -> {
            flash = (float) an.getAnimatedValue();
            invalidate();
        });
        flashAnim.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (pulse != null) pulse.cancel();
        if (shineAnim != null) shineAnim.cancel();
        if (flashAnim != null) flashAnim.cancel();
    }

    @Override
    protected void onDraw(Canvas c) {
        // Ombre douce sous la tuile (plusieurs couches translucides)
        for (int k = 4; k >= 1; k--) {
            float e = k * S * 0.012f;
            shadow.setAlpha(sel ? 22 : 14);
            tmp.set(r.left - e, r.top - e + S * 0.035f, r.right + e, r.bottom + e + S * 0.035f);
            c.drawRoundRect(tmp, rad + e, rad + e, shadow);
        }

        c.save();
        c.clipPath(clip);
        c.drawRect(r, fill);

        Drawable dr = app.banner != null ? app.banner : app.icon;
        if (dr != null) {
            if (app.banner != null) {
                int bw = dr.getIntrinsicWidth(), bh = dr.getIntrinsicHeight();
                if (bw <= 0 || bh <= 0) { bw = 16; bh = 9; }
                float w = S * 0.94f, hh = w * bh / bw;
                if (hh > S * 0.94f) { hh = S * 0.94f; w = hh * bw / bh; }
                int l = Math.round(m + (S - w) / 2f), t = Math.round(m + (S - hh) / 2f);
                dr.setBounds(l, t, Math.round(l + w), Math.round(t + hh));
            } else {
                float isz = S * 0.58f;
                int l = Math.round(m + (S - isz) / 2f), t = Math.round(m + (S - isz) / 2f);
                dr.setBounds(l, t, Math.round(l + isz), Math.round(t + isz));
            }
            dr.setAlpha(255);
            dr.draw(c);
        }

        // Reflet de verre en haut
        c.drawRect(m, m, m + S, m + S * 0.55f, gloss);

        // Bande de lumière qui traverse la tuile à la sélection
        if (shinePos > -1.5f) {
            float cx = m + shinePos * S;
            shine.setShader(new LinearGradient(cx - S * 0.35f, m, cx + S * 0.05f, m + S * 0.4f,
                    new int[]{0x00FFFFFF, 0x59FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
            c.drawRect(r, shine);
        }

        if (flash > 0f) {
            flashP.setColor(Color.argb(Math.round(flash * 130), 255, 255, 255));
            c.drawRect(r, flashP);
        }
        c.restore();

        if (sel) {
            // Halo pulsé
            for (int k = 4; k >= 1; k--) {
                stroke.setStrokeWidth(k * S * 0.02f);
                stroke.setColor(Color.argb(Math.round((10 + 12 * glow) * (5 - k) / 2f), 255, 255, 255));
                c.drawRoundRect(r, rad, rad, stroke);
            }
            // Contour blanc net
            float sw = S * 0.02f;
            stroke.setStrokeWidth(sw);
            stroke.setColor(Color.argb(Math.round(205 + 50 * glow), 255, 255, 255));
            tmp.set(r.left - sw * 0.8f, r.top - sw * 0.8f, r.right + sw * 0.8f, r.bottom + sw * 0.8f);
            c.drawRoundRect(tmp, rad + sw, rad + sw, stroke);
        }
    }
}
