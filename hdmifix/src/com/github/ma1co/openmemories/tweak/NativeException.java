package com.github.ma1co.openmemories.tweak;

/** Thrown by libtweak.so (looked up by this exact class name). */
public class NativeException extends Exception {
    public NativeException(String message) {
        super(message);
    }
}
