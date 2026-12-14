package com.waveos.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;

/** The song screen: cover, name, time bar. Wheel = volume, hold middle = favorite. */
public class NowPlayingActivity extends WaveActivity {
    private AudioManager audio;
    private long volumeUntil;
    private String artPath;
    private Bitmap art;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        view = new SongView(this);
        setContentView(view);
    }

    @Override
    long tickMs() {
        return 500;
    }

    @Override
    void onWheel(int step) {
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                step > 0 ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, 0);
        volumeUntil = SystemClock.uptimeMillis() + 1500;
        view.invalidate();
    }

    @Override
    void onSelect() {
    }

    @Override
    void onHold() {
        Player.Song s = Player.current();
        if (s != null) say(Player.toggleFavorite(s) ? "Added to Favorites" : "Removed from Favorites");
    }

    private void loadArt(String path) {
        if (path.equals(artPath)) return;
        artPath = path;
        art = null;
        MediaMetadataRetriever m = new MediaMetadataRetriever();
        try {
            m.setDataSource(path);
            byte[] b = m.getEmbeddedPicture();
            if (b != null) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(b, 0, b.length, o);
                o.inSampleSize = 1;
                while (o.outWidth / (o.inSampleSize * 2) >= 160) o.inSampleSize *= 2;
                o.inJustDecodeBounds = false;
                art = BitmapFactory.decodeByteArray(b, 0, b.length, o);
            }
        } catch (RuntimeException ignored) { // no cover: the note placeholder is drawn
        } finally {
            m.release();
        }
    }

    class SongView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = Ui.stroke(), text = Ui.text();

        SongView(Context c) {
            super(c);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            Player.Song s = Player.current();
            if (s == null) {
                finish();
                return;
            }
            loadArt(s.path);
            Ui.background(c, w, h);
            Ui.status(c, getContext(), w, fill, line, text);

            // Cover, or a red tile with a note when the file has none.
            RectF box = new RectF(24, 54, 174, 204);
            if (art != null) {
                BitmapShader sh = new BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                float k = Math.max(box.width() / art.getWidth(), box.height() / art.getHeight());
                Matrix m = new Matrix();
                m.setScale(k, k);
                m.postTranslate(box.centerX() - art.getWidth() * k / 2, box.centerY() - art.getHeight() * k / 2);
                sh.setLocalMatrix(m);
                fill.setColor(0xFFFFFFFF);
                fill.setShader(sh);
            } else {
                fill.setColor(0xFFFFFFFF);
                fill.setShader(new LinearGradient(0, box.top, 0, box.bottom, 0xFFFF5E73, 0xFFB0122A, Shader.TileMode.CLAMP));
            }
            c.drawRoundRect(box, 20, 20, fill);
            fill.setShader(null);
            if (art == null) {
                fill.setColor(0xFFFFFFFF);
                line.setColor(0xFFFFFFFF);
                Ui.note(c, box.centerX(), box.centerY(), 9, fill, line);
            }

            // Name, artist, heart, place in the list.
            float x = 196, tw = w - x - 20;
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(24);
            text.setColor(0xFFFFFFFF);
            c.drawText(Ui.fit(s.title, text, tw), x, 92, text);
            text.setTextSize(17);
            text.setColor(Ui.GRAY);
            c.drawText(Ui.fit(s.artist.isEmpty() ? "Unknown artist" : s.artist, text, tw), x, 120, text);
            if (Player.isFavorite(s)) {
                fill.setColor(MainActivity.COLORS[1]);
                Ui.heart(c, x + 12, 152, 3, fill);
            }
            text.setTextSize(15);
            c.drawText(Player.failed() ? "Can't play this song" : "Song " + (Player.index() + 1) + " of " + Player.count(),
                    x, 196, text);

            // Time bar.
            int pos = Player.position(), dur = Player.duration();
            fill.setColor(0xFF3A3A3C);
            c.drawRoundRect(new RectF(24, 232, w - 24, 238), 3, 3, fill);
            fill.setColor(0xFFFFFFFF);
            if (dur > 0) c.drawRoundRect(new RectF(24, 232, 24 + (w - 48) * Math.min(1f, pos / (float) dur), 238), 3, 3, fill);
            c.drawText(Ui.clock(pos), 24, 262, text);
            text.setTextAlign(Paint.Align.RIGHT);
            c.drawText("-" + Ui.clock(dur - pos), w - 24, 262, text);

            // Bottom: a note, the volume bar while the wheel turns, or play/pause state.
            float cy = 314;
            if (message != null) {
                text.setTextAlign(Paint.Align.CENTER);
                text.setTextSize(18);
                text.setColor(0xFFFFFFFF);
                c.drawText(message, w / 2f, cy + 6, text);
            } else if (SystemClock.uptimeMillis() < volumeUntil) {
                int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                float v = max > 0 ? audio.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) max : 0;
                fill.setColor(0xFF3A3A3C);
                c.drawRoundRect(new RectF(w / 2f - 120, cy - 4, w / 2f + 120, cy + 4), 4, 4, fill);
                fill.setColor(0xFF34C759);
                c.drawRoundRect(new RectF(w / 2f - 120, cy - 4, w / 2f - 120 + 240 * v, cy + 4), 4, 4, fill);
                text.setTextAlign(Paint.Align.CENTER);
                text.setTextSize(15);
                text.setColor(Ui.GRAY);
                c.drawText("Volume", w / 2f, cy - 14, text);
            } else {
                fill.setColor(0xFFFFFFFF);
                if (Player.playing()) {
                    c.drawRoundRect(new RectF(w / 2f - 11, cy - 13, w / 2f - 3, cy + 13), 2, 2, fill);
                    c.drawRoundRect(new RectF(w / 2f + 3, cy - 13, w / 2f + 11, cy + 13), 2, 2, fill);
                } else {
                    Path p = new Path();
                    p.moveTo(w / 2f - 9, cy - 14);
                    p.lineTo(w / 2f + 14, cy);
                    p.lineTo(w / 2f - 9, cy + 14);
                    p.close();
                    c.drawPath(p, fill);
                }
                fill.setColor(Ui.GRAY);
                skip(c, w / 2f - 80, cy, -1);
                skip(c, w / 2f + 80, cy, 1);
            }
        }

        private void skip(Canvas c, float cx, float cy, int dir) {
            for (int k = 0; k < 2; k++) {
                float x0 = cx + dir * (k * 12 - 12);
                Path p = new Path();
                p.moveTo(x0, cy - 9);
                p.lineTo(x0 + dir * 13, cy);
                p.lineTo(x0, cy + 9);
                p.close();
                c.drawPath(p, fill);
            }
        }
    }
}
