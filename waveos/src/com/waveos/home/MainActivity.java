package com.waveos.home;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Bundle;
import android.view.View;

/** WaveOS home screen: Apple Watch-style honeycomb of round icons, the wheel works like a Digital Crown. */
public class MainActivity extends WaveActivity {
    static final String[] NAMES = {"Music", "Favorites", "Photos", "Chess", "Clock", "Sync"};
    static final int[] COLORS = {0xFFFA2D48, 0xFFFF9500, 0xFF0FB5AE, 0xFF34C759, 0xFF3A3A3C, 0xFF0A84FF};

    private int selected;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        view = new Home(this);
        setContentView(view);
        Player.load(this); // start finding songs now so Music opens ready
        LockActivity.watchScreen(this);
    }

    @Override
    void onWheel(int step) {
        selected = Math.max(0, Math.min(NAMES.length - 1, selected + step));
        view.invalidate();
    }

    @Override
    void onSelect() {
        if (selected <= 1) {
            startActivity(new Intent(this, SongsActivity.class).putExtra(SongsActivity.FAVORITES, selected == 1));
        } else if (selected == 2) {
            startActivity(new Intent(this, PhotosActivity.class));
        } else if (selected == 3) {
            startActivity(new Intent(this, ChessActivity.class));
        } else if (selected == 5) {
            startActivity(new Intent(this, SyncActivity.class));
        } else {
            say(NAMES[selected] + " is coming soon"); // shortcut: Clock not built yet
        }
    }

    static int shade(int c, float f) {
        float t = f < 0 ? 0 : 255, a = Math.abs(f);
        return Color.rgb((int) (Color.red(c) + (t - Color.red(c)) * a),
                (int) (Color.green(c) + (t - Color.green(c)) * a),
                (int) (Color.blue(c) + (t - Color.blue(c)) * a));
    }

    class Home extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = Ui.stroke(), text = Ui.text();
        private final float[] scale = new float[NAMES.length];

        Home(Context c) {
            super(c);
            for (int i = 0; i < scale.length; i++) scale[i] = target(i);
        }

        private float target(int i) {
            return i == selected ? 1f : 0.74f;
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            Ui.background(c, w, h);
            Ui.status(c, getContext(), w, fill, line, text);

            // Honeycomb: 3 icons on top, 3 below shifted half a step.
            float step = 112, base = 50, cy0 = 128, cy1 = 222;
            boolean moving = false;
            for (int i = 0; i < NAMES.length; i++) {
                float t = target(i);
                scale[i] += (t - scale[i]) * 0.35f;
                if (Math.abs(t - scale[i]) > 0.005f) moving = true; else scale[i] = t;
            }
            // Draw the focused icon last so it sits on top.
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < NAMES.length; i++) {
                    if ((i == selected) != (pass == 1)) continue;
                    int row = i / 3;
                    float cx = w / 2f + (i % 3 - 1) * step + (row == 0 ? -step / 4 : step / 4);
                    drawIcon(c, i, cx, row == 0 ? cy0 : cy1, base * scale[i]);
                }
            }

            // Name of the focused app, or a short note.
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(22);
            text.setColor(message == null ? 0xFFFFFFFF : Ui.GRAY);
            c.drawText(message == null ? NAMES[selected] : message, w / 2f, h - 30, text);

            if (moving) postInvalidateOnAnimation();
        }

        private void drawIcon(Canvas c, int i, float cx, float cy, float r) {
            int col = COLORS[i];
            // Soft shadow: a few faint rings below the icon.
            fill.setShader(null);
            fill.setColor(Color.argb(28, 0, 0, 0));
            for (int k = 3; k >= 1; k--) c.drawCircle(cx, cy + r * 0.12f, r + k * 2.5f, fill);
            // Lit from the top left, like a ball, so it reads as 3D. Opaque paint, or the shadow's alpha fades it.
            fill.setColor(0xFFFFFFFF);
            fill.setShader(new RadialGradient(cx - r * 0.35f, cy - r * 0.45f, r * 1.7f,
                    new int[]{shade(col, 0.35f), col, shade(col, -0.45f)}, new float[]{0f, 0.45f, 1f},
                    Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r, fill);
            // Glass highlight across the top.
            fill.setShader(new LinearGradient(0, cy - r, 0, cy, 0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawOval(new RectF(cx - r * 0.72f, cy - r * 0.92f, cx + r * 0.72f, cy - r * 0.05f), fill);
            fill.setShader(null);
            if (i == selected) {
                line.setColor(0xFFFFFFFF);
                line.setStrokeWidth(3);
                c.drawCircle(cx, cy, r + 6, line);
            }
            drawGlyph(c, i, cx, cy, r / 6.5f);
        }

        private void drawGlyph(Canvas c, int i, float cx, float cy, float u) {
            fill.setColor(0xFFFFFFFF);
            line.setColor(0xFFFFFFFF);
            line.setStrokeWidth(u * 0.9f);
            Path p = new Path();
            switch (i) {
                case 0:
                    Ui.note(c, cx, cy, u, fill, line);
                    break;
                case 1:
                    Ui.heart(c, cx, cy, u, fill);
                    break;
                case 2: // sun over mountains
                    c.drawCircle(cx + u * 2, cy - u * 2, u * 1.1f, fill);
                    p.moveTo(cx - u * 4, cy + u * 3);
                    p.lineTo(cx - u * 1, cy - u * 1);
                    p.lineTo(cx + u * 1.5f, cy + u * 1.5f);
                    p.lineTo(cx + u * 2.5f, cy + u * 0.5f);
                    p.lineTo(cx + u * 4, cy + u * 3);
                    p.close();
                    c.drawPath(p, fill);
                    break;
                case 3: // snake and food
                    p.moveTo(cx - u * 3.5f, cy + u * 2.5f);
                    p.lineTo(cx - u * 3.5f, cy - u * 1.5f);
                    p.lineTo(cx + u * 1, cy - u * 1.5f);
                    p.lineTo(cx + u * 1, cy + u * 1.5f);
                    c.drawPath(p, line);
                    c.drawCircle(cx + u * 3.3f, cy + u * 2.5f, u * 0.8f, fill);
                    break;
                case 4: // clock
                    c.drawCircle(cx, cy, u * 4, fill);
                    line.setColor(COLORS[4]);
                    c.drawLine(cx, cy, cx, cy - u * 3, line);
                    c.drawLine(cx, cy, cx + u * 2.2f, cy, line);
                    line.setColor(0xFFFF9500);
                    line.setStrokeWidth(u * 0.4f);
                    c.drawLine(cx, cy, cx - u * 1.8f, cy + u * 2.6f, line);
                    break;
                case 5: // two curved arrows
                    RectF o = new RectF(cx - u * 3.2f, cy - u * 3.2f, cx + u * 3.2f, cy + u * 3.2f);
                    c.drawArc(o, 200, 130, false, line);
                    c.drawArc(o, 20, 130, false, line);
                    arrowHead(c, cx + u * 3.2f * (float) Math.cos(Math.toRadians(330)),
                            cy + u * 3.2f * (float) Math.sin(Math.toRadians(330)), u, 1);
                    arrowHead(c, cx + u * 3.2f * (float) Math.cos(Math.toRadians(150)),
                            cy + u * 3.2f * (float) Math.sin(Math.toRadians(150)), u, -1);
                    break;
            }
        }

        private void arrowHead(Canvas c, float x, float y, float u, int dir) {
            Path p = new Path();
            p.moveTo(x + dir * u * 0.3f, y + dir * u * 1.6f);
            p.lineTo(x - dir * u * 1.5f, y - dir * u * 0.2f);
            p.lineTo(x + dir * u * 1.2f, y - dir * u * 0.9f);
            p.close();
            c.drawPath(p, fill);
        }
    }
}
