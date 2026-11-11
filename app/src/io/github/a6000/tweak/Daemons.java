package io.github.a6000.tweak;

import android.content.Context;

/** telnetd and adbd. Plain processes: they are gone after every power-off. */
public class Daemons {
    private static final String[] TELNET_CMD = {"busybox", "telnetd", "-l", "sh"};

    public static int telnetPid() {
        return Procfs.findProcess(TELNET_CMD);
    }

    /** Root shell on port 23, no password. */
    public static void startTelnet() throws NativeException {
        if (telnetPid() == -1)
            Shell.exec(join(TELNET_CMD));
    }

    public static void stopTelnet() throws NativeException {
        int pid = telnetPid();
        if (pid != -1)
            Shell.exec("kill -HUP " + pid + " $(ps -o pid= --ppid " + pid + ")");
    }

    private static String adbd(Context context) {
        return context.getApplicationInfo().nativeLibraryDir + "/libadbd.so";
    }

    public static int adbPid(Context context) {
        return Procfs.findProcess(new String[] {adbd(context)});
    }

    /** adbd on port 5555, runs inside the Android chroot. */
    public static void startAdb(Context context) throws NativeException {
        if (adbPid(context) == -1)
            Shell.execAndroid(adbd(context) + " &");
    }

    public static void stopAdb(Context context) throws NativeException {
        int pid = adbPid(context);
        if (pid != -1)
            Shell.exec("kill -HUP " + pid);
    }

    /**
     * Starts root/watch.sh in the background. Without restart it exits at once if one is already
     * running; restart replaces it (an app upgrade leaves the old one running the old script).
     */
    public static void startWatcher(Context context, boolean restart) throws NativeException {
        String dir = "/android/data/lib/" + context.getPackageName() + "/lib";
        Shell.exec("/bin/busybox sh " + dir + "/libwatch.so " + (restart ? "restart" : "start") + " </dev/null >/dev/null 2>&1 &");
    }

    private static String join(String[] parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts)
            sb.append(sb.length() == 0 ? "" : " ").append(p);
        return sb.toString();
    }
}
