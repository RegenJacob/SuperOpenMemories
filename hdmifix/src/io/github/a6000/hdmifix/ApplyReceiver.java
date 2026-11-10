package io.github.a6000.hdmifix;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.util.Log;

/** Re-applies the in-memory patch after every power-on (Android resume) and on boot. */
public class ApplyReceiver extends BroadcastReceiver {
    /** A resume delivers one PACKAGE_ADDED per installed app; run the script once per burst. */
    private static final long DEBOUNCE_MS = 10000;
    private static long lastRun = -DEBOUNCE_MS;

    @Override
    public void onReceive(Context context, Intent intent) {
        long now = SystemClock.elapsedRealtime();
        if (now - lastRun < DEBOUNCE_MS) return;
        lastRun = now;

        String action = intent.getAction();
        String reason = action.endsWith("BOOT_COMPLETED") ? "boot"
                : action.endsWith("RESUME") ? "resume" : "pkgsync";
        try {
            Patcher.run(context, reason);
        } catch (Exception e) {
            Log.e("HdmiFix", "apply failed", e);
        }
    }
}
