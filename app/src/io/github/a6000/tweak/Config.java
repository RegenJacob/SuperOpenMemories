package io.github.a6000.tweak;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeoutException;

/**
 * Settings for power-on actions, in boot.conf ("key=0|1" lines; read by root/boot.sh too).
 *
 * It lives on the Android /data partition, which persists; /data/data (and so SharedPreferences)
 * is a RAM disk rebuilt at every power-on. Writes go through the root shell since the app may not
 * be allowed to write there.
 */
public class Config {
    /** As seen from the camera's main Linux side (root shell, boot.sh). */
    public static final String ROOT_DIR = "/android/data/local/a6000tweak";
    /** The same directory as seen from inside the Android chroot (this app). */
    public static final File DIR = new File(ROOT_DIR.substring("/android".length()));
    public static final File CONF = new File(DIR, "boot.conf");
    public static final File LOG = new File(DIR, "boot.log");
    public static final File STATUS = new File(DIR, "status");
    /** This app's environment as shell exports, for root/watch.sh to run `am` in the chroot. */
    public static final File ENV = new File(DIR, "android.env");

    public static final String WIFI = "wifi";
    public static final String TELNET = "telnet";
    public static final String ADB = "adb";

    /**
     * Appends a line to boot.log in boot.sh's format. boot.sh makes the file writable for the app;
     * before its first run (fresh install) this is silently dropped.
     */
    public static void log(String reason, String msg) {
        String line = new SimpleDateFormat("MM-dd HH:mm:ss").format(new Date()) + " [" + reason + "] " + msg + "\n";
        try {
            FileWriter w = new FileWriter(LOG, true);
            w.write(line);
            w.close();
        } catch (IOException e) {
            Logger.error("Config.log", line.trim());
        }
        Logger.info("Config.log", line.trim());
    }

    public static void saveEnvironment() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : System.getenv().entrySet()) {
            if (e.getKey().matches("[A-Z_][A-Z0-9_]*") && e.getValue().indexOf('\'') < 0)
                sb.append("export ").append(e.getKey()).append("='").append(e.getValue()).append("'\n");
        }
        try {
            FileWriter w = new FileWriter(ENV);
            w.write(sb.toString());
            w.close();
        } catch (IOException e) {
            Logger.error("Config.saveEnvironment", e);
        }
    }

    public static String patchKey(String patchName) {
        return "patch_" + patchName;
    }

    /** Parses a "key=value" file, ignoring anything else. Missing file = empty. */
    public static Map<String, String> readKeyValues(File file) {
        Map<String, String> map = new HashMap<String, String>();
        try {
            BufferedReader r = new BufferedReader(new FileReader(file));
            String line;
            while ((line = r.readLine()) != null) {
                int i = line.indexOf('=');
                if (i > 0 && !line.startsWith("#"))
                    map.put(line.substring(0, i).trim(), line.substring(i + 1).trim());
            }
            r.close();
        } catch (IOException e) {
            // No file yet
        }
        return map;
    }

    public static boolean get(String key, boolean def) {
        String v = readKeyValues(CONF).get(key);
        return v == null ? def : v.equals("1");
    }

    public static void set(final String key, boolean value) throws NativeException {
        if (!key.matches("[a-z0-9_]+"))
            throw new IllegalArgumentException("Bad config key: " + key);
        final String v = value ? "1" : "0";
        Shell.exec("B=/bin/busybox;$B mkdir -p " + ROOT_DIR + ";cd " + ROOT_DIR +
                "&&{ $B grep -v '^" + key + "=' boot.conf;echo " + key + "=" + v + ";}>c.tmp;$B mv c.tmp boot.conf");
        try {
            Condition.waitFor(() -> v.equals(readKeyValues(CONF).get(key)), 200, 3000);
        } catch (InterruptedException | TimeoutException e) {
            throw new NativeException("Could not save setting " + key + " to " + CONF);
        }
        Logger.info("Config.set", key + "=" + v);
    }
}
