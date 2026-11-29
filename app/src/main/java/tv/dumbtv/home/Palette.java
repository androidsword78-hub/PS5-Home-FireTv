package tv.dumbtv.home;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;

/** Couleur dominante d'une icône et fond flou "façon PS5". */
final class Palette {
    private Palette() {}

    static final int FALLBACK = 0xFF1B2A44;

    /** Couleur dominante (vive, ni trop sombre ni trop claire) d'un drawable. */
    static int dominant(Drawable dr) {
        if (dr == null) return FALLBACK;
        try {
            Bitmap b = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            dr.setBounds(0, 0, 24, 24);
            dr.draw(c);
            double r = 0, g = 0, bl = 0, wsum = 0;
            double ar = 0, ag = 0, ab = 0; int an = 0;
            float[] hsv = new float[3];
            for (int y = 0; y < 24; y++) {
                for (int x = 0; x < 24; x++) {
                    int p = b.getPixel(x, y);
                    if (Color.alpha(p) < 128) continue;
                    ar += Color.red(p); ag += Color.green(p); ab += Color.blue(p); an++;
                    Color.colorToHSV(p, hsv);
                    double w = hsv[1] * hsv[1] * hsv[2] + 0.001;
                    r += Color.red(p) * w; g += Color.green(p) * w; bl += Color.blue(p) * w; wsum += w;
                }
            }
            b.recycle();
            if (an == 0) return FALLBACK;
            int col;
            if (wsum > an * 0.02) col = Color.rgb((int) (r / wsum), (int) (g / wsum), (int) (bl / wsum));
            else col = Color.rgb((int) (ar / an), (int) (ag / an), (int) (ab / an));
            Color.colorToHSV(col, hsv);
            hsv[1] = Math.min(hsv[1], 0.85f);
            hsv[2] = Math.max(0.32f, Math.min(hsv[2], 0.70f));
            return Color.HSVToColor(hsv);
        } catch (Throwable t) {
            return FALLBACK;
        }
    }

    /** Éclaircit (>1) ou assombrit (<1) une couleur. */
    static int shift(int color, float factor) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[2] = Math.max(0f, Math.min(1f, hsv[2] * factor));
        return Color.HSVToColor(hsv);
    }

    /** Petite image très floue utilisée en grand dans le fond. */
    static Bitmap blur(Drawable dr, int color, boolean wide) {
        Bitmap big = Bitmap.createBitmap(96, 54, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(big);
        c.drawColor(color);
        if (dr != null) {
            try {
                if (wide) {
                    int iw = dr.getIntrinsicWidth(), ih = dr.getIntrinsicHeight();
                    if (iw <= 0 || ih <= 0) { iw = 16; ih = 9; }
                    float s = Math.max(96f / iw, 54f / ih);
                    int w = Math.round(iw * s), h = Math.round(ih * s);
                    dr.setBounds((96 - w) / 2, (54 - h) / 2, (96 - w) / 2 + w, (54 - h) / 2 + h);
                } else {
                    dr.setBounds(28, 7, 68, 47);
                }
                dr.draw(c);
            } catch (Throwable ignored) { }
        }
        Bitmap half = Bitmap.createScaledBitmap(big, 48, 27, true);
        Bitmap tiny = Bitmap.createScaledBitmap(half, 24, 14, true);
        big.recycle();
        half.recycle();
        return tiny;
    }
}
