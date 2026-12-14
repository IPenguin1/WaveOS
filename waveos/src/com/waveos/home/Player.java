package com.waveos.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Song library, favorites and the one MediaPlayer, shared by every screen. */
final class Player {
    static final class Song {
        final String path, title, artist;

        Song(String path, String title, String artist) {
            this.path = path;
            this.title = title;
            this.artist = artist;
        }
    }

    static List<Song> all; // null until the first scan finishes
    static Runnable listener;
    private static boolean loading;
    private static List<Song> queue = new ArrayList<Song>();
    private static int index = -1;
    // shortcut: player lives in the app process, not a Service; music may stop if Android kills WaveOS in the background. Move into a foreground Service if that happens.
    private static MediaPlayer mp;
    private static boolean ready;
    private static SharedPreferences prefs;
    private static Set<String> favs = new HashSet<String>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Player() {
    }

    static void load(Context c) {
        if (prefs == null) {
            prefs = c.getApplicationContext().getSharedPreferences("waveos", Context.MODE_PRIVATE);
            favs = new HashSet<String>(prefs.getStringSet("favorites", new HashSet<String>()));
        }
        if (all != null) return;
        rescan();
    }

    /** Look for songs again, keeping the old list on screen until the new one is ready. */
    static void rescan() {
        if (loading) return;
        loading = true;
        new Thread(new Runnable() {
            public void run() {
                final List<Song> found = scanAll();
                MAIN.post(new Runnable() {
                    public void run() {
                        all = found;
                        loading = false;
                        changed();
                    }
                });
            }
        }).start();
    }

    private static List<Song> scanAll() {
        List<File> files = new ArrayList<File>();
        Set<String> roots = new HashSet<String>();
        for (File root : new File[]{Environment.getExternalStorageDirectory(), new File("/storage/sdcard1")}) {
            try {
                if (roots.add(root.getCanonicalPath())) scan(root, files, 0);
            } catch (IOException ignored) {
            }
        }
        List<Song> songs = new ArrayList<Song>();
        MediaMetadataRetriever m = new MediaMetadataRetriever();
        for (File f : files) {
            String name = f.getName(), title = null, artist = null;
            try {
                m.setDataSource(f.getPath());
                title = m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
                artist = m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);
            } catch (RuntimeException ignored) { // unreadable tags: fall back to the file name
            }
            if (title == null || title.trim().isEmpty()) title = name.substring(0, name.lastIndexOf('.'));
            songs.add(new Song(f.getPath(), title.trim(), artist == null ? "" : artist.trim()));
        }
        m.release();
        Collections.sort(songs, new Comparator<Song>() {
            public int compare(Song a, Song b) {
                return a.title.compareToIgnoreCase(b.title);
            }
        });
        return songs;
    }

    private static void scan(File dir, List<File> out, int depth) {
        File[] list = dir.listFiles();
        if (list == null || depth > 8) return;
        for (File f : list) {
            String n = f.getName(), lower = n.toLowerCase(Locale.US);
            if (n.startsWith(".")) continue; // .rockbox, .android_secure
            if (f.isDirectory()) {
                if (depth == 0 && (n.equals("Android") || n.equals("LOST.DIR"))) continue;
                scan(f, out, depth + 1);
            } else if (isSong(lower)) {
                out.add(f);
            }
        }
    }

    static List<Song> favorites() {
        if (all == null) return null;
        List<Song> out = new ArrayList<Song>();
        for (Song s : all) if (favs.contains(s.path)) out.add(s);
        return out;
    }

    static boolean isFavorite(Song s) {
        return s != null && favs.contains(s.path);
    }

    /** Returns true if the song is now a favorite. */
    static boolean toggleFavorite(Song s) {
        if (!favs.remove(s.path)) favs.add(s.path);
        prefs.edit().putStringSet("favorites", new HashSet<String>(favs)).apply();
        changed();
        return favs.contains(s.path);
    }

    static void play(List<Song> list, int i) {
        queue = new ArrayList<Song>(list);
        start(i);
    }

    private static void start(int i) {
        if (i < 0 || i >= queue.size()) return;
        index = i;
        if (mp == null) {
            mp = new MediaPlayer();
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                public void onCompletion(MediaPlayer p) {
                    if (index + 1 < queue.size()) start(index + 1); // stops after the last song
                    else changed();
                }
            });
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                public boolean onError(MediaPlayer p, int what, int extra) {
                    ready = false;
                    changed();
                    return true;
                }
            });
        }
        mp.reset();
        try {
            mp.setDataSource(queue.get(i).path);
            mp.prepare();
            mp.start();
            ready = true;
        } catch (IOException e) {
            ready = false;
        } catch (RuntimeException e) {
            ready = false;
        }
        changed();
    }

    static Song current() {
        return index >= 0 && index < queue.size() ? queue.get(index) : null;
    }

    static int position() {
        return ready ? mp.getCurrentPosition() : 0;
    }

    static int duration() {
        return ready ? mp.getDuration() : 0;
    }

    static boolean playing() {
        return ready && mp.isPlaying();
    }

    static boolean failed() {
        return current() != null && !ready;
    }

    static int index() {
        return index;
    }

    static int count() {
        return queue.size();
    }

    static void toggle() {
        if (current() == null) {
            if (all != null && !all.isEmpty()) play(all, 0); // nothing chosen yet: start the A-Z list
            return;
        }
        if (!ready) return;
        if (mp.isPlaying()) mp.pause();
        else mp.start();
        changed();
    }

    static void next() {
        if (current() != null && index + 1 < queue.size()) start(index + 1);
    }

    static void prev() {
        if (current() == null) return;
        if (position() > 3000 || index == 0) {
            if (ready) mp.seekTo(0);
            changed();
        } else {
            start(index - 1);
        }
    }

    static boolean isSong(String lowerName) {
        return lowerName.endsWith(".mp3") || lowerName.endsWith(".m4a") || lowerName.endsWith(".aac")
                || lowerName.endsWith(".ogg") || lowerName.endsWith(".flac") || lowerName.endsWith(".wav");
    }

    private static void changed() {
        if (listener != null) listener.run();
    }
}
