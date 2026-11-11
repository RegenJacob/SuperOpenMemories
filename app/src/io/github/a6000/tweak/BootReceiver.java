package io.github.a6000.tweak;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.wifi.WifiManager;
import android.os.SystemClock;

/**
 * Power-on actions. Power-on resumes a RAM snapshot of Android, so BOOT_COMPLETED never comes;
 * instead PackageManager re-registers every app from flash and re-broadcasts PACKAGE_ADDED (one
 * per app) and Sony's PACKAGE_LIST_ADDED about 2 s in. See AndroidManifest.xml.
 */
public class BootReceiver extends BroadcastReceiver {
    /** Run once per burst of PACKAGE_ADDED broadcasts. */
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

        if (Config.get(Config.WIFI, false)) {
            ((WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE)).setWifiEnabled(true);
            Config.log(reason, "wifi: enabled");
        }
        if (Config.get(Config.TELNET, false))
            run(reason, "telnet", () -> Daemons.startTelnet());
        if (Config.get(Config.ADB, false))
            run(reason, "adb", () -> Daemons.startAdb(context));
        run(reason, "patches", () -> Patches.runBootScript(context, reason));
    }

    private interface Action {
        void run() throws Exception;
    }

    private static void run(String reason, String what, Action action) {
        try {
            action.run();
            Config.log(reason, what + ": started");
        } catch (Exception e) {
            Config.log(reason, what + ": FAILED: " + e);
        }
    }
}
