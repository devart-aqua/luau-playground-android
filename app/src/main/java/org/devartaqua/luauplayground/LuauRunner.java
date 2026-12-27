package org.devartaqua.luauplayground;

final class LuauRunner {
    static {
        System.loadLibrary("luau_native");
    }

    private LuauRunner() {
    }

    static native String runScript(String source, int[] partCount);
}
