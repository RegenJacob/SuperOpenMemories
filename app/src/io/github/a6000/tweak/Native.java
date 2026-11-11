package io.github.a6000.tweak;

/** Bindings for libtweak.so (app/jni/tweak.c). */
public class Native {
    static {
        System.loadLibrary("tweak");
    }

    /** Runs a command as root outside the Android chroot. Fire and forget; max 255 bytes. */
    public static native void exec(String command) throws NativeException;

    /** Size in bytes of a backup property, or a negative error. */
    public static native int backupGetSize(int id);
    public static native int backupGetAttribute(int id);
    public static native byte[] backupRead(int id) throws NativeException;
    public static native void backupWrite(int id, byte[] value) throws NativeException;
    public static native void backupSyncAll();
    /** Sets the backup "ID1" protection flag (1 = protected). Returns 0 or an error. */
    public static native int backupSetId1(int value);
    public static native byte[] backupReadPresetData() throws NativeException;
}
