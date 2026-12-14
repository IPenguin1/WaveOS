package com.waveos.home;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.text.format.DateFormat;
import java.util.Date;

/** Drawing shared by every WaveOS screen. */
final class Ui {
    static final int GRAY = 0xFF8E8E93, CELL = 0xFF1C1C1E;
    private static Bitmap bg;

    private Ui() {
    }

    static Paint text() {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFFFFFFF);
        p.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        return p;
    }

    static Paint stroke() {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        return p;
    }

    /** Near-black with faint waves, drawn once per size. */
    static void background(Canvas c, int w, int h) {
        if (bg == null || bg.getWidth() != w || bg.getHeight() != h) {
            bg = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas b = new Canvas(bg);
            b.drawColor(0xFF04070D);
            Paint p = stroke();
            p.setStrokeWidth(3);
            p.setColor(0xFF0B1A30);
            for (int y = 12; y < h + 24; y += 24) {
                Path path = new Path();
                path.moveTo(0, y);
                for (int x = 0; x < w; x += 40) {
                    path.quadTo(x + 10, y - 9, x + 20, y);
                    path.quadTo(x + 30, y + 9, x + 40, y);
                }
                b.drawPath(path, p);
            }
        }
        c.drawBitmap(bg, 0, 0, null);
    }

    /** Battery on the left, time on the right, like a watch. */
    static void status(Canvas c, Context ctx, int w, Paint fill, Paint line, Paint text) {
        int pct = -1;
        Intent b = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b != null && b.getIntExtra(BatteryManager.EXTRA_SCALE, 0) > 0) {
            pct = b.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        }
        line.setColor(GRAY);
        line.setStrokeWidth(2);
        c.drawRoundRect(new RectF(18, 14, 48, 30), 5, 5, line);
        fill.setShader(null);
        fill.setColor(pct >= 0 && pct <= 15 ? 0xFFFF453A : 0xFF34C759);
        c.drawRoundRect(new RectF(21, 17, 21 + 24 * Math.max(0, pct) / 100f, 27), 2, 2, fill);
        text.setTextAlign(Paint.Align.RIGHT);
        text.setTextSize(22);
        text.setColor(0xFFFFFFFF);
        c.drawText(DateFormat.getTimeFormat(ctx).format(new Date()), w - 18, 31, text);
    }

    static String fit(String s, Paint p, float max) {
        if (p.measureText(s) <= max) return s;
        int n = p.breakText(s, true, max - p.measureText("…"), null);
        return s.substring(0, Math.max(0, n)) + "…";
    }

    static String clock(int ms) {
        int s = Math.max(0, ms / 1000);
        return s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
    }

    static void heart(Canvas c, float cx, float cy, float u, Paint fill) {
        Path p = new Path();
        p.moveTo(cx, cy + u * 3.2f);
        p.cubicTo(cx - u * 5.5f, cy - u * 0.5f, cx - u * 2.5f, cy - u * 4.8f, cx, cy - u * 1.6f);
        p.cubicTo(cx + u * 2.5f, cy - u * 4.8f, cx + u * 5.5f, cy - u * 0.5f, cx, cy + u * 3.2f);
        c.drawPath(p, fill);
    }

    static void note(Canvas c, float cx, float cy, float u, Paint fill, Paint line) {
        line.setStrokeWidth(u * 0.9f);
        c.drawCircle(cx - u * 1.4f, cy + u * 2, u * 1.6f, fill);
        Path p = new Path();
        p.moveTo(cx, cy + u * 2);
        p.lineTo(cx, cy - u * 3.2f);
        p.lineTo(cx + u * 2.6f, cy - u * 2.2f);
        c.drawPath(p, line);
    }
}
