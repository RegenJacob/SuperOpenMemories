package io.github.a6000.tweak;

import android.os.Process;

public class Shell {
    /** Runs a command as root in the camera's main Linux environment (outside the chroot). */
    public static void exec(String command) throws NativeException {
        Native.exec(command);
    }

    /** Runs a command as root inside the Android chroot, with this process's environment. */
    public static void execAndroid(String command) throws NativeException {
        int pid = Process.myPid();
        exec("ps e --no-heading " + pid + " | (" +                  // Get the environment variables of the current process
                 "read _ _ _ _ _ e;" +                              //
                 "export $e;" +                                     // Set the environment variables
                 "echo $ANDROID_PROPERTY_WORKSPACE | (" +           // Get the property service file descriptor
                     "IFS=, read f _;" +                            //
                     "eval \"exec $f< /proc/" + pid + "/fd/$f\";" + // Copy the fd
                     "/bin/busybox chroot /android " + command +    // Chroot to /android and run the command
                 ")" +
             ")");
    }
}
