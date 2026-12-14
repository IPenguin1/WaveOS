package com.waveos.home;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.BatteryManager;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.View;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/** Lock screen with watch faces. Wheel = change face, middle = unlock, hold middle = change color. */
public class LockActivity extends WaveActivity {
    static final int[] ACCENTS = {0xFFFF9500, 0xFFFA2D48, 0xFF0FB5AE, 0xFF34C759, 0xFF0A84FF, 0xFFFFD60A, 0xFFFFFFFF};
    private static boolean watching;

    private List<Face> faces;
    private int current;
    private SharedPreferences prefs;
    private Bitmap image;
    private File imageFile;
    private long imageTime;

    /** Show the lock screen whenever the screen goes off, so it's there when it wakes. */
    // shortcut: the listener lives only as long as the WaveOS process; if Android kills it, no lock until WaveOS is opened again. Move into a Service if that happens.
    static void watchScreen(Context c) {
        if (watching) return;
        watching = true;
        c.getApplicationContext().registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context ctx, Intent i) {
                ctx.startActivity(new Intent(ctx, LockActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            }
        }, new IntentFilter(Intent.ACTION_SCREEN_OFF));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("waveos", MODE_PRIVATE);
        view = new FaceView(this);
        setContentView(view);
    }

    @Override
    protected void onResume() {
        super.onResume();
        faces = Face.load(); // pick up faces copied onto the player since last time
        current = 0;
        String saved = prefs.getString("face", "");
        for (int i = 0; i < faces.size(); i++) if (faces.get(i).name.equals(saved)) current = i;
    }

    @Override
    long tickMs() {
        return 1000;
    }

    @Override
    void onWheel(int step) {
        current = (current + step + faces.size()) % faces.size();
        prefs.edit().putString("face", faces.get(current).name).apply();
        say(faces.get(current).name);
    }

    @Override
    void onSelect() {
        finish(); // unlock
    }

    @Override
    void onHold() {
        Face f = faces.get(current);
        int now = accent(f), next = ACCENTS[0];
        for (int i = 0; i < ACCENTS.length; i++) if (ACCENTS[i] == now) next = ACCENTS[(i + 1) % ACCENTS.length];
        prefs.edit().putInt("accent:" + f.name, next).apply();
        view.invalidate();
    }

    @Override
    public void onBackPressed() {
        // The top button doesn't skip the lock screen; the middle button unlocks.
    }

    private int accent(Face f) {
        return prefs.getInt("accent:" + f.name, f.accent);
    }

    private Bitmap image(Face f) {
        if (f.image == null) return null;
        // Photos replaces "My photo"'s picture in place, so a new date means a new picture.
        if (!f.image.equals(imageFile) || f.image.lastModified() != imageTime) {
            imageFile = f.image;
            imageTime = f.image.lastModified();
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.image.getPath(), o);
            o.inSampleSize = 1;
            while (o.outWidth / (o.inSampleSize * 2) >= 480 && o.outHeight / (o.inSampleSize * 2) >= 360) o.inSampleSize *= 2;
            o.inJustDecodeBounds = false;
            image = BitmapFactory.decodeFile(f.image.getPath(), o); // null if the file isn't a picture
        }
        return image;
    }

    class FaceView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = Ui.stroke(), text = Ui.text();

        FaceView(Context c) {
            super(c);
        }

        @Override
        protected void onDraw(Canvas c) {
            if (faces == null) return;
            int w = getWidth(), h = getHeight();
            Face f = faces.get(current);
            int accent = accent(f);
            c.drawColor(f.background);
            Bitmap img = image(f);
            if (img != null) {
                float k = Math.max(w / (float) img.getWidth(), h / (float) img.getHeight());
                int sw = (int) (w / k), sh = (int) (h / k);
                int sx = (img.getWidth() - sw) / 2, sy = (img.getHeight() - sh) / 2;
                c.drawBitmap(img, new Rect(sx, sy, sx + sw, sy + sh), new Rect(0, 0, w, h), null);
            }

            Calendar now = Calendar.getInstance();
            boolean h24 = DateFormat.is24HourFormat(getContext());
            int hour = h24 ? now.get(Calendar.HOUR_OF_DAY) : (now.get(Calendar.HOUR) == 0 ? 12 : now.get(Calendar.HOUR));
            String mm = String.format(Locale.US, "%02d", now.get(Calendar.MINUTE));
            String date = new SimpleDateFormat("EEE d", Locale.getDefault()).format(now.getTime()).toUpperCase(Locale.getDefault());

            if (f.style.equals("analog")) analog(c, w, h, now, f, accent, date);
            else if (f.style.equals("numerals")) numerals(c, w, h, hour, mm, f, accent, date);
            else modular(c, w, h, hour, mm, f, accent, date);

            if (message != null) {
                text.setTextAlign(Paint.Align.CENTER);
                text.setTextSize(18);
                float tw = text.measureText(message) / 2 + 18;
                fill.setColor(0xE0000000);
                c.drawRoundRect(new RectF(w / 2f - tw, h - 50, w / 2f + tw, h - 12), 19, 19, fill);
                text.setColor(0xFFFFFFFF);
                c.drawText(message, w / 2f, h - 25, text);
            }
        }

        private void modular(Canvas c, int w, int h, int hour, String mm, Face f, int accent, String date) {
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(20);
            text.setColor(accent);
            c.drawText(date, 24, 40, text);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(116);
            text.setColor(f.text);
            c.drawText(hour + ":" + mm, w / 2f, 180, text);

            Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            int pct = b == null ? -1 : b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / Math.max(1, b.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
            Player.Song s = Player.current();
            card(c, new RectF(24, 222, w / 2f - 8, 306), "BATTERY", 0xFF34C759, pct < 0 ? "-" : pct + "%", f);
            card(c, new RectF(w / 2f + 8, 222, w - 24, 306), Player.playing() ? "PLAYING" : "MUSIC", accent,
                    s == null ? "Nothing playing" : s.title, f);
        }

        private void card(Canvas c, RectF r, String label, int labelColor, String value, Face f) {
            fill.setColor(0xFF1C1C1E);
            c.drawRoundRect(r, 16, 16, fill);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(15);
            text.setColor(labelColor);
            c.drawText(label, r.left + 16, r.top + 30, text);
            text.setTextSize(24);
            text.setColor(f.text);
            c.drawText(Ui.fit(value, text, r.width() - 32), r.left + 16, r.top + 64, text);
        }

        private void analog(Canvas c, int w, int h, Calendar now, Face f, int accent, String date) {
            float cx = w / 2f, cy = h / 2f, r = h / 2f - 18;
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(16);
            text.setColor(accent);
            c.drawText(date, 18, 30, text);
            line.setColor(f.text);
            for (int i = 0; i < 60; i++) {
                double a = Math.toRadians(i * 6);
                float in = i % 5 == 0 ? r - 14 : r - 6;
                line.setStrokeWidth(i % 5 == 0 ? 4 : 1.5f);
                c.drawLine(cx + (float) Math.sin(a) * in, cy - (float) Math.cos(a) * in,
                        cx + (float) Math.sin(a) * r, cy - (float) Math.cos(a) * r, line);
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(28);
            text.setColor(f.text);
            String[] nums = {"12", "3", "6", "9"};
            for (int i = 0; i < 4; i++) {
                double a = Math.toRadians(i * 90);
                c.drawText(nums[i], cx + (float) Math.sin(a) * (r - 38), cy - (float) Math.cos(a) * (r - 38) + 10, text);
            }
            float sec = now.get(Calendar.SECOND), min = now.get(Calendar.MINUTE) + sec / 60f;
            float hr = now.get(Calendar.HOUR) + min / 60f;
            hand(c, cx, cy, hr * 30, r * 0.5f, 0, 11, f.text);
            hand(c, cx, cy, min * 6, r * 0.8f, 0, 7, f.text);
            hand(c, cx, cy, sec * 6, r * 0.86f, r * 0.15f, 3, accent);
            fill.setColor(accent);
            c.drawCircle(cx, cy, 7, fill);
            fill.setColor(f.background);
            c.drawCircle(cx, cy, 3, fill);
        }

        private void hand(Canvas c, float cx, float cy, float deg, float len, float tail, float width, int color) {
            double a = Math.toRadians(deg);
            float sx = (float) Math.sin(a), cy2 = (float) Math.cos(a);
            line.setColor(color);
            line.setStrokeWidth(width);
            c.drawLine(cx - sx * tail, cy + cy2 * tail, cx + sx * len, cy - cy2 * len, line);
        }

        private void numerals(Canvas c, int w, int h, int hour, String mm, Face f, int accent, String date) {
            text.setTextAlign(Paint.Align.RIGHT);
            text.setTextSize(18);
            text.setColor(Ui.GRAY);
            c.drawText(date, w - 20, 34, text);
            float split = w * 0.64f, base = h * 0.80f;
            text.setTextSize(250);
            text.setColor(accent);
            c.drawText(String.valueOf(hour), split, base, text);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(64);
            text.setColor(f.text);
            c.drawText(":" + mm, split + 6, base, text);
        }
    }
}
