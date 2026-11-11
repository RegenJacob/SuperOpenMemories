package io.github.a6000.tweak;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.NetworkInfo;
import android.net.wifi.WifiManager;

/** Writes Wi-Fi on/off and connect/disconnect events to the power-on log. */
public class WifiLogger extends BroadcastReceiver {
    /** Last connected state logged; STATE_CHANGE repeats while connected, so log only changes. */
    private static Boolean lastConnected;

    public static String stateName(int state) {
        switch (state) {
            case WifiManager.WIFI_STATE_DISABLING: return "disabling";
            case WifiManager.WIFI_STATE_DISABLED: return "disabled";
            case WifiManager.WIFI_STATE_ENABLING: return "enabling";
            case WifiManager.WIFI_STATE_ENABLED: return "enabled";
            default: return "unknown";
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (WifiManager.WIFI_STATE_CHANGED_ACTION.equals(intent.getAction())) {
            int state = intent.getIntExtra(WifiManager.EXTRA_WIFI_STATE, WifiManager.WIFI_STATE_UNKNOWN);
            Config.log("wifi", "state " + stateName(state));
        } else {
            NetworkInfo info = intent.getParcelableExtra(WifiManager.EXTRA_NETWORK_INFO);
            if (info == null) return;
            boolean connected = info.isConnected();
            if (lastConnected != null && lastConnected == connected) return;
            lastConnected = connected;
            Config.log("wifi", connected ? "connected" : "disconnected (" + info.getDetailedState() + ")");
        }
    }
}
