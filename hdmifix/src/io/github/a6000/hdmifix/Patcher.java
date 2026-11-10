package io.github.a6000.hdmifix;

import android.content.Context;

import com.github.ma1co.openmemories.tweak.NativeException;
import com.github.ma1co.openmemories.tweak.Shell;

import java.io.File;

/** Runs libotpboot.so (a shell script) as root outside the Android chroot. */
public class Patcher {
    /** Same path as seen from the camera's Linux side, where /data is mounted at /android/data. */
    public static final String LOG = "/android/data/local/tmp/hdmifix.log";

    public static void run(Context context, String reason) throws NativeException {
        // /data/data/<pkg>/lib is an absolute symlink that only resolves inside the chroot,
        // so point at the real directory as the root side sees it.
        String script = "/android/data/lib/" + context.getPackageName() + "/lib/libotpboot.so";
        Shell.exec("/bin/busybox sh " + script + " " + reason);
    }

    /** The log as seen from inside the Android chroot. */
    public static File logFile() {
        return new File(LOG.substring("/android".length()));
    }
}
