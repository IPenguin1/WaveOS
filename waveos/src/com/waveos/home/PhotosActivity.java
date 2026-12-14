package com.waveos.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;
import android.util.LruCache;
import android.view.View;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Photos, as in docs/PHOTOS-SPEC.md: memories and albums, a grid, the photo, its menu, zoom and slideshow. */
public class PhotosActivity extends WaveActivity {
    private static final int HOME = 0, GRID = 1, PHOTO = 2, MENU = 3, ZOOM = 4, SHOW = 5;
    private static final int TEAL = 0xFF0FB5AE, RED = 0xFFFA2D48, ORANGE = 0xFFFF9500, GREEN = 0xFF34C759, BLUE = 0xFF0A84FF;
    private static final String[] MENU_ROWS = {"Zoom", "Slideshow", "Lock screen"};
    private static final int[] MENU_COLORS = {ORANGE, GREEN, BLUE};
    private static final int COLS = 5, SLIDE_MS = 180, SHOW_MS = 4000, FADE_MS = 600;

    private int screen = HOME, homeSel, memFirst, albFirst, firstRow, index, menuSel, zoom, part;
    private List<Photos.Album> albums = new ArrayList<Photos.Album>(); // Favorites, then folders
    private Photos.Album album; // what the grid, photo and slideshow are showing
    private boolean showFromHome;
    private long animStart, shownAt;
    private int slideDir;
    private Bitmap animFrom; // the picture sliding or fading away

    // Pictures. Only the main thread touches these; the loader thread hands results over with handler.post.
    private final LruCache<String, Bitmap> thumbs = new LruCache<String, Bitmap>(6 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap b) {
            return b.getByteCount();
        }
    };
    private final Map<String, Bitmap> full = new HashMap<String, Bitmap>(); // the photo and its neighbours
    private final Set<String> broken = new HashSet<String>(); // files that aren't readable pictures
    private Bitmap zoomed;
    private String zoomKey;

    // What the loader should decode next, rebuilt on every draw so it only works on what's on screen.
    private final Object lock = new Object();
    private final LinkedList<Photos.Photo> wantFull = new LinkedList<Photos.Photo>(), wantThumb = new LinkedList<Photos.Photo>();
    private final Set<String> inFlight = new HashSet<String>();
    private Photos.Photo wantRegion;
    private float[] wantRegionRect;
    private String wantRegionKey;
    private int loaderGen; // a new Loader per resume; an older one sees the number change and stops

    private final Runnable rescanned = new Runnable() {
        public void run() {
            refreshAlbums();
            view.invalidate();
        }
    };

    private final Runnable advance = new Runnable() {
        public void run() {
            if (screen != SHOW || album.photos.isEmpty()) return;
            Photos.Photo next = album.photos.get((index + 1) % album.photos.size());
            if (!full.containsKey(next.path) && !broken.contains(next.path)) {
                handler.postDelayed(this, 200); // wait for it so the crossfade isn't to a blank screen
                return;
            }
            step(1, true);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        view = new PhotosView(this);
        setContentView(view);
        Player.load(this);
        Photos.listener = rescanned;
        Photos.load(this);
        refreshAlbums();
    }

    @Override
    protected void onResume() {
        super.onResume();
        synchronized (lock) {
            loaderGen++;
        }
        new Loader(loaderGen).start();
        if (screen == SHOW) restartShowTimer();
    }

    @Override
    protected void onPause() {
        synchronized (lock) {
            loaderGen++;
            lock.notifyAll();
        }
        handler.removeCallbacks(advance);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (Photos.listener == rescanned) Photos.listener = null;
        super.onDestroy();
    }

    private void refreshAlbums() {
        albums = new ArrayList<Photos.Album>();
        albums.add(Photos.favorites());
        if (Photos.folders != null) albums.addAll(Photos.folders);
    }

    private List<Photos.Album> memories() {
        return Photos.memories == null ? new ArrayList<Photos.Album>() : Photos.memories;
    }

    private Photos.Photo current() {
        return album == null || album.photos.isEmpty() ? null : album.photos.get(Math.min(index, album.photos.size() - 1));
    }

    // ---- Buttons

    @Override
    void onWheel(int step) {
        switch (screen) {
            case HOME:
                homeSel = clamp(homeSel + step, 0, memories().size() + albums.size() - 1);
                break;
            case GRID:
                if (!album.photos.isEmpty()) index = clamp(index + step, 0, album.photos.size() - 1);
                break;
            case PHOTO:
                step(step, false);
                break;
            case MENU:
                menuSel = clamp(menuSel + step, 0, MENU_ROWS.length - 1);
                break;
            case ZOOM:
                zoom = clamp(zoom + step, 1, 3);
                break;
            case SHOW:
                step(step, true);
                break;
        }
        view.invalidate();
    }

    /** Next or previous photo: a quick slide on the photo screen, a crossfade in the slideshow (which wraps around). */
    private void step(int step, boolean show) {
        int n = album.photos.size();
        if (n == 0) return;
        int to = show ? (index + step + n) % n : clamp(index + step, 0, n - 1);
        if (to == index) return;
        animFrom = picture(current());
        animStart = SystemClock.uptimeMillis();
        slideDir = step;
        index = to;
        if (show) restartShowTimer();
        view.invalidate();
    }

    @Override
    void onSelect() {
        switch (screen) {
            case HOME:
                if (Photos.folders == null || Photos.folders.isEmpty()) break;
                int m = memories().size();
                if (homeSel < m) {
                    startShow(memories().get(homeSel), 0, true);
                } else if (homeSel - m < albums.size()) {
                    album = albums.get(homeSel - m);
                    index = 0;
                    firstRow = 0;
                    screen = GRID;
                }
                break;
            case GRID:
                if (current() != null) {
                    animFrom = null;
                    screen = PHOTO;
                }
                break;
            case PHOTO:
                if (current() != null) {
                    menuSel = 0;
                    screen = MENU;
                }
                break;
            case MENU:
                if (menuSel == 0) {
                    zoom = 2;
                    part = 4; // the middle of the 3x3 parts
                    screen = ZOOM;
                } else if (menuSel == 1) {
                    startShow(album, index, false);
                } else {
                    setLockScreen(current());
                    screen = PHOTO;
                }
                break;
            case ZOOM:
                if (zoom > 1) part = (part + 1) % 9;
                break;
        }
        view.invalidate();
    }

    private void startShow(Photos.Album a, int from, boolean fromHome) {
        if (a.photos.isEmpty()) return;
        album = a;
        index = from;
        showFromHome = fromHome;
        animFrom = null;
        screen = SHOW;
        restartShowTimer();
    }

    private void restartShowTimer() {
        shownAt = SystemClock.uptimeMillis();
        handler.removeCallbacks(advance);
        handler.postDelayed(advance, SHOW_MS);
    }

    private void setLockScreen(final Photos.Photo p) {
        say("Setting lock screen…");
        new Thread() {
            public void run() {
                final boolean ok = Photos.setLockScreen(p);
                handler.post(new Runnable() {
                    public void run() {
                        say(ok ? "Set as lock screen" : "Couldn't set the lock screen");
                    }
                });
            }
        }.start();
    }

    @Override
    void onHold() {
        Photos.Photo p = screen == HOME ? null : current();
        if (p == null) return; // holding on Photos home does nothing
        boolean added = Photos.toggleFavorite(p);
        say(added ? "Added to Favorites" : "Removed from Favorites");
        refreshAlbums();
        if (album.favorites) {
            album = albums.get(0);
            if (album.photos.isEmpty()) {
                handler.removeCallbacks(advance);
                screen = GRID;
            }
            index = Math.min(index, Math.max(0, album.photos.size() - 1));
        }
    }

    @Override
    public void onBackPressed() {
        switch (screen) {
            case HOME:
                super.onBackPressed();
                return;
            case GRID:
                screen = HOME;
                break;
            case PHOTO:
                screen = GRID;
                break;
            case MENU:
            case ZOOM:
                screen = PHOTO;
                break;
            case SHOW:
                handler.removeCallbacks(advance);
                animFrom = null;
                screen = showFromHome ? HOME : PHOTO;
                break;
        }
        view.invalidate();
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    // ---- Loading pictures

    /** The sharp photo, or its thumbnail scaled up until the sharp one is ready. */
    private Bitmap picture(Photos.Photo p) {
        if (p == null) return null;
        Bitmap b = full.get(p.path);
        return b != null ? b : thumbs.get(p.path);
    }

    private Bitmap thumb(Photos.Photo p) {
        Bitmap b = thumbs.get(p.path);
        if (b == null && !broken.contains(p.path) && !inFlight.contains(p.path)) wantThumb.add(p);
        return b;
    }

    /** Called while drawing a photo screen: keep the photo and both neighbours, load what's missing. */
    private void wantNear() {
        int n = album.photos.size();
        if (n == 0) return;
        Set<String> keep = new HashSet<String>();
        for (int d : new int[]{0, 1, -1}) {
            int i = screen == SHOW ? (index + d + n) % n : index + d;
            if (i < 0 || i >= n) continue;
            Photos.Photo p = album.photos.get(i);
            keep.add(p.path);
            if (!full.containsKey(p.path) && !broken.contains(p.path) && !inFlight.contains(p.path)) wantFull.add(p);
        }
        full.keySet().retainAll(keep);
    }

    private final class Loader extends Thread {
        private final int gen;

        Loader(int gen) {
            this.gen = gen;
        }

        public void run() {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND); // never slow the buttons down
            while (true) {
                final Photos.Photo p;
                final int kind; // 0 = full, 1 = thumb, 2 = zoom region
                final float[] r;
                final String key;
                synchronized (lock) {
                    while (gen == loaderGen && wantRegion == null && wantFull.isEmpty() && wantThumb.isEmpty()) {
                        try {
                            lock.wait();
                        } catch (InterruptedException e) {
                            return;
                        }
                    }
                    if (gen != loaderGen) return;
                    if (wantRegion != null) {
                        p = wantRegion;
                        r = wantRegionRect;
                        key = wantRegionKey;
                        wantRegion = null;
                        kind = 2;
                    } else {
                        kind = wantFull.isEmpty() ? 1 : 0;
                        p = (kind == 0 ? wantFull : wantThumb).removeFirst();
                        r = null;
                        key = p.path;
                        inFlight.add(key);
                    }
                }
                final Bitmap b = kind == 0 ? Photos.full(p, 480, 360) : kind == 1 ? Photos.thumb(p)
                        : Photos.region(p, r[0], r[1], r[2], r[3], 480, 360);
                handler.post(new Runnable() {
                    public void run() {
                        synchronized (lock) {
                            inFlight.remove(key);
                        }
                        if (kind == 2) {
                            zoomed = b;
                            zoomKey = key;
                        } else if (b == null) {
                            broken.add(key);
                        } else if (kind == 0) {
                            full.put(key, b);
                        } else {
                            thumbs.put(key, b);
                        }
                        view.invalidate();
                    }
                });
            }
        }
    }

    // ---- Drawing

    class PhotosView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = Ui.stroke(), text = Ui.text();
        private final Paint pic = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Matrix m = new Matrix();
        private final DateFormat dateFormat = DateFormat.getDateInstance(DateFormat.LONG);

        PhotosView(Context c) {
            super(c);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            boolean animating = false;
            synchronized (lock) {
                wantFull.clear();
                wantThumb.clear();
                switch (screen) {
                    case HOME:
                        drawHome(c, w, h);
                        break;
                    case GRID:
                        drawGrid(c, w, h);
                        break;
                    case SHOW:
                        wantNear();
                        animating = drawShow(c, w, h);
                        break;
                    default: // the photo, with its menu or zoomed
                        wantNear();
                        animating = screen == ZOOM ? drawZoom(c, w, h) : drawPhoto(c, w, h);
                        if (screen == MENU) drawMenu(c, w, h);
                }
                lock.notifyAll();
            }
            if (message != null) toast(c, w, h);
            if (animating) postInvalidateOnAnimation();
            else if (screen == SHOW) postInvalidateDelayed(100); // progress bar
        }

        private void drawHome(Canvas c, int w, int h) {
            Ui.background(c, w, h);
            Ui.status(c, getContext(), w, fill, line, text);
            title(c, "Photos", null, w);
            List<Photos.Album> mem = memories();
            if (Photos.folders == null || Photos.folders.isEmpty()) {
                center(c, w, h, Photos.folders == null ? "Finding your photos…" : "No photos found",
                        Photos.folders == null ? null : "Copy pictures onto the player over USB");
                return;
            }
            // Memories: one card per month, newest first.
            float cw = 150, ch = 104, top = 82, gap = 12;
            int sel = homeSel < mem.size() ? homeSel : -1;
            if (sel >= 0) memFirst = Math.max(0, clamp(memFirst, sel - 1, sel));
            for (int i = memFirst; i < Math.min(mem.size(), memFirst + 3); i++) {
                if (i == sel) continue;
                memoryCard(c, mem.get(i), new RectF(18 + (i - memFirst) * (cw + gap), top, 18 + (i - memFirst) * (cw + gap) + cw, top + ch), false);
            }
            if (sel >= 0) {
                RectF r = new RectF(18 + (sel - memFirst) * (cw + gap), top, 18 + (sel - memFirst) * (cw + gap) + cw, top + ch);
                memoryCard(c, mem.get(sel), grow(r, 1.06f), true);
            }

            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(13);
            text.setColor(Ui.GRAY);
            c.drawText("ALBUMS", 18, 212, text);
            float tile = 80, tgap = 16, ttop = 220;
            int asel = homeSel - mem.size();
            if (asel >= 0) albFirst = Math.max(0, clamp(albFirst, asel - 3, asel));
            for (int i = albFirst; i < Math.min(albums.size(), albFirst + 5); i++) {
                Photos.Album a = albums.get(i);
                float x = 18 + (i - albFirst) * (tile + tgap);
                RectF r = new RectF(x, ttop, x + tile, ttop + tile);
                if (i == asel) r = grow(r, 1.14f);
                if (a.photos.isEmpty()) {
                    fill.setColor(Ui.CELL);
                    c.drawRoundRect(r, 16, 16, fill);
                    fill.setColor(RED);
                    Ui.heart(c, r.centerX(), r.centerY(), 4.5f, fill);
                } else {
                    tile(c, thumb(a.photos.get(0)), r, 16);
                }
                if (i == asel) ring(c, r, 16);
                text.setTextAlign(Paint.Align.CENTER);
                text.setTextSize(14);
                text.setColor(0xFFFFFFFF);
                c.drawText(Ui.fit(a.name, text, tile + tgap - 4), x + tile / 2, 322, text);
                text.setTextSize(12);
                text.setColor(Ui.GRAY);
                c.drawText(String.valueOf(a.photos.size()), x + tile / 2, 340, text);
            }
        }

        private void memoryCard(Canvas c, Photos.Album a, RectF r, boolean focused) {
            tile(c, thumb(a.photos.get(0)), r, 14);
            fill.setShader(new LinearGradient(0, r.centerY(), 0, r.bottom, 0x00000000, 0xCC000000, Shader.TileMode.CLAMP));
            c.drawRoundRect(r, 14, 14, fill);
            fill.setShader(null);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(16);
            text.setColor(0xFFFFFFFF);
            c.drawText(Ui.fit(a.name, text, r.width() - 20), r.left + 10, r.bottom - 26, text);
            text.setTextSize(13);
            text.setColor(0xFFD1D1D6);
            c.drawText(a.photos.size() + (a.photos.size() == 1 ? " photo" : " photos"), r.left + 10, r.bottom - 10, text);
            if (focused) {
                ring(c, r, 14);
                fill.setColor(GREEN);
                c.drawCircle(r.right - 22, r.top + 22, 14, fill);
                fill.setColor(0xFFFFFFFF);
                play(c, r.right - 22, r.top + 22, 6);
            }
        }

        private void drawGrid(Canvas c, int w, int h) {
            Ui.background(c, w, h);
            Ui.status(c, getContext(), w, fill, line, text);
            List<Photos.Photo> ps = album.photos;
            title(c, album.name, ps.size() + (ps.size() == 1 ? " photo" : " photos"), w);
            if (ps.isEmpty()) {
                center(c, w, h, "No favorites yet", "Hold the middle button on a photo to heart it");
                return;
            }
            index = Math.min(index, ps.size() - 1);
            float cell = 84, pitch = 92, top = 84;
            int row = index / COLS;
            firstRow = Math.max(0, clamp(firstRow, row - 1, row));
            Photos.Photo focused = null;
            RectF focusRect = null;
            for (int i = firstRow * COLS; i < Math.min(ps.size(), (firstRow + 3) * COLS); i++) {
                float x = 14 + (i % COLS) * pitch, y = top + (i / COLS - firstRow) * pitch;
                RectF r = new RectF(x, y, x + cell, y + cell);
                if (i == index) {
                    focused = ps.get(i);
                    focusRect = grow(r, 1.14f);
                    continue; // drawn last, on top of its neighbours
                }
                gridCell(c, ps.get(i), r);
            }
            // Load one more row each way so scrolling feels instant.
            for (int i = Math.max(0, (firstRow - 1) * COLS); i < Math.min(ps.size(), (firstRow + 4) * COLS); i++) thumb(ps.get(i));
            gridCell(c, focused, focusRect);
            ring(c, focusRect, 12);

            fill.setColor(0xF0000000);
            c.drawRect(0, h - 34, w, h, fill);
            text.setTextSize(15);
            text.setColor(Ui.GRAY);
            text.setTextAlign(Paint.Align.LEFT);
            c.drawText(dateFormat.format(new Date(focused.date)), 18, h - 11, text);
            text.setTextAlign(Paint.Align.RIGHT);
            c.drawText((index + 1) + " of " + ps.size(), w - 18, h - 11, text);
        }

        private void gridCell(Canvas c, Photos.Photo p, RectF r) {
            tile(c, thumb(p), r, 12);
            if (Photos.isFavorite(p)) {
                fill.setColor(0x99000000);
                c.drawCircle(r.right - 14, r.bottom - 14, 10, fill);
                fill.setColor(RED);
                Ui.heart(c, r.right - 14, r.bottom - 13, 1.6f, fill);
            }
        }

        private boolean drawPhoto(Canvas c, int w, int h) {
            c.drawColor(0xFF000000);
            Photos.Photo p = current();
            float t = Math.min(1, (SystemClock.uptimeMillis() - animStart) / (float) SLIDE_MS);
            boolean sliding = animFrom != null && t < 1 && screen == PHOTO;
            if (sliding) {
                float e = 1 - (1 - t) * (1 - t) * (1 - t); // ease out
                c.save();
                c.translate(-slideDir * w * e, 0);
                photo(c, animFrom, w, h);
                c.translate(slideDir * w, 0);
                photo(c, picture(p), w, h);
                c.restore();
            } else {
                animFrom = null;
                photo(c, picture(p), w, h);
                if (broken.contains(p.path)) center(c, w, h, "Can't open this photo", null);
                if (Photos.isFavorite(p)) {
                    fill.setColor(0x99000000);
                    c.drawCircle(w - 28, 28, 16, fill);
                    fill.setColor(RED);
                    Ui.heart(c, w - 28, 29, 2.4f, fill);
                }
            }
            return sliding;
        }

        private void drawMenu(Canvas c, int w, int h) {
            fill.setColor(0x99000000);
            c.drawRect(0, 0, w, h, fill);
            float cw = 260, rowH = 52, ch = rowH * MENU_ROWS.length + 20;
            RectF card = new RectF((w - cw) / 2, (h - ch) / 2, (w + cw) / 2, (h + ch) / 2);
            fill.setColor(Ui.CELL);
            c.drawRoundRect(card, 22, 22, fill);
            for (int i = 0; i < MENU_ROWS.length; i++) {
                RectF row = new RectF(card.left + 10, card.top + 10 + i * rowH, card.right - 10, card.top + 10 + (i + 1) * rowH);
                if (i == menuSel) {
                    fill.setColor(0xFF3A3A3C);
                    c.drawRoundRect(row, 16, 16, fill);
                }
                float cx = row.left + 28, cy = row.centerY();
                fill.setColor(MENU_COLORS[i]);
                c.drawCircle(cx, cy, 16, fill);
                fill.setColor(0xFFFFFFFF);
                line.setColor(0xFFFFFFFF);
                line.setStrokeWidth(2.5f);
                if (i == 0) { // magnifier
                    c.drawCircle(cx - 2, cy - 2, 6, line);
                    c.drawLine(cx + 2.5f, cy + 2.5f, cx + 7, cy + 7, line);
                } else if (i == 1) {
                    play(c, cx, cy, 6);
                } else { // padlock
                    c.drawRoundRect(new RectF(cx - 6, cy - 1, cx + 6, cy + 8), 2, 2, fill);
                    c.drawArc(new RectF(cx - 4, cy - 8, cx + 4, cy + 2), 180, 180, false, line);
                }
                text.setTextAlign(Paint.Align.LEFT);
                text.setTextSize(19);
                text.setColor(0xFFFFFFFF);
                c.drawText(MENU_ROWS[i], row.left + 56, cy + 7, text);
            }
        }

        private boolean drawZoom(Canvas c, int w, int h) {
            c.drawColor(0xFF000000);
            Photos.Photo p = current();
            Bitmap b = picture(p);
            if (b == null) return false;
            float vw = 1f / zoom, vh = 1f / zoom; // the part on screen, as fractions of the photo
            float cx = Math.max(vw / 2, Math.min(1 - vw / 2, (2 * (part % 3) + 1) / 6f));
            float cy = Math.max(vh / 2, Math.min(1 - vh / 2, (2 * (part / 3) + 1) / 6f));
            float[] v = {cx - vw / 2, cy - vh / 2, cx + vw / 2, cy + vh / 2};
            String key = p.path + "@" + zoom + "/" + part;
            if (zoom > 1 && key.equals(zoomKey) && zoomed != null) {
                photo(c, zoomed, w, h);
            } else {
                // Blow up the screen-size picture right away; the sharp part replaces it when it's decoded.
                Rect src = new Rect((int) (v[0] * b.getWidth()), (int) (v[1] * b.getHeight()), (int) (v[2] * b.getWidth()), (int) (v[3] * b.getHeight()));
                c.drawBitmap(b, src, fit(src.width(), src.height(), w, h), pic);
                if (zoom > 1 && !key.equals(wantRegionKey) && !key.equals(zoomKey) && !broken.contains(p.path)) {
                    wantRegion = p;
                    wantRegionRect = v;
                    wantRegionKey = key;
                }
            }
            // "2x" pill and a map of where you are.
            text.setTextSize(16);
            text.setTextAlign(Paint.Align.CENTER);
            fill.setColor(ORANGE);
            c.drawRoundRect(new RectF(16, 14, 62, 40), 13, 13, fill);
            text.setColor(0xFFFFFFFF);
            c.drawText(zoom + "x", 39, 33, text);
            float mw = 84, mh = mw * b.getHeight() / b.getWidth();
            if (mh > 84) {
                mw = mw * 84 / mh;
                mh = 84;
            }
            RectF map = new RectF(w - 16 - mw, h - 16 - mh, w - 16, h - 16);
            pic.setAlpha(200);
            c.drawBitmap(b, null, map, pic);
            pic.setAlpha(255);
            line.setColor(Ui.GRAY);
            line.setStrokeWidth(1.5f);
            c.drawRect(map, line);
            line.setColor(0xFFFFFFFF);
            line.setStrokeWidth(2);
            c.drawRect(map.left + v[0] * mw, map.top + v[1] * mh, map.left + v[2] * mw, map.top + v[3] * mh, line);
            return false;
        }

        private boolean drawShow(Canvas c, int w, int h) {
            c.drawColor(0xFF000000);
            long now = SystemClock.uptimeMillis();
            float t = Math.min(1, (now - animStart) / (float) FADE_MS);
            boolean fading = animFrom != null && t < 1;
            if (fading) photo(c, animFrom, w, h);
            else animFrom = null;
            pic.setAlpha(fading ? (int) (255 * t) : 255);
            photo(c, picture(current()), w, h);
            pic.setAlpha(255);

            fill.setShader(new LinearGradient(0, 0, 0, 76, 0xAA000000, 0x00000000, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, 76, fill);
            fill.setShader(null);
            int n = album.photos.size();
            float done = Math.min(1, (now - shownAt) / (float) SHOW_MS);
            if (n <= 40) { // one bar per photo
                float gap = 4, bw = (w - 36 - gap * (n - 1)) / n;
                for (int i = 0; i < n; i++) {
                    float x = 18 + i * (bw + gap);
                    bar(c, x, bw, i < index ? 1 : i == index ? done : 0);
                }
            } else {
                bar(c, 18, w - 36, (index + done) / n);
            }
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(18);
            text.setColor(0xFFFFFFFF);
            c.drawText(Ui.fit(album.name, text, w - 36), 18, 42, text);
            text.setTextSize(14);
            text.setColor(0xFFD1D1D6);
            c.drawText(dateFormat.format(new Date(current().date)), 18, 62, text);

            Player.Song song = Player.current();
            if (song != null) {
                text.setTextSize(15);
                String s = Ui.fit(song.title, text, 280);
                RectF chip = new RectF(16, h - 50, 16 + 46 + text.measureText(s), h - 16);
                fill.setColor(0xCC1C1C1E);
                c.drawRoundRect(chip, 17, 17, fill);
                fill.setColor(RED);
                line.setColor(RED);
                Ui.note(c, chip.left + 20, chip.centerY(), 2.2f, fill, line);
                text.setColor(0xFFFFFFFF);
                c.drawText(s, chip.left + 36, chip.centerY() + 5, text);
            }
            return fading;
        }

        private void bar(Canvas c, float x, float bw, float amount) {
            fill.setColor(0x55FFFFFF);
            c.drawRoundRect(new RectF(x, 10, x + bw, 13), 1.5f, 1.5f, fill);
            if (amount <= 0) return;
            fill.setColor(0xFFFFFFFF);
            c.drawRoundRect(new RectF(x, 10, x + bw * amount, 13), 1.5f, 1.5f, fill);
        }

        // ---- Small pieces

        private void title(Canvas c, String name, String count, int w) {
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(24);
            text.setColor(TEAL);
            c.drawText(Ui.fit(name, text, w - 160), 18, 66, text);
            if (count == null) return;
            text.setTextAlign(Paint.Align.RIGHT);
            text.setTextSize(16);
            text.setColor(Ui.GRAY);
            c.drawText(count, w - 18, 66, text);
        }

        private void center(Canvas c, int w, int h, String big, String small) {
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(20);
            text.setColor(0xFFFFFFFF);
            c.drawText(big, w / 2f, h / 2f + 10, text);
            if (small == null) return;
            text.setTextSize(16);
            text.setColor(Ui.GRAY);
            c.drawText(small, w / 2f, h / 2f + 38, text);
        }

        /** Center-cropped into a rounded rectangle; a plain dark tile while it loads. */
        private void tile(Canvas c, Bitmap b, RectF r, float radius) {
            if (b == null) {
                fill.setColor(Ui.CELL);
                c.drawRoundRect(r, radius, radius, fill);
                return;
            }
            BitmapShader s = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float k = Math.max(r.width() / b.getWidth(), r.height() / b.getHeight());
            m.setScale(k, k);
            m.postTranslate(r.centerX() - b.getWidth() * k / 2, r.centerY() - b.getHeight() * k / 2);
            s.setLocalMatrix(m);
            pic.setShader(s);
            c.drawRoundRect(r, radius, radius, pic);
            pic.setShader(null);
        }

        /** The whole photo fitted to the screen. */
        private void photo(Canvas c, Bitmap b, int w, int h) {
            if (b != null) c.drawBitmap(b, null, fit(b.getWidth(), b.getHeight(), w, h), pic);
        }

        private RectF fit(float iw, float ih, int w, int h) {
            float k = Math.min(w / iw, h / ih), dw = iw * k, dh = ih * k;
            return new RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2);
        }

        private RectF grow(RectF r, float k) {
            float dx = r.width() * (k - 1) / 2, dy = r.height() * (k - 1) / 2;
            return new RectF(r.left - dx, r.top - dy, r.right + dx, r.bottom + dy);
        }

        private void ring(Canvas c, RectF r, float radius) {
            line.setColor(0xFFFFFFFF);
            line.setStrokeWidth(3);
            c.drawRoundRect(r, radius, radius, line);
        }

        private void play(Canvas c, float cx, float cy, float s) {
            Path t = new Path();
            t.moveTo(cx - s * 0.7f, cy - s);
            t.lineTo(cx + s, cy);
            t.lineTo(cx - s * 0.7f, cy + s);
            t.close();
            c.drawPath(t, fill);
        }

        private void toast(Canvas c, int w, int h) {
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
