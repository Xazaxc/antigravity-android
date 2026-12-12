package com.agy.core;

import android.content.Context;
import android.os.PowerManager;
import android.util.Log;

/**
 * Thread-safe, non-reference-counted PARTIAL_WAKE_LOCK holder so the CPU wake
 * lock can be acquired on demand (foreground / active agent turn / agy-daemon)
 * and released immediately when the core is idle in the background.
 */
public final class WakeLockHolder {

    private static final String TAG = "WakeLockHolder";
    private static final long DEFAULT_LEASE_MS = 10 * 60_000L;

    private PowerManager.WakeLock wakeLock;

    public synchronized void acquire(Context context) {
        acquire(context, DEFAULT_LEASE_MS);
    }

    public synchronized void acquire(Context context, long leaseMs) {
        try {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                if (wakeLock == null) {
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "agy::core");
                    wakeLock.setReferenceCounted(false);
                }
                if (leaseMs > 0L) {
                    wakeLock.acquire(leaseMs);
                } else if (!wakeLock.isHeld()) {
                    wakeLock.acquire();
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "wakelock acquire failed", e);
        }
    }

    public synchronized void release() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) {
                wakeLock.release();
            }
        } catch (Exception e) {
            Log.w(TAG, "wakelock release failed", e);
        }
    }

    public synchronized boolean isHeld() {
        return wakeLock != null && wakeLock.isHeld();
    }
}
