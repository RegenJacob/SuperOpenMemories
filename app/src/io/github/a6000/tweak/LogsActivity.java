package io.github.a6000.tweak;

import android.os.Bundle;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;

/**
 * The Logs tab: power-on settings and their current state, the power-on log (boot.log, written by
 * BootReceiver and root/boot.sh), and this app session's log. Refreshed every time it is shown.
 */
public class LogsActivity extends BaseActivity {
    private TextView text;
    private ScrollView scroll;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        text = new TextView(this);
        text.setTextSize(14);
        scroll = new ScrollView(this);
        scroll.addView(text);
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        StringBuilder sb = new StringBuilder();

        sb.append("== Power-on settings ==\n");
        sb.append("Wifi:   ").append(onOff(Config.get(Config.WIFI, false))).append('\n');
        int telnet = Daemons.telnetPid();
        sb.append("Telnet: ").append(onOff(Config.get(Config.TELNET, false)))
                .append(telnet != -1 ? "  (running, pid " + telnet + ")" : "  (not running)").append('\n');
        int adb = Daemons.adbPid(this);
        sb.append("ADB:    ").append(onOff(Config.get(Config.ADB, false)))
                .append(adb != -1 ? "  (running, pid " + adb + ")" : "  (not running)").append('\n');
        for (Patches.Patch p : Patches.load(this)) {
            String status = p.getStatus();
            sb.append("Patch ").append(p.name).append(": ").append(onOff(p.isEnabled()))
                    .append("  (").append(status != null ? status : "not run yet").append(")\n");
        }

        sb.append("\n== Power-on log (newest last) ==\n");
        appendFile(sb, Config.LOG);

        sb.append("\n== App log (this session) ==\n");
        sb.append(Logger.getLogs());

        text.setText(sb);
        scroll.post(() -> scroll.fullScroll(ScrollView.FOCUS_UP));
    }

    private static String onOff(boolean on) {
        return on ? "on " : "off";
    }

    private static void appendFile(StringBuilder sb, java.io.File file) {
        try {
            BufferedReader r = new BufferedReader(new FileReader(file));
            String line;
            while ((line = r.readLine()) != null)
                sb.append(line).append('\n');
            r.close();
        } catch (IOException e) {
            sb.append("(none yet)\n");
        }
    }
}
