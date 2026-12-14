package com.waveos.home;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.View;
import java.util.List;

/** All songs A to Z, or only favorites. */
public class SongsActivity extends WaveActivity {
    static final String FAVORITES = "favorites";
    private boolean favorites;
    private int selected;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        favorites = getIntent().getBooleanExtra(FAVORITES, false);
        view = new ListView(this);
        setContentView(view);
        Player.load(this);
    }

    private List<Player.Song> songs() {
        return favorites ? Player.favorites() : Player.all;
    }

    @Override
    void onWheel(int step) {
        List<Player.Song> s = songs();
        if (s == null || s.isEmpty()) return;
        selected = Math.max(0, Math.min(s.size() - 1, selected + step));
        view.invalidate();
    }

    @Override
    void onSelect() {
        List<Player.Song> s = songs();
        if (s == null || s.isEmpty()) return;
        Player.play(s, Math.min(selected, s.size() - 1));
        startActivity(new Intent(this, NowPlayingActivity.class));
    }

    @Override
    void onHold() {
        List<Player.Song> s = songs();
        if (s == null || s.isEmpty()) return;
        boolean added = Player.toggleFavorite(s.get(Math.min(selected, s.size() - 1)));
        say(added ? "Added to Favorites" : "Removed from Favorites");
    }

    class ListView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = Ui.stroke(), text = Ui.text();

        ListView(Context c) {
            super(c);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            int accent = MainActivity.COLORS[favorites ? 1 : 0];
            Ui.background(c, w, h);
            Ui.status(c, getContext(), w, fill, line, text);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(24);
            text.setColor(accent);
            c.drawText(favorites ? "Favorites" : "Music", 18, 66, text);

            List<Player.Song> s = songs();
            if (s == null || s.isEmpty()) {
                text.setTextAlign(Paint.Align.CENTER);
                text.setTextSize(20);
                text.setColor(0xFFFFFFFF);
                String title = s == null ? "Finding your songs…" : favorites ? "No favorites yet" : "No songs found";
                c.drawText(title, w / 2f, h / 2f + 10, text);
                if (s != null) {
                    text.setTextSize(16);
                    text.setColor(Ui.GRAY);
                    c.drawText(favorites ? "Hold the middle button on a song to add it"
                            : "Add songs to the player's music folder", w / 2f, h / 2f + 38, text);
                }
            } else {
                selected = Math.min(selected, s.size() - 1);
                float rowH = 62, top = 80;
                int visible = (int) ((h - top) / rowH), first = Math.max(0, Math.min(selected - 1, s.size() - visible));
                Player.Song playing = Player.current();
                for (int i = first; i < Math.min(s.size(), first + visible); i++) {
                    Player.Song song = s.get(i);
                    float y = top + (i - first) * rowH;
                    RectF cell = new RectF(14, y, w - 14, y + rowH - 8);
                    fill.setColor(i == selected ? 0xFF2C2C2E : Ui.CELL);
                    c.drawRoundRect(cell, 16, 16, fill);
                    if (i == selected) {
                        line.setColor(0xFFFFFFFF);
                        line.setStrokeWidth(2);
                        c.drawRoundRect(cell, 16, 16, line);
                    }
                    boolean fav = Player.isFavorite(song);
                    float textW = w - 70 - (fav ? 30 : 0);
                    text.setTextAlign(Paint.Align.LEFT);
                    text.setTextSize(19);
                    text.setColor(playing != null && playing.path.equals(song.path) ? accent : 0xFFFFFFFF);
                    c.drawText(Ui.fit(song.title, text, textW), 30, y + 25, text);
                    text.setTextSize(15);
                    text.setColor(Ui.GRAY);
                    c.drawText(Ui.fit(song.artist.isEmpty() ? "Unknown artist" : song.artist, text, textW), 30, y + 45, text);
                    if (fav) {
                        fill.setColor(MainActivity.COLORS[1]);
                        Ui.heart(c, w - 44, y + 27, 2.4f, fill);
                    }
                }
            }

            if (message != null) {
                text.setTextAlign(Paint.Align.CENTER);
                text.setTextSize(18);
                float tw = text.measureText(message) / 2 + 18;
                fill.setColor(0xF0000000);
                c.drawRoundRect(new RectF(w / 2f - tw, h - 54, w / 2f + tw, h - 14), 20, 20, fill);
                text.setColor(0xFFFFFFFF);
                c.drawText(message, w / 2f, h - 28, text);
            }
        }
    }
}
