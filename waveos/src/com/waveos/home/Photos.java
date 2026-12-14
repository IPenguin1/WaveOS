package com.waveos.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.media.ExifInterface;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Every picture on the player: folder albums, month memories, favorites, and decoding at the size a screen needs. */
final class Photos {
    static final int THUMB = 160; // short side of a cached thumbnail; the biggest card is ~150 px

    static final class Photo {
        final String path;
        final long date;
        final int rotation; // degrees clockwise to stand the picture upright (from EXIF)

        Photo(String path, long date, int rotation) {
            this.path = path;
            this.date = date;
            this.rotation = rotation;
        }
    }

    static final class Album {
        final String name;
        final List<Photo> photos; // newest first
        final boolean favorites;

        Album(String name, List<Photo> photos, boolean favorites) {
            this.name = name;
            this.photos = photos;
            this.favorites = favorites;
        }
    }

    static List<Album> memories, folders; // null until the first scan finishes
    static Runnable listener;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final Comparator<Photo> NEWEST_FIRST = new Comparator<Photo>() {
        public int compare(Photo a, Photo b) {
            return a.date < b.date ? 1 : a.date > b.date ? -1 : a.path.compareTo(b.path);
        }
    };
    // path -> {file date, photo date, rotation}; only the scan thread touches it, so EXIF is read once per file.
    private static final Map<String, long[]> known = new HashMap<String, long[]>();
    private static final Set<String> favs = new HashSet<String>();
    private static SharedPreferences prefs;
    private static boolean scanning;

    private Photos() {
    }

    static void load(Context c) {
        if (prefs == null) {
            prefs = c.getApplicationContext().getSharedPreferences("waveos", Context.MODE_PRIVATE);
            favs.addAll(prefs.getStringSet("photoFavorites", Collections.<String>emptySet()));
        }
        rescan();
    }

    static void rescan() {
        if (scanning) return;
        scanning = true;
        new Thread() {
            public void run() {
                final List<Photo> all = scanAll();
                main.post(new Runnable() {
                    public void run() {
                        group(all);
                        scanning = false;
                        if (listener != null) listener.run();
                    }
                });
            }
        }.start();
    }

    private static List<Photo> scanAll() {
        List<File> files = new ArrayList<File>();
        Set<String> roots = new HashSet<String>();
        for (File root : new File[]{Environment.getExternalStorageDirectory(), new File("/storage/sdcard1")}) {
            try {
                if (roots.add(root.getCanonicalPath())) scan(root, files, 0);
            } catch (IOException ignored) {
            }
        }
        SimpleDateFormat exifDate = new SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US);
        exifDate.setLenient(false); // "0000:00:00 00:00:00" from some cameras must fall back to the file date
        List<Photo> out = new ArrayList<Photo>();
        for (File f : files) {
            long[] k = known.get(f.getPath());
            if (k == null || k[0] != f.lastModified()) {
                k = new long[]{f.lastModified(), f.lastModified(), 0};
                try {
                    ExifInterface e = new ExifInterface(f.getPath());
                    int o = e.getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
                    k[2] = o == 6 ? 90 : o == 3 ? 180 : o == 8 ? 270 : 0;
                    String d = e.getAttribute("DateTimeOriginal");
                    if (d == null) d = e.getAttribute(ExifInterface.TAG_DATETIME);
                    if (d != null) k[1] = exifDate.parse(d.trim()).getTime();
                } catch (Exception ignored) { // no EXIF (PNG) or a bad date: keep the file date
                }
                known.put(f.getPath(), k);
            }
            out.add(new Photo(f.getPath(), k[1], (int) k[2]));
        }
        Collections.sort(out, NEWEST_FIRST);
        return out;
    }

    private static void scan(File dir, List<File> out, int depth) {
        File[] list = dir.listFiles();
        if (list == null || depth > 8) return;
        for (File f : list) {
            String n = f.getName(), lower = n.toLowerCase(Locale.US);
            if (n.startsWith(".")) continue; // hidden folders, including the thumbnail cache
            if (f.isDirectory()) {
                if (depth == 0 && (n.equals("Android") || n.equals("LOST.DIR") || n.equals("WaveOS"))) continue;
                scan(f, out, depth + 1);
            } else if ((lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png"))
                    && !lower.startsWith("cover.") && !lower.startsWith("folder.") && !lower.startsWith("albumart")) {
                out.add(f); // album covers that sit in music folders aren't photos
            }
        }
    }

    /** All is newest first, so months come out newest first too. */
    private static void group(List<Photo> all) {
        Map<String, List<Photo>> byFolder = new HashMap<String, List<Photo>>();
        Map<String, List<Photo>> byMonth = new LinkedHashMap<String, List<Photo>>();
        SimpleDateFormat month = new SimpleDateFormat("MMMM yyyy", Locale.getDefault());
        for (Photo p : all) {
            add(byFolder, new File(p.path).getParent(), p);
            add(byMonth, month.format(new Date(p.date)), p);
        }
        List<Album> f = new ArrayList<Album>(), m = new ArrayList<Album>();
        for (Map.Entry<String, List<Photo>> e : byFolder.entrySet()) {
            f.add(new Album(new File(e.getKey()).getName(), e.getValue(), false));
        }
        Collections.sort(f, new Comparator<Album>() {
            public int compare(Album a, Album b) {
                return a.name.compareToIgnoreCase(b.name);
            }
        });
        for (Map.Entry<String, List<Photo>> e : byMonth.entrySet()) m.add(new Album(e.getKey(), e.getValue(), false));
        folders = f;
        memories = m;
    }

    private static void add(Map<String, List<Photo>> map, String key, Photo p) {
        List<Photo> l = map.get(key);
        if (l == null) map.put(key, l = new ArrayList<Photo>());
        l.add(p);
    }

    static Album favorites() {
        List<Photo> out = new ArrayList<Photo>();
        if (folders != null) for (Album a : folders) for (Photo p : a.photos) if (favs.contains(p.path)) out.add(p);
        Collections.sort(out, NEWEST_FIRST);
        return new Album("Favorites", out, true);
    }

    static boolean isFavorite(Photo p) {
        return favs.contains(p.path);
    }

    /** Returns true if the photo is now a favorite. */
    static boolean toggleFavorite(Photo p) {
        if (!favs.remove(p.path)) favs.add(p.path);
        prefs.edit().putStringSet("photoFavorites", new HashSet<String>(favs)).apply();
        return favs.contains(p.path);
    }

    // ---- Decoding. These run on a background thread and return null if the file isn't a readable picture.

    /** Small upright picture, short side THUMB, kept in the hidden WaveOS/.thumbs folder for next time. */
    static Bitmap thumb(Photo p) {
        File cache = new File(Environment.getExternalStorageDirectory(), "WaveOS/.thumbs");
        File f = new File(cache, key(p) + ".jpg");
        if (f.isFile()) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
            if (b != null) return b;
        }
        Bitmap b = decode(p, THUMB, THUMB, true);
        if (b == null) return null;
        float k = (float) THUMB / Math.min(b.getWidth(), b.getHeight());
        if (k < 1) {
            Bitmap small = Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * k), Math.round(b.getHeight() * k), true);
            if (small != b) b.recycle();
            b = small;
        }
        try {
            if (cache.mkdirs()) new File(cache, ".nomedia").createNewFile(); // keep thumbnails out of other gallery apps
        } catch (IOException ignored) {
        }
        // shortcut: old thumbnails of changed or deleted photos stay in the cache; clear it if it ever gets big.
        save(b, f, 85);
        return b;
    }

    /** The whole photo, upright, just big enough to fill a w x h screen when fitted. */
    static Bitmap full(Photo p, int w, int h) {
        return decode(p, w, h, false);
    }

    /** Part of the photo, given as fractions of the upright picture, decoded about w x h. */
    static Bitmap region(Photo p, float l, float t, float r, float b, int w, int h) {
        try {
            BitmapRegionDecoder d = BitmapRegionDecoder.newInstance(p.path, false);
            try {
                int rw = d.getWidth(), rh = d.getHeight();
                boolean side = p.rotation % 180 != 0;
                int uw = side ? rh : rw, uh = side ? rw : rh; // upright size
                float x0 = l * uw, x1 = r * uw, y0 = t * uh, y1 = b * uh;
                Rect raw; // the same area in the file's own (unrotated) pixels
                if (p.rotation == 90) raw = new Rect((int) y0, (int) (rh - x1), (int) y1, (int) (rh - x0));
                else if (p.rotation == 180) raw = new Rect((int) (rw - x1), (int) (rh - y1), (int) (rw - x0), (int) (rh - y0));
                else if (p.rotation == 270) raw = new Rect((int) (rw - y1), (int) x0, (int) (rw - y0), (int) x1);
                else raw = new Rect((int) x0, (int) y0, (int) x1, (int) y1);
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inPreferredConfig = Bitmap.Config.RGB_565;
                o.inSampleSize = sample(Math.min(w / (x1 - x0), h / (y1 - y0)));
                return rotate(d.decodeRegion(raw, o), p.rotation);
            } finally {
                d.recycle();
            }
        } catch (IOException e) {
            return null;
        } catch (RuntimeException e) { // a PNG the region decoder can't read, or a bad rectangle
            return null;
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    /** Crops the photo to the lock screen's size and makes it the "My photo" face (see FACES.md). */
    static boolean setLockScreen(Photo p) {
        Bitmap b = decode(p, 480, 360, true);
        if (b == null) return false;
        Bitmap out = Bitmap.createBitmap(480, 360, Bitmap.Config.RGB_565);
        float k = Math.max(480f / b.getWidth(), 360f / b.getHeight());
        Matrix m = new Matrix();
        m.setScale(k, k);
        m.postTranslate((480 - b.getWidth() * k) / 2, (360 - b.getHeight() * k) / 2);
        new Canvas(out).drawBitmap(b, m, new Paint(Paint.FILTER_BITMAP_FLAG));
        b.recycle();
        File dir = new File(Face.folder(), "my-photo");
        dir.mkdirs();
        boolean ok = save(out, new File(dir, "background.jpg"), 90);
        out.recycle();
        try {
            FileOutputStream f = new FileOutputStream(new File(dir, "face.json"));
            try {
                f.write("{\n  \"name\": \"My photo\",\n  \"style\": \"modular\",\n  \"image\": \"background.jpg\"\n}\n".getBytes("UTF-8"));
            } finally {
                f.close();
            }
        } catch (IOException e) {
            ok = false;
        }
        if (ok) prefs.edit().putString("face", "My photo").apply();
        return ok;
    }

    /** Decodes small with inSampleSize (never the full photo), then stands it upright. cover = fill w x h, else fit inside. */
    private static Bitmap decode(Photo p, int w, int h, boolean cover) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(p.path, o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        boolean side = p.rotation % 180 != 0;
        float uw = side ? o.outHeight : o.outWidth, uh = side ? o.outWidth : o.outHeight;
        o.inSampleSize = sample(cover ? Math.max(w / uw, h / uh) : Math.min(w / uw, h / uh));
        o.inJustDecodeBounds = false;
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        try {
            return rotate(BitmapFactory.decodeFile(p.path, o), p.rotation);
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    /** Biggest power of two that still leaves the picture at least `scale` of its size. */
    private static int sample(float scale) {
        int s = 1;
        while (s * 2 * scale <= 1) s *= 2;
        return s;
    }

    private static Bitmap rotate(Bitmap b, int degrees) {
        if (b == null || degrees == 0) return b;
        Matrix m = new Matrix();
        m.postRotate(degrees);
        Bitmap r = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        if (r != b) b.recycle();
        return r;
    }

    /** Writes a .part file first so a full card or a pulled cable never leaves half a picture behind. */
    private static boolean save(Bitmap b, File f, int quality) {
        File part = new File(f.getPath() + ".part");
        try {
            FileOutputStream out = new FileOutputStream(part);
            try {
                if (!b.compress(Bitmap.CompressFormat.JPEG, quality, out)) throw new IOException("compress failed");
            } finally {
                out.close();
            }
            if (part.renameTo(f)) return true;
            f.delete(); // some card file systems won't rename over a file
            return part.renameTo(f);
        } catch (IOException e) {
            part.delete();
            return false;
        }
    }

    private static String key(Photo p) {
        try {
            byte[] d = MessageDigest.getInstance("MD5").digest((p.path + "|" + new File(p.path).lastModified()).getBytes("UTF-8"));
            StringBuilder s = new StringBuilder();
            for (byte x : d) s.append(String.format(Locale.US, "%02x", x));
            return s.toString();
        } catch (Exception e) { // MD5 and UTF-8 always exist on Android
            throw new RuntimeException(e);
        }
    }
}
