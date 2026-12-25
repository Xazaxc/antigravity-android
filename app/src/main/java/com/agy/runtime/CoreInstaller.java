package com.agy.runtime;

import android.content.Context;
import android.util.Log;

import com.agy.core.CoreRuntimeState;
import com.agy.install.EnvInstaller;
import com.agy.util.AssetUnpacker;
import com.agy.util.FileModeUtil;

import java.io.File;
import java.io.IOException;

/** Phase 1: extract + verify the core runtime and the web UI (fail-closed). */
public final class CoreInstaller {

    private static final String TAG = "CoreInstaller";

    /**
     * Global lock serializing runtime extraction/verification and dynamic bridge
     * generation in {@code runtime/bin} so background {@code EnvInstallThread}
     * cannot overwrite shims (e.g. {@code bin/chrome}) mid-verification.
     */
    public static final Object RUNTIME_LOCK = new Object();

    private CoreInstaller() {
    }

    public static void installCore(RuntimeManager rm) {
        synchronized (RUNTIME_LOCK) {
            CoreRuntimeState.installing = true;
            try {
                installCoreLocked(rm);
            } finally {
                CoreRuntimeState.installing = false;
            }
        }
    }

    private static void installCoreLocked(RuntimeManager rm) {
        Context ctx = rm.appContext();
        File runtimeDir = rm.getRuntimeDir();
        String expectedHash = getAssetManifestHash(ctx);
        boolean upToDate = isRuntimeUpToDate(rm, expectedHash);

        if (!upToDate) {
            Log.i(TAG, "extracting assets/runtime (first launch or runtime update)");
            try {
                wipe(rm, runtimeDir);
                AssetUnpacker.unpackTree(ctx, RuntimePaths.RUNTIME_ASSET, runtimeDir);
            } catch (IOException e) {
                throw new IllegalStateException(
                        "cannot unpack assets/runtime into " + runtimeDir
                                + ": " + AssetUnpacker.describeIoError(e, runtimeDir), e);
            }
            FileModeUtil.recursiveSetReadableExecutable(rm.getBinDir());
            FileModeUtil.recursiveSetReadableExecutable(rm.getLibDir());
            String manifestError = ManifestVerifier.verifyError(ctx, runtimeDir);
            if (manifestError != null) {
                throw new IllegalStateException(
                        "runtime integrity check failed: " + manifestError);
            }
            writeMarker(rm.getRuntimeDir(), RuntimePaths.RUNTIME_MARKER, expectedHash);
        } else {
            Log.i(TAG, "runtime up to date (manifest hash matched); skipping extract");
        }
        if (!isWebExtracted(rm)) {
            try {
                AssetUnpacker.unpackTree(ctx, RuntimePaths.WEB_ASSET, rm.getWebDir());
                writeMarker(rm.getWebDir(), RuntimePaths.WEB_MARKER);
            } catch (IOException e) {
                throw new IllegalStateException(
                        "cannot unpack assets/web into " + rm.getWebDir()
                                + ": " + AssetUnpacker.describeIoError(e, rm.getWebDir()), e);
            }
        }
        // Ensure rish_shizuku.dex is always read-only (Android 14-16 ART Safer DCL
        // aborts with SIGABRT if any dynamically loaded dex file is writable).
        File rishDex = new File(rm.getBinDir(), "rish_shizuku.dex");
        if (rishDex.isFile()) {
            FileModeUtil.setReadOnly(rishDex);
        }
        // Exec bits are set once at extraction (and on every generated bridge), so
        // no recursive chmod is needed on a warm launch.
        rm.writeNetworkConfig();
        rm.startNetworkMonitor();
        if (upToDate && isWarmHousekeepingCurrent(rm)) {
            scheduleBackgroundHousekeeping(rm, ctx);
        } else {
            runHousekeeping(rm, ctx);
            writeWarmHousekeepingStamp(rm, ctx);
        }
    }

    private static final String WARM_HOUSEKEEPING_MARKER = ".warm_housekeeping";

    private static String computeWarmStamp(RuntimeManager rm, Context ctx) {
        long lastUpdate = 0L;
        try {
            lastUpdate = ctx.getPackageManager()
                    .getPackageInfo(ctx.getPackageName(), 0).lastUpdateTime;
        } catch (Exception ignored) {
        }
        int pluginCount = 0;
        File pluginsDir = new File(new File(rm.getGeminiDir(), "config"), "plugins");
        String[] entries = pluginsDir.list();
        if (entries != null) {
            pluginCount = entries.length;
        }
        return lastUpdate + ":" + pluginCount;
    }

    private static boolean isWarmHousekeepingCurrent(RuntimeManager rm) {
        File bin = rm.getBinDir();
        if (!new File(bin, "sh").isFile()
                || !new File(bin, "bash").isFile()
                || !new File(bin, "open-url").isFile()) {
            return false;
        }
        File stamp = new File(rm.getRuntimeDir(), WARM_HOUSEKEEPING_MARKER);
        if (!stamp.isFile()) {
            return false;
        }
        try {
            String actual = com.agy.util.IoUtil.readAll(new java.io.FileInputStream(stamp), "UTF-8").trim();
            return computeWarmStamp(rm, rm.appContext()).equals(actual);
        } catch (Exception ignored) {
            return false;
        }
    }

    private static void writeWarmHousekeepingStamp(RuntimeManager rm, Context ctx) {
        writeMarker(rm.getRuntimeDir(), WARM_HOUSEKEEPING_MARKER, computeWarmStamp(rm, ctx));
    }

    private static void runHousekeeping(RuntimeManager rm, Context ctx) {
        OnboardingSeeder.seed(ctx, rm.getAppDataDir(), rm.getProjectsDir());
        com.agy.bridge.EngineBridge.normalizeExistingPlugins(
                rm.getGeminiDir(), ctx.getFilesDir().getAbsolutePath());
        // Always ensure fallback shells and open-url shims are installed
        // in runtime/bin immediately regardless of whether the bionic prefix is extracted.
        ShellBridgeInstaller.installFallbackBridges(rm.getBinDir(), ctx);
        ShellBridgeInstaller.installOpenUrlShims(rm.getBinDir(), ctx);
        // If the env prefix survived a previous launch, its bridges are cheap to
        // (re)write now. A fresh env install rewrites them when it finishes.
        if (EnvInstaller.isInstalled(ctx)) {
            ShellBridgeInstaller.install(rm);
        }
        DeviceProfileCollector.writeSnapshot(ctx);
    }

    private static void scheduleBackgroundHousekeeping(final RuntimeManager rm, final Context ctx) {
        Thread t = new Thread(() -> {
            synchronized (RUNTIME_LOCK) {
                try {
                    runHousekeeping(rm, ctx);
                    writeWarmHousekeepingStamp(rm, ctx);
                } catch (Throwable tr) {
                    Log.w(TAG, "background housekeeping failed: " + tr.getMessage());
                }
            }
        }, "CoreWarmHousekeeping");
        t.setPriority(Thread.MIN_PRIORITY);
        t.setDaemon(true);
        t.start();
    }

    private static boolean isRuntimeUpToDate(RuntimeManager rm, String expectedHash) {
        if (expectedHash == null || expectedHash.isEmpty()) {
            return false;
        }
        File marker = new File(rm.getRuntimeDir(), RuntimePaths.RUNTIME_MARKER);
        File core = new File(rm.getBinDir(), RuntimePaths.CORE_NAME);
        File loader = new File(rm.getBinDir(), RuntimePaths.LOADER_NAME);
        File lseCompat = new File(rm.getLibDir(), "liblse_compat.so");
        if (!marker.isFile() || !core.isFile() || !loader.isFile() || !lseCompat.isFile()) {
            return false;
        }
        try {
            String actual = com.agy.util.IoUtil.readAll(new java.io.FileInputStream(marker), "UTF-8").trim();
            return expectedHash.equals(actual);
        } catch (Exception e) {
            return false;
        }
    }

    private static String getAssetManifestHash(Context ctx) {
        try (java.io.InputStream in = ctx.getAssets().open(RuntimePaths.MANIFEST_ASSET)) {
            return com.agy.util.Sha256.of(in);
        } catch (Exception e) {
            Log.w(TAG, "cannot hash asset manifest: " + e.getMessage());
            return "";
        }
    }

    private static boolean isWebExtracted(RuntimeManager rm) {
        File marker = new File(rm.getWebDir(), RuntimePaths.WEB_MARKER);
        if (!marker.isFile() || !new File(rm.getWebDir(), "main.js").isFile()) {
            return false;
        }
        try {
            long lastUpdate = rm.appContext().getPackageManager()
                    .getPackageInfo(rm.appContext().getPackageName(), 0).lastUpdateTime;
            if (marker.lastModified() < lastUpdate) {
                Log.i(TAG, "APK updated; refreshing assets/web");
                return false;
            }
        } catch (Exception ignored) {
        }
        return true;
    }

    private static void writeMarker(File dir, String name) {
        writeMarker(dir, name, "1");
    }

    private static void writeMarker(File dir, String name, String content) {
        try {
            com.agy.util.AtomicFileWriter.writeText(new File(dir, name), content + "\n");
        } catch (Exception e) {
            Log.w(TAG, "cannot write marker " + name + ": " + e.getMessage());
        }
    }

    private static void wipe(RuntimeManager rm, File dir) throws IOException {
        assertSafeToWipe(rm, dir);
        if (!dir.exists()) {
            return;
        }
        File[] children = dir.listFiles();
        if (children != null) {
            for (File child : children) {
                wipe(rm, child);
            }
        }
        if (!dir.delete()) {
            throw new IOException("cannot delete " + dir);
        }
    }

    /**
     * Hard safety net: only regenerable state may be wiped. Refuses the app
     * files dir itself, the {@code $HOME/.gemini} user data, any ancestor of it,
     * and anything outside {@code getFilesDir()}.
     */
    private static void assertSafeToWipe(RuntimeManager rm, File dir) throws IOException {
        File files = rm.appContext().getFilesDir();
        String filesPath = files.getCanonicalPath();
        String geminiPath = new File(files, RuntimePaths.GEMINI_DIR).getCanonicalPath();
        String target = dir.getCanonicalPath();
        if (!target.startsWith(filesPath + File.separator)) {
            throw new IOException("refusing to wipe outside filesDir: " + dir);
        }
        if (target.equals(geminiPath)
                || target.startsWith(geminiPath + File.separator)
                || geminiPath.startsWith(target + File.separator)) {
            throw new IOException("refusing to wipe user data under .gemini: " + dir);
        }
    }
}
