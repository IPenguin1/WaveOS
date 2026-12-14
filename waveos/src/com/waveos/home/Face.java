package com.waveos.home;

import android.graphics.Color;
import android.os.Environment;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.json.JSONException;
import org.json.JSONObject;

/** A lock screen watch face: one of the built-in layouts plus colors and an optional picture. */
final class Face {
    static final List<String> STYLES = Arrays.asList("modular", "analog", "numerals");

    final String name, style;
    final int background, accent, text;
    final File image; // null = plain background color

    Face(String name, String style, int background, int accent, int text, File image) {
        this.name = name;
        this.style = style;
        this.background = background;
        this.accent = accent;
        this.text = text;
        this.image = image;
    }

    static File folder() {
        return new File(Environment.getExternalStorageDirectory(), "WaveOS/faces");
    }

    /** Built-in faces, then every valid WaveOS/faces/<name>/face.json on the player. */
    static List<Face> load() {
        List<Face> faces = new ArrayList<Face>();
        faces.add(new Face("Modular", "modular", 0xFF000000, 0xFFFF9500, 0xFFFFFFFF, null));
        faces.add(new Face("Analog", "analog", 0xFF04070D, 0xFFFF9500, 0xFFFFFFFF, null));
        faces.add(new Face("Numerals", "numerals", 0xFF000000, 0xFF0FB5AE, 0xFFFFFFFF, null));
        if (!folder().exists()) addExample();
        File[] dirs = folder().listFiles();
        if (dirs != null) {
            Arrays.sort(dirs);
            for (File d : dirs) {
                Face f = read(d);
                if (f != null) faces.add(f);
            }
        }
        return faces;
    }

    /** Face files come from anyone, so a bad one is skipped instead of crashing the lock screen. */
    static Face read(File dir) {
        File json = new File(dir, "face.json");
        if (!dir.isDirectory() || !json.isFile() || json.length() > 16 * 1024) return null;
        try {
            JSONObject o = new JSONObject(readText(json));
            String style = o.optString("style", "modular").toLowerCase();
            if (!STYLES.contains(style)) return null;
            File image = null;
            String img = o.optString("image", "");
            if (!img.isEmpty()) {
                File f = new File(dir, img);
                // The picture must sit inside the face's own folder.
                if (f.isFile() && f.getCanonicalPath().startsWith(dir.getCanonicalPath() + File.separator)) image = f;
            }
            return new Face(o.optString("name", dir.getName()), style,
                    color(o, "background", 0xFF000000), color(o, "accent", 0xFFFF9500), color(o, "text", 0xFFFFFFFF), image);
        } catch (JSONException e) {
            return null;
        } catch (IOException e) {
            return null;
        } catch (IllegalArgumentException e) { // bad color like "#zz"
            return null;
        }
    }

    /** First run: make the faces folder with one example people can copy over USB and edit. */
    private static void addExample() {
        File d = new File(folder(), "sunset");
        if (!d.mkdirs()) return;
        try {
            FileOutputStream out = new FileOutputStream(new File(d, "face.json"));
            try {
                out.write(("{\n  \"name\": \"Sunset\",\n  \"style\": \"numerals\",\n  \"background\": \"#1a0b2e\",\n"
                        + "  \"accent\": \"#ff6b35\",\n  \"text\": \"#ffffff\"\n}\n").getBytes("UTF-8"));
            } finally {
                out.close();
            }
        } catch (IOException e) {
            // No example is fine; the built-in faces still work.
        }
    }

    private static int color(JSONObject o, String key, int fallback) {
        String s = o.optString(key, "");
        return s.isEmpty() ? fallback : Color.parseColor(s);
    }

    private static String readText(File f) throws IOException {
        InputStream in = new FileInputStream(f);
        try {
            byte[] b = new byte[(int) f.length()];
            int n = 0;
            while (n < b.length) {
                int r = in.read(b, n, b.length - n);
                if (r < 0) break;
                n += r;
            }
            return new String(b, 0, n, "UTF-8");
        } finally {
            in.close();
        }
    }
}
