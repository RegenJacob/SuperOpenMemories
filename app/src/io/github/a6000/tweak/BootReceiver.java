package io.github.a6000.tweak;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.wifi.WifiManager;
import android.os.SystemClock;
import android.provider.Settings;

import java.util.HashMap;
import java.util.Map;

/**
 * Power-on and app-menu actions.
 *
 * Power-off suspends Android (app processes are killed, Wi-Fi's wpa_supplicant exits) while the
 * camera's Linux side, im.elf and root processes keep running; power-on resumes it. A normal
 * power-on sends no broadcast an app can receive, so root/watch.sh (started here) follows the log
 * and sends POWER_ON ("poweron"). Other triggers:
 * - "pkgsync": the first power-on after an app install re-broadcasts PACKAGE_ADDED (one per app)
 *   and Sony's PACKAGE_LIST_ADDED about 2 s in.
 * - "appmode": Sony's DAConnectionManagerService.BootCompleted when the app menu opens.
 * BOOT_COMPLETED never comes since power-on resumes a RAM snapshot. Memory patches persist in
 * im.elf across power-off, but run boot.sh on every trigger anyway: it only writes when the bytes
 * differ, and it re-patches an im.elf that restarted (e.g. after a battery pull).
 */
public class BootReceiver extends BroadcastReceiver {
    /** Run once per burst of PACKAGE_ADDED broadcasts (debounced per reason). */
    private static final long DEBOUNCE_MS = 10000;
    private static final Map<String, Long> lastRun = new HashMap<String, Long>();
    public static final String ACTION_POWER_ON = "io.github.a6000.tweak.POWER_ON";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        String reason = action.equals(ACTION_POWER_ON) ? "poweron"
                : action.endsWith("BOOT_COMPLETED") ? "boot"
                : action.endsWith("RESUME") ? "resume"
                : action.endsWith("BootCompleted") ? "appmode" : "pkgsync";

        long now = SystemClock.elapsedRealtime();
        Long last = lastRun.get(reason);
        if (last != null && now - last < DEBOUNCE_MS) return;
        lastRun.put(reason, now);

        boolean daemons = Config.get(Config.WIFI, false) || Config.get(Config.TELNET, false) || Config.get(Config.ADB, false);

        if (Config.get(Config.WIFI, false)) {
            WifiManager wifi = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            boolean ok = wifi.setWifiEnabled(true);
            Config.log(reason, "wifi: setWifiEnabled(true) -> " + ok + ", state " + WifiLogger.stateName(wifi.getWifiState())
                    + ", airplane mode " + Settings.System.getInt(context.getContentResolver(), Settings.System.AIRPLANE_MODE_ON, 0));
        }
        if (Config.get(Config.TELNET, false))
            run(reason, "telnet", () -> Daemons.startTelnet());
        if (Config.get(Config.ADB, false))
            run(reason, "adb", () -> Daemons.startAdb(context));
        if (daemons) {
            Config.saveEnvironment();
            run(reason, "power-on watcher", () -> Daemons.startWatcher(context, reason.equals("pkgsync")));
        }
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
