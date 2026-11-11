package io.github.a6000.tweak;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Procfs {
    /** Returns the pid of a process whose command line is exactly cmd, or -1. */
    public static int findProcess(String[] cmd) {
        byte[] want = (join(cmd, "\0") + "\0").getBytes();
        File[] dirs = new File("/proc").listFiles();
        if (dirs == null)
            return -1;
        byte[] buf = new byte[want.length + 1];
        for (File dir : dirs) {
            int pid;
            try {
                pid = Integer.parseInt(dir.getName());
            } catch (NumberFormatException e) {
                continue;
            }
            try {
                FileInputStream in = new FileInputStream(new File(dir, "cmdline"));
                int n = 0, r;
                while (n < buf.length && (r = in.read(buf, n, buf.length - n)) > 0)
                    n += r;
                in.close();
                if (n == want.length && Arrays.equals(Arrays.copyOf(buf, n), want))
                    return pid;
            } catch (IOException e) {
                // Process exited
            }
        }
        return -1;
    }

    private static String join(String[] parts, String sep) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++)
            sb.append(i == 0 ? "" : sep).append(parts[i]);
        return sb.toString();
    }
}
