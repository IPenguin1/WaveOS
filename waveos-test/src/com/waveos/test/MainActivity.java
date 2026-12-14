package com.waveos.test;

import android.app.Activity;
import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.Handler;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.widget.TextView;

/** Shows what each wheel/button press sends, and whether Wi-Fi can turn on and see networks. */
public class MainActivity extends Activity {
    private final Handler handler = new Handler();
    private TextView text;
    private WifiManager wifi;
    private boolean wifiWasOn;
    private String keys = "";

    private final Runnable refresh = new Runnable() {
        public void run() {
            show();
            handler.postDelayed(this, 2000);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        text = new TextView(this);
        text.setTextSize(16);
        text.setPadding(12, 12, 12, 12);
        setContentView(text);

        wifi = (WifiManager) getSystemService(Context.WIFI_SERVICE);
        if (wifi != null) {
            wifiWasOn = wifi.isWifiEnabled();
            wifi.setWifiEnabled(true);
            wifi.startScan();
        }
        handler.post(refresh);
    }

    private void show() {
        String net = "not available";
        if (wifi != null) {
            net = (wifi.isWifiEnabled() ? "on" : "off") + ", networks seen: "
                    + (wifi.getScanResults() == null ? 0 : wifi.getScanResults().size());
        }
        text.setText("WaveOS test\nWi-Fi: " + net
                + "\nTurn the wheel and press each button.\nHold a button to quit.\n" + keys);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        if (e.getRepeatCount() > 0) {
            if (e.getEventTime() - e.getDownTime() > 1500) finish();
            return true;
        }
        keys = KeyEvent.keyCodeToString(e.getKeyCode()) + " (scan " + e.getScanCode() + ")\n" + keys;
        if (keys.length() > 300) keys = keys.substring(0, keys.lastIndexOf('\n', 300) + 1);
        show();
        return true;
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(refresh);
        if (wifi != null && !wifiWasOn) wifi.setWifiEnabled(false);
        super.onDestroy();
    }
}
