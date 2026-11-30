package tv.dumbtv.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.os.SystemClock;
import android.view.View;

/** La sphère animée de l'assistant (dégradé qui tourne, halo qui respire). */
final class Orb {
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix m = new Matrix();
    private float lcx = -1, lcy = -1, lr = -1;
    private SweepGradient sweep;
    private float phase = 0f;
    private long last = 0;

    Orb() {
        ring.setStyle(Paint.Style.STROKE);
    }

    /** speed : 1 au repos, ~3 quand l'IA réfléchit. */
    void draw(Canvas c, float cx, float cy, float r, float speed) {
        long now = SystemClock.uptimeMillis();
        float dt = last == 0 ? 0 : Math.min(0.05f, (now - last) / 1000f);
        last = now;
        phase += dt * speed;

        if (cx != lcx || cy != lcy || r != lr) {
            lcx = cx; lcy = cy; lr = r;
            glow.setShader(new RadialGradient(cx, cy, r * 1.9f,
                    new int[]{0x8855C8FF, 0x337C3AED, 0x00000000}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            sweep = new SweepGradient(cx, cy,
                    new int[]{0xFF7C3AED, 0xFF22D3EE, 0xFF34F5C5, 0xFFF472B6, 0xFF7C3AED}, null);
            body.setShader(sweep);
            shine.setShader(new RadialGradient(cx - r * 0.35f, cy - r * 0.4f, r * 0.95f,
                    new int[]{0xD9FFFFFF, 0x33FFFFFF, 0x00FFFFFF}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
        }
        float breathe = 1f + 0.05f * (float) Math.sin(phase * 2.2f);
        float rr = r * breathe;

        c.save();
        c.scale(1f + 0.12f * (float) Math.sin(phase * 1.6f), 1f + 0.12f * (float) Math.sin(phase * 1.6f), cx, cy);
        c.drawCircle(cx, cy, r * 1.9f, glow);
        c.restore();

        m.setRotate(phase * 70f, cx, cy);
        sweep.setLocalMatrix(m);
        c.drawCircle(cx, cy, rr, body);
        c.drawCircle(cx, cy, rr, shine);

        ring.setStrokeWidth(Math.max(1f, r * 0.06f));
        ring.setColor(0x55FFFFFF);
        c.drawCircle(cx, cy, rr, ring);
    }

    /** Version « vue » pour le panneau de l'assistant. */
    static class OrbView extends View {
        private final Orb orb = new Orb();
        private float speed = 1f, target = 1f;

        OrbView(Context c) { super(c); }

        void setThinking(boolean t) { target = t ? 3.2f : 1f; }

        @Override
        protected void onDraw(Canvas c) {
            speed += (target - speed) * 0.08f;
            float r = Math.min(getWidth(), getHeight()) * 0.30f;
            orb.draw(c, getWidth() / 2f, getHeight() / 2f, r, speed);
            if (isShown()) postInvalidateOnAnimation();
        }
    }
}
