package tv.dumbtv.home;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * Une carte de l'écran d'accueil.
 * ASSIST : la grande pastille « Assistant IA » avec la sphère animée.
 * SMALL  : raccourci (Reprendre, Décor, Wi-Fi, Réglages).
 * FAV    : grande carte d'appli favorite.
 * ICON   : petite icône de la ligne « Toutes les applis ».
 */
class Card extends View {
    static final int ASSIST = 0, SMALL = 1, FAV = 2, ICON = 3;

    final int type;
    final float w, h, m;
    String id;          // paquet de l'appli ou identifiant du raccourci
    String title = "", sub = "", emoji;
    Drawable icon, banner;
    int accent = 0xFF7C3AED;

    private final float d, rad;
    private boolean focused = false;
    private float glow = 0f;
    private ValueAnimator glowAnim;
    private final Orb orb;

    private final RectF r = new RectF();
    private final RectF tmp = new RectF();
    private final Path clip = new Path();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glass = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glassHi = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gloss = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tTitle = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tSub = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tEmoji = new TextPaint(Paint.ANTI_ALIAS_FLAG);

    Card(Context c, int type, float w, float h, float m) {
        super(c);
        this.type = type;
        this.w = w;
        this.h = h;
        this.m = m;
        d = c.getResources().getDisplayMetrics().density;
        float sd = c.getResources().getDisplayMetrics().scaledDensity;
        rad = type == ASSIST ? h / 2f : (type == SMALL ? 16 * d : 12 * d);
        r.set(m, m, m + w, m + h);
        clip.addRoundRect(r, rad, rad, Path.Direction.CW);
        orb = type == ASSIST ? new Orb() : null;

        glass.setShader(new LinearGradient(0, m, 0, m + h, 0x30FFFFFF, 0x12FFFFFF, Shader.TileMode.CLAMP));
        glassHi.setShader(new LinearGradient(0, m, 0, m + h, 0x55FFFFFF, 0x22FFFFFF, Shader.TileMode.CLAMP));
        gloss.setShader(new LinearGradient(0, m, 0, m + h * 0.5f, 0x30FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        stroke.setStyle(Paint.Style.STROKE);

        tTitle.setColor(Color.WHITE);
        tTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tTitle.setTextSize((type == ASSIST ? 15 : 11) * sd);
        tSub.setColor(0xB3FFFFFF);
        tSub.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        tSub.setTextSize((type == ASSIST ? 10.5f : 9.5f) * sd);
        tEmoji.setTextSize(22 * sd);
        tEmoji.setTextAlign(Paint.Align.CENTER);
        setOutlineProvider(null);
    }

    void setAccent(int color) {
        accent = color;
        fill.setShader(new LinearGradient(m, m, m + w, m + h,
                Palette.shift(color, 1.25f), Palette.shift(color, 0.55f), Shader.TileMode.CLAMP));
        invalidate();
    }

    boolean isFocusedCard() { return focused; }

    void setFocusedCard(boolean f, boolean anim) {
        if (f == focused && anim) return;
        focused = f;
        float s = f ? (type == ICON ? 1.18f : type == FAV ? 1.08f : 1.10f) : 1f;
        setPivotX(m + w / 2f);
        setPivotY(m + h / 2f);
        setTranslationZ(f ? 10f : 0f);
        if (glowAnim != null) glowAnim.cancel();
        if (anim) {
            animate().scaleX(s).scaleY(s).setStartDelay(0).setDuration(230)
                    .setInterpolator(new DecelerateInterpolator(2f)).start();
            glowAnim = ValueAnimator.ofFloat(glow, f ? 1f : 0f);
            glowAnim.setDuration(260);
            glowAnim.addUpdateListener(a -> {
                glow = (float) a.getAnimatedValue();
                invalidate();
            });
            glowAnim.start();
        } else {
            setScaleX(s);
            setScaleY(s);
            glow = f ? 1f : 0f;
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        // Halo néon de la carte sélectionnée
        if (glow > 0.01f) {
            int gc = type == ASSIST || type == SMALL ? 0xFF8FB8FF : Palette.shift(accent, 1.5f);
            for (int k = 3; k >= 1; k--) {
                float e = k * 2.6f * d;
                tmp.set(r.left - e, r.top - e, r.right + e, r.bottom + e);
                stroke.setStrokeWidth(2.4f * d);
                stroke.setColor(Color.argb(Math.round(glow * (70 - k * 18)), Color.red(gc), Color.green(gc), Color.blue(gc)));
                c.drawRoundRect(tmp, rad + e, rad + e, stroke);
            }
        }

        c.save();
        c.clipPath(clip);
        switch (type) {
            case ASSIST:
            case SMALL:
                c.drawRect(r, focused ? glassHi : glass);
                break;
            default:
                c.drawRect(r, fill);
        }
        drawContent(c);
        c.drawRect(m, m, m + w, m + h * 0.5f, gloss);
        c.restore();

        // Contour
        stroke.setStrokeWidth((focused ? 2f : 1f) * d);
        stroke.setColor(focused ? Color.argb(Math.round(150 + 105 * glow), 255, 255, 255) : 0x33FFFFFF);
        c.drawRoundRect(r, rad, rad, stroke);

        if (type == ASSIST && isShown()) postInvalidateOnAnimation();
    }

    private void drawContent(Canvas c) {
        float cx = m + w / 2f;
        switch (type) {
            case ASSIST: {
                float orbR = h * 0.30f;
                orb.draw(c, m + h / 2f, m + h / 2f, orbR, focused ? 1.8f : 1f);
                float tx = m + h * 0.95f;
                float avail = w - (tx - m) - 10 * d;
                c.drawText(TextUtils.ellipsize(title, tTitle, avail, TextUtils.TruncateAt.END).toString(),
                        tx, m + h * 0.47f, tTitle);
                c.drawText(TextUtils.ellipsize(sub, tSub, avail, TextUtils.TruncateAt.END).toString(),
                        tx, m + h * 0.47f + tSub.getTextSize() * 1.45f, tSub);
                break;
            }
            case SMALL: {
                float iconCy = m + h * 0.40f;
                if (icon != null) {
                    int s = Math.round(h * 0.40f);
                    icon.setBounds(Math.round(cx - s / 2f), Math.round(iconCy - s / 2f),
                            Math.round(cx + s / 2f), Math.round(iconCy + s / 2f));
                    icon.draw(c);
                } else if (emoji != null) {
                    c.drawText(emoji, cx, iconCy + tEmoji.getTextSize() * 0.36f, tEmoji);
                }
                tSub.setTextAlign(Paint.Align.CENTER);
                c.drawText(TextUtils.ellipsize(title, tSub, w - 8 * d, TextUtils.TruncateAt.END).toString(),
                        cx, m + h - 9 * d, tSub);
                tSub.setTextAlign(Paint.Align.LEFT);
                break;
            }
            case FAV: {
                if (banner != null) {
                    int bw = banner.getIntrinsicWidth(), bh = banner.getIntrinsicHeight();
                    if (bw <= 0 || bh <= 0) { bw = 16; bh = 9; }
                    float ww = w, hh = ww * bh / bw;
                    if (hh < h) { hh = h; ww = hh * bw / bh; }
                    int l = Math.round(cx - ww / 2f), t = Math.round(m + h / 2f - hh / 2f);
                    banner.setBounds(l, t, Math.round(l + ww), Math.round(t + hh));
                    banner.draw(c);
                } else if (icon != null) {
                    int s = Math.round(h * 0.46f);
                    float cy = m + h * 0.42f;
                    icon.setBounds(Math.round(cx - s / 2f), Math.round(cy - s / 2f),
                            Math.round(cx + s / 2f), Math.round(cy + s / 2f));
                    icon.draw(c);
                    tSub.setTextAlign(Paint.Align.CENTER);
                    tSub.setColor(Color.WHITE);
                    c.drawText(TextUtils.ellipsize(title, tSub, w - 10 * d, TextUtils.TruncateAt.END).toString(),
                            cx, m + h - 8 * d, tSub);
                    tSub.setColor(0xB3FFFFFF);
                    tSub.setTextAlign(Paint.Align.LEFT);
                }
                break;
            }
            case ICON: {
                if (icon != null) {
                    int s = Math.round(h * 0.68f);
                    float cy = m + h / 2f;
                    icon.setBounds(Math.round(cx - s / 2f), Math.round(cy - s / 2f),
                            Math.round(cx + s / 2f), Math.round(cy + s / 2f));
                    icon.draw(c);
                }
                break;
            }
        }
    }
}
