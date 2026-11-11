package io.github.a6000.tweak;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Memory patches applied by root/boot.sh. The definitions (app/patches/*.patch) are packaged
 * together as lib/armeabi/libpatches.so; this reads the same file for the UI.
 */
public class Patches {
    public static class Patch {
        public String name;
        public String title = "";
        public boolean defaultOn;

        public boolean isEnabled() {
            return Config.get(Config.patchKey(name), defaultOn);
        }

        /** As last written by boot.sh: patched, stock, mismatch, nolib; or null. */
        public String getStatus() {
            return Config.readKeyValues(Config.STATUS).get(name);
        }
    }

    public static List<Patch> load(Context context) {
        List<Patch> patches = new ArrayList<Patch>();
        File file = new File(context.getApplicationInfo().nativeLibraryDir, "libpatches.so");
        try {
            BufferedReader r = new BufferedReader(new FileReader(file));
            Patch p = null;
            String line;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("name=")) {
                    p = new Patch();
                    p.name = line.substring(5).trim();
                    patches.add(p);
                } else if (p != null && line.startsWith("title=")) {
                    p.title = line.substring(6).trim();
                } else if (p != null && line.startsWith("default=")) {
                    p.defaultOn = line.substring(8).trim().equals("1");
                }
            }
            r.close();
        } catch (IOException e) {
            Logger.error("Patches.load", e);
        }
        return patches;
    }

    /** Starts boot.sh as root in the background: applies enabled patches, reverts disabled ones. */
    public static void runBootScript(Context context, String reason) throws NativeException {
        // nativeLibraryDir (/data/data/<pkg>/lib) is a symlink that only resolves inside the
        // chroot, so point at the real directory as the root side sees it.
        String dir = "/android/data/lib/" + context.getPackageName() + "/lib";
        // Background it: Sony's root command runner appears to run one command at a time, so a
        // slow script would hold up every other app's root commands (e.g. Tweak's telnet switch).
        Shell.exec("/bin/busybox sh " + dir + "/libboot.so " + reason + " </dev/null >/dev/null 2>&1 &");
    }
}
