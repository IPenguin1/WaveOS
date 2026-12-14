package com.waveos.home;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Opens WaveOS, locked, when the player finishes starting. Solar stays the system home underneath, as a fallback. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        c.startActivities(new Intent[]{
                new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                new Intent(c, LockActivity.class)});
    }
}
