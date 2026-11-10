package com.github.ma1co.openmemories.tweak;

/**
 * Binding for the prebuilt libtweak.so from OpenMemories-Tweak (MIT). The JNI symbol is
 * Java_com_github_ma1co_openmemories_tweak_Shell_nativeExec, so this class must keep this name.
 * nativeExec hands the command to a root daemon via Sony's shell_exec_async().
 */
public class Shell {
    static {
        System.loadLibrary("tweak");
    }

    private static native void nativeExec(String command) throws NativeException;

    public static void exec(String command) throws NativeException {
        nativeExec(command);
    }
}
