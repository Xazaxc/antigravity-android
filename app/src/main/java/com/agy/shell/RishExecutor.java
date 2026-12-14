package com.agy.shell;

import android.content.Context;

import com.agy.adb.AdbPairingManager;

/** Runs elevated shell commands directly through AGY's built-in ADB (no Shizuku). */
public final class RishExecutor {

    private final Context appContext;

    public RishExecutor(Context context) {
        this.appContext = context.getApplicationContext();
    }

    /** Runs `cmd` as shell via AGY's built-in ADB. Returns combined stdout/stderr; errors start with `error:`. */
    public String exec(String cmd) {
        return AdbPairingManager.getInstance(appContext).execShell(cmd);
    }
}
