package com.waveos.home;

import android.app.Activity;
import android.os.Handler;
import android.view.KeyEvent;
import android.view.View;

/** Shared Y1 controls for every WaveOS screen. Keys measured with the test app. */
abstract class WaveActivity extends Activity {
    final Handler handler = new Handler();
    View view;
    String message;
    private boolean enterDown, held;

    private final Runnable tick = new Runnable() {
        public void run() {
            view.invalidate();
            handler.postDelayed(this, tickMs());
        }
    };
    private final Runnable clearMessage = new Runnable() {
        public void run() {
            message = null;
            view.invalidate();
        }
    };
    /** A middle press Solar called "long" whose release it ate, and no hold repeat came: it was a slow tap. */
    private final Runnable slowTap = new Runnable() {
        public void run() {
            if (enterDown && !held) {
                enterDown = false;
                onSelect();
            }
        }
    };
    private final Runnable redraw = new Runnable() {
        public void run() {
            view.invalidate();
        }
    };

    long tickMs() {
        return 30000;
    }

    abstract void onWheel(int step);

    abstract void onSelect();

    void onHold() {
    }

    void say(String m) {
        message = m;
        handler.removeCallbacks(clearMessage);
        handler.postDelayed(clearMessage, 1500);
        view.invalidate();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Player.listener = redraw;
        handler.post(tick);
    }

    @Override
    protected void onPause() {
        if (Player.listener == redraw) Player.listener = null;
        handler.removeCallbacks(tick);
        handler.removeCallbacks(slowTap);
        enterDown = false;
        super.onPause();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN, first = down && e.getRepeatCount() == 0;

        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_MEDIA_PAUSE: // wheel turned right
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (down) onWheel(1);
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY: // wheel turned left
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_UP:
                if (down) onWheel(-1);
                return true;
            case KeyEvent.KEYCODE_ENTER: // middle button: tap = select, hold = favorite
            case KeyEvent.KEYCODE_DPAD_CENTER:
                // Measured on the Y1: taps last up to ~0.3 s with no repeats; a hold starts
                // repeating at ~0.5 s. So the first repeat is the hold. Every UP is flagged
                // cancelled on this device, so that flag means nothing here.
                handler.removeCallbacks(slowTap);
                if (first) {
                    enterDown = true;
                    held = false;
                } else if (down) {
                    if (enterDown && !held) {
                        held = true;
                        onHold();
                    }
                } else {
                    // Only act on a press that started on this screen.
                    if (enterDown && !held) onSelect();
                    enterDown = false;
                }
                return true;
            case KeyEvent.KEYCODE_MENU:
                // Solar (SolarContextBridgeY1) calls any middle press over 280 ms "long": it sends MENU
                // and eats the release. Hold repeats start ~500 ms in, so if none arrive by then it was a tap.
                if (first && enterDown && !held) handler.postDelayed(slowTap, 400);
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: // bottom
            case KeyEvent.KEYCODE_HEADSETHOOK:
                if (first) Player.toggle();
                return true;
            case KeyEvent.KEYCODE_MEDIA_NEXT: // right
                if (first) Player.next();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS: // left
                if (first) Player.prev();
                return true;
        }
        return super.dispatchKeyEvent(e); // top button (BACK) goes back
    }
}
