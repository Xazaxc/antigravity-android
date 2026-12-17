package com.agy.adb;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.net.wifi.WifiManager;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Shizuku-style Wireless Debugging ADB pairing manager:
 * - Discovers _adb-tls-pairing._tcp. and _adb-tls-connect._tcp. via Android NsdManager.
 * - Shows an interactive notification with inline RemoteInput ("Enter Pairing Code")
 *   so the user can submit the 6-digit pairing code without leaving Developer Options.
 * - Executes `adb pair` and `adb connect` using the bundled/pkg `adb` binary.
 */
public final class AdbPairingManager {

    private static final String TAG = "AdbPairingManager";
    private static final String CHANNEL_ID = "agy_adb_pairing_v3";
    private static final int NOTIFICATION_ID = 2042;

    public static final String ACTION_PAIR_SUBMIT = "com.agy.ACTION_ADB_PAIR_SUBMIT";
    public static final String ACTION_PAIR_STOP = "com.agy.ACTION_ADB_PAIR_STOP";
    public static final String EXTRA_PAIRING_CODE = "pairing_code";

    private static final String SERVICE_PAIRING = "_adb-tls-pairing._tcp.";
    private static final String SERVICE_CONNECT = "_adb-tls-connect._tcp.";

    private static volatile AdbPairingManager instance;

    private final Context appContext;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final NsdManager nsdManager;

    private volatile boolean discovering = false;
    private volatile boolean pendingAutoConnect = false;
    private volatile long lastRefreshMs = 0L;
    private volatile String pairingHost = "";
    private volatile int pairingPort = 0;
    private volatile String connectHost = "";
    private volatile int connectPort = 0;
    private volatile String lastMessage = "Idle";
    private volatile String connectedDevice = "";

    private NsdManager.DiscoveryListener pairingDiscoveryListener;
    private NsdManager.DiscoveryListener connectDiscoveryListener;
    private WifiManager.MulticastLock multicastLock;

    private AdbPairingManager(Context context) {
        this.appContext = context.getApplicationContext();
        this.nsdManager = (NsdManager) this.appContext.getSystemService(Context.NSD_SERVICE);
        ensureChannel();
    }

    public static AdbPairingManager getInstance(Context context) {
        if (instance == null) {
            synchronized (AdbPairingManager.class) {
                if (instance == null) {
                    instance = new AdbPairingManager(context);
                }
            }
        }
        return instance;
    }

    private void ensureChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager)
                    appContext.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel ch = new NotificationChannel(
                        CHANNEL_ID,
                        "Wireless ADB Pairing",
                        NotificationManager.IMPORTANCE_HIGH
                );
                ch.setDescription("Pop-up notification for Wireless ADB pairing");
                ch.enableVibration(true);
                ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
                nm.createNotificationChannel(ch);
            }
        }
    }

    public synchronized void startPairing() {
        if (!isAdbInstalled()) {
            lastMessage = "Installing ADB tools...";
            postNotification("Installing ADB tools...", "Downloading android-tools automatically", false, false);
            executor.execute(new Runnable() {
                @Override
                public void run() {
                    if (autoInstallAdb()) {
                        startPairing();
                    } else {
                        lastMessage = "Failed to install ADB tools (check internet connection)";
                        postNotification("ADB install failed", lastMessage, false, false);
                    }
                }
            });
            return;
        }
        if (discovering) {
            postNotification(
                    pairingPort > 0 ? "Pairing service ready (" + pairingHost + ":" + pairingPort + ")" : "Searching for pairing service...",
                    lastMessage,
                    true,
                    true
            );
            return;
        }
        discovering = true;
        pendingAutoConnect = true;
        pairingHost = "";
        pairingPort = 0;
        lastMessage = "Open Developer Options -> Wireless Debugging -> Pair device with pairing code";
        postNotification("Searching for pairing service...", lastMessage, true, false);
        executor.execute(new Runnable() {
            @Override
            public void run() {
                ensureAdbKeyLabel();
            }
        });
        startNsdDiscovery();
        openDeveloperOptions();
    }

    private void openDeveloperOptions() {
        try {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            appContext.startActivity(intent);
        } catch (Throwable t) {
            try {
                Intent fallback = new Intent(Settings.ACTION_SETTINGS);
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                appContext.startActivity(fallback);
            } catch (Throwable ignored) {}
        }
    }

    public synchronized void stopPairing() {
        discovering = false;
        pendingAutoConnect = false;
        stopNsdDiscovery();
        NotificationManager nm = (NotificationManager)
                appContext.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.cancel(NOTIFICATION_ID);
            nm.cancel(NOTIFICATION_ID + 1);
        }
        connectedDevice = "";
        lastMessage = "Stopped";
        executor.execute(new Runnable() { @Override public void run() { if (isAdbInstalled()) runAdb("disconnect"); } });
    }

    public void handlePairingCode(final String rawCode) {
        final String code = rawCode == null ? "" : rawCode.replaceAll("[^0-9]", "").trim();
        if (code.length() < 6) {
            lastMessage = "Invalid pairing code (must be 6 digits)";
            postNotification("Invalid code — try again", lastMessage, true, true);
            return;
        }
        executor.execute(new Runnable() {
            @Override
            public void run() {
                if (pairingPort <= 0 || pairingHost.isEmpty()) {
                    lastMessage = "Pairing service not detected yet. Keep 'Pair device with pairing code' open.";
                    postNotification("Pairing service not found", lastMessage, true, true);
                    return;
                }
                ensureAdbKeyLabel();
                String target = pairingHost + ":" + pairingPort;
                lastMessage = "Pairing with " + target + "...";
                postNotification("Pairing with " + target + "...", "Please wait", true, true);

                CmdResult pairRes = runAdb("pair", target, code);
                if (pairRes.exitCode != 0 || !pairRes.output.toLowerCase().contains("successfully paired")) {
                    lastMessage = "Pairing failed: " + pairRes.output.trim();
                    postNotification("Pairing failed — retry", lastMessage, true, true);
                    return;
                }

                pendingAutoConnect = true;
                stopPairingDiscoveryOnly();
                lastMessage = "Paired! Connecting...";
                postNotification("Paired! Connecting...", "Waiting for Wireless Debugging service", false, true);
                runAdb("start-server");

                if (connectPort > 0 && !connectHost.isEmpty()) {
                    if (attemptConnectToKnownHost()) {
                        return;
                    }
                }
                // Keep connectDiscoveryListener alive so _adb-tls-connect._tcp. auto-connects
                // as soon as Android advertises it after closing the pairing dialog.
                if (connectDiscoveryListener == null) {
                    startConnectDiscoveryOnly();
                }
                lastMessage = "Paired with " + target + ". Waiting for Wireless Debugging connect...";
                postNotification("Wireless ADB Paired", lastMessage, false, true);
            }
        });
    }

    private boolean attemptConnectToKnownHost() {
        if (!isAdbInstalled() || connectPort <= 0 || connectHost.isEmpty()) return false;
        ensureAdbKeyLabel();
        runAdb("start-server");
        String connTarget = connectHost + ":" + connectPort;
        CmdResult connRes = runAdb("connect", connTarget);
        String dev = parseConnectedDevice(runAdb("devices").output);
        if (!dev.isEmpty()) {
            connectedDevice = dev;
            lastMessage = "Connected to " + dev;
            pendingAutoConnect = false;
            discovering = false;
            stopNsdDiscovery();
            postNotification("Wireless ADB Connected", lastMessage, false, false);
            return true;
        }
        String out = connRes.output != null ? connRes.output.trim() : "";
        if (!out.isEmpty()) {
            lastMessage = "Connect pending (" + connTarget + "): " + out;
        }
        return false;
    }

    public void connectKnown() {
        executor.execute(new Runnable() {
            @Override
            public void run() {
                if (!isAdbInstalled()) {
                    lastMessage = "adb not installed";
                    return;
                }
                ensureAdbKeyLabel();
                runAdb("start-server");
                String dev = parseConnectedDevice(runAdb("devices").output);
                if (!dev.isEmpty()) {
                    connectedDevice = dev;
                    lastMessage = "Connected to " + dev;
                    pendingAutoConnect = false;
                    return;
                }
                pendingAutoConnect = true;
                if (connectPort > 0 && !connectHost.isEmpty()) {
                    if (attemptConnectToKnownHost()) return;
                }
                if (connectDiscoveryListener == null) {
                    startConnectDiscoveryOnly();
                }
            }
        });
    }

    public void refreshConnectedAsync() {
        long now = System.currentTimeMillis();
        if (now - lastRefreshMs < 1500L) return;
        lastRefreshMs = now;
        executor.execute(new Runnable() {
            @Override
            public void run() {
                if (!isAdbInstalled()) return;
                String dev = parseConnectedDevice(runAdb("devices").output);
                if (!dev.isEmpty()) {
                    boolean wasEmpty = connectedDevice.isEmpty();
                    connectedDevice = dev;
                    lastMessage = "Connected to " + dev;
                    if (pendingAutoConnect || wasEmpty) {
                        pendingAutoConnect = false;
                        discovering = false;
                        stopNsdDiscovery();
                        postNotification("Wireless ADB Connected", lastMessage, false, true);
                    }
                } else {
                    if (!connectedDevice.isEmpty()) {
                        connectedDevice = "";
                        lastMessage = "Disconnected. Enable Wireless Debugging to connect.";
                    }
                    if (pendingAutoConnect && connectPort > 0 && !connectHost.isEmpty()) {
                        attemptConnectToKnownHost();
                    }
                }
            }
        });
    }

    public String getStatusJson() {
        try {
            JSONObject o = new JSONObject();
            o.put("discovering", discovering);
            o.put("pairingHost", pairingHost);
            o.put("pairingPort", pairingPort);
            o.put("connectHost", connectHost);
            o.put("connectPort", connectPort);
            o.put("adbInstalled", isAdbInstalled());
            o.put("connectedDevice", connectedDevice);
            o.put("lastMessage", lastMessage);
            refreshConnectedAsync();
            return o.toString();
        } catch (Throwable t) {
            return "{}";
        }
    }

    private void startNsdDiscovery() {
        if (nsdManager == null) return;
        stopNsdDiscovery();
        try {
            WifiManager wm = (WifiManager) appContext.getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                multicastLock = wm.createMulticastLock("agy_adb_mdns");
                multicastLock.setReferenceCounted(false);
                multicastLock.acquire();
            }
        } catch (Throwable ignored) {}

        pairingDiscoveryListener = new NsdManager.DiscoveryListener() {
            @Override public void onDiscoveryStarted(String regType) {}
            @Override public void onDiscoveryStopped(String serviceType) {}
            @Override public void onStartDiscoveryFailed(String serviceType, int errorCode) {
                Log.w(TAG, "Pairing discovery failed: " + errorCode);
            }
            @Override public void onStopDiscoveryFailed(String serviceType, int errorCode) {}
            @Override public void onServiceLost(NsdServiceInfo serviceInfo) {}
            @Override
            public void onServiceFound(NsdServiceInfo serviceInfo) {
                resolveService(serviceInfo, true);
            }
        };

        connectDiscoveryListener = new NsdManager.DiscoveryListener() {
            @Override public void onDiscoveryStarted(String regType) {}
            @Override public void onDiscoveryStopped(String serviceType) {}
            @Override public void onStartDiscoveryFailed(String serviceType, int errorCode) {}
            @Override public void onStopDiscoveryFailed(String serviceType, int errorCode) {}
            @Override public void onServiceLost(NsdServiceInfo serviceInfo) {}
            @Override
            public void onServiceFound(NsdServiceInfo serviceInfo) {
                resolveService(serviceInfo, false);
            }
        };

        try {
            nsdManager.discoverServices(SERVICE_PAIRING, NsdManager.PROTOCOL_DNS_SD, pairingDiscoveryListener);
        } catch (Throwable t) {
            Log.w(TAG, "discoverServices pairing error", t);
        }
        try {
            nsdManager.discoverServices(SERVICE_CONNECT, NsdManager.PROTOCOL_DNS_SD, connectDiscoveryListener);
        } catch (Throwable t) {
            Log.w(TAG, "discoverServices connect error", t);
        }
    }

    private void startConnectDiscoveryOnly() {
        if (nsdManager == null) return;
        if (connectDiscoveryListener != null) return;
        try {
            if (multicastLock == null) {
                WifiManager wm = (WifiManager) appContext.getSystemService(Context.WIFI_SERVICE);
                if (wm != null) {
                    multicastLock = wm.createMulticastLock("agy_adb_mdns");
                    multicastLock.setReferenceCounted(false);
                    multicastLock.acquire();
                }
            }
        } catch (Throwable ignored) {}
        connectDiscoveryListener = new NsdManager.DiscoveryListener() {
            @Override public void onDiscoveryStarted(String regType) {}
            @Override public void onDiscoveryStopped(String serviceType) {}
            @Override public void onStartDiscoveryFailed(String serviceType, int errorCode) {}
            @Override public void onStopDiscoveryFailed(String serviceType, int errorCode) {}
            @Override public void onServiceLost(NsdServiceInfo serviceInfo) {}
            @Override
            public void onServiceFound(NsdServiceInfo serviceInfo) {
                resolveService(serviceInfo, false);
            }
        };
        try {
            nsdManager.discoverServices(SERVICE_CONNECT, NsdManager.PROTOCOL_DNS_SD, connectDiscoveryListener);
        } catch (Throwable t) {
            Log.w(TAG, "discoverServices connect-only error", t);
        }
    }

    private void stopPairingDiscoveryOnly() {
        if (nsdManager == null) return;
        if (pairingDiscoveryListener != null) {
            try { nsdManager.stopServiceDiscovery(pairingDiscoveryListener); } catch (Throwable ignored) {}
            pairingDiscoveryListener = null;
        }
    }

    private void stopNsdDiscovery() {
        if (nsdManager == null) return;
        if (pairingDiscoveryListener != null) {
            try { nsdManager.stopServiceDiscovery(pairingDiscoveryListener); } catch (Throwable ignored) {}
            pairingDiscoveryListener = null;
        }
        if (connectDiscoveryListener != null) {
            try { nsdManager.stopServiceDiscovery(connectDiscoveryListener); } catch (Throwable ignored) {}
            connectDiscoveryListener = null;
        }
        if (multicastLock != null) {
            try { if (multicastLock.isHeld()) multicastLock.release(); } catch (Throwable ignored) {}
            multicastLock = null;
        }
    }

    private void resolveService(NsdServiceInfo info, final boolean isPairing) {
        if (nsdManager == null) return;
        try {
            nsdManager.resolveService(info, new NsdManager.ResolveListener() {
                @Override
                public void onResolveFailed(NsdServiceInfo serviceInfo, int errorCode) {
                    Log.w(TAG, "Resolve failed (" + isPairing + "): " + errorCode);
                }

                @Override
                public void onServiceResolved(NsdServiceInfo serviceInfo) {
                    InetAddress addr = serviceInfo.getHost();
                    int port = serviceInfo.getPort();
                    if (addr == null || port <= 0) return;
                    String host = addr.getHostAddress();
                    if (host == null || host.isEmpty()) return;
                    if (isPairing) {
                        pairingHost = host;
                        pairingPort = port;
                        lastMessage = "Pairing service found at " + host + ":" + port;
                        if (discovering) {
                            postNotification("Pairing service found (" + port + ")", "Tap 'Enter Pairing Code' below", true, true);
                        }
                    } else {
                        connectHost = host;
                        connectPort = port;
                        if (pendingAutoConnect || (discovering && connectedDevice.isEmpty())) {
                            executor.execute(new Runnable() {
                                @Override
                                public void run() {
                                    attemptConnectToKnownHost();
                                }
                            });
                        }
                    }
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "resolveService error", t);
        }
    }

    private void postNotification(String title, String body, boolean withReplyInput, boolean onlyAlertOnce) {
        NotificationManager nm = (NotificationManager)
                appContext.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(appContext, CHANNEL_ID)
                : new Notification.Builder(appContext);

        builder.setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setOngoing(false)
                .setPriority(Notification.PRIORITY_MAX)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setDefaults(onlyAlertOnce ? 0 : Notification.DEFAULT_ALL)
                .setOnlyAlertOnce(onlyAlertOnce);

        if (withReplyInput) {
            Intent submitIntent = new Intent(appContext, AdbPairingReceiver.class);
            submitIntent.setAction(ACTION_PAIR_SUBMIT);
            int mutableFlags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) {
                mutableFlags |= 0x02000000; // PendingIntent.FLAG_MUTABLE
            }
            PendingIntent submitPi = PendingIntent.getBroadcast(appContext, 1, submitIntent, mutableFlags);

            RemoteInput remoteInput = new RemoteInput.Builder(EXTRA_PAIRING_CODE)
                    .setLabel("6-digit pairing code")
                    .build();

            Notification.Action pairAction = new Notification.Action.Builder(
                    android.R.drawable.ic_menu_send,
                    "Enter Pairing Code",
                    submitPi
            ).addRemoteInput(remoteInput).build();
            builder.addAction(pairAction);

            Intent stopIntent = new Intent(appContext, AdbPairingReceiver.class);
            stopIntent.setAction(ACTION_PAIR_STOP);
            int immutableFlags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) {
                immutableFlags |= PendingIntent.FLAG_IMMUTABLE;
            }
            PendingIntent stopPi = PendingIntent.getBroadcast(appContext, 2, stopIntent, immutableFlags);
            builder.addAction(new Notification.Action.Builder(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    "Stop",
                    stopPi
            ).build());
        }

        if (!withReplyInput && Build.VERSION.SDK_INT >= 24) {
            builder.setRemoteInputHistory(null);
        }
        nm.cancel(NOTIFICATION_ID + 1);
        nm.notify(NOTIFICATION_ID, builder.build());
    }

    private synchronized void ensureAdbKeyLabel() {
        try {
            File dir = new File(appContext.getFilesDir(), ".android");
            if (!dir.exists()) dir.mkdirs();
            File priv = new File(dir, "adbkey");
            File pub = new File(dir, "adbkey.pub");
            if (!pub.exists() || !priv.exists()) {
                runAdb("keygen", priv.getAbsolutePath());
            }
            if (!pub.exists()) {
                runAdb("start-server");
            }
            if (pub.exists()) {
                String raw = new String(java.nio.file.Files.readAllBytes(pub.toPath()), StandardCharsets.UTF_8).trim();
                String[] parts = raw.split("\\s+");
                if (parts.length >= 1 && !parts[0].isEmpty()) {
                    String currentLabel = parts.length >= 2 ? parts[1] : "";
                    if (!"Antigravity".equals(currentLabel)) {
                        java.nio.file.Files.write(pub.toPath(), (parts[0] + " Antigravity\n").getBytes(StandardCharsets.UTF_8));
                        runAdb("kill-server");
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    private File getAdbBinary() {
        return new File(appContext.getFilesDir(), "usr/bin/adb");
    }

    private boolean isAdbInstalled() {
        File f = getAdbBinary();
        if (f.exists() && !f.canExecute()) {
            try {
                f.setExecutable(true, false);
            } catch (Throwable ignored) {}
        }
        return f.exists() && f.canExecute();
    }

    private boolean autoInstallAdb() {
        try {
            File filesDir = appContext.getFilesDir();
            File pkgBin = new File(filesDir, "usr/bin/pkg");
            File shBin = new File(filesDir, "usr/bin/sh");
            if (!pkgBin.exists() || !shBin.exists()) return false;
            ProcessBuilder pb = new ProcessBuilder(
                    shBin.getAbsolutePath(), "-c",
                    "pkg update && pkg install android-tools"
            );
            pb.redirectErrorStream(true);
            pb.environment().put("HOME", filesDir.getAbsolutePath());
            pb.environment().put("PREFIX", new File(filesDir, "usr").getAbsolutePath());
            pb.environment().put("TMPDIR", new File(filesDir, "usr/tmp").getAbsolutePath());
            pb.environment().put("PATH", new File(filesDir, "usr/bin").getAbsolutePath() + ":/system/bin");
            pb.environment().put("LD_LIBRARY_PATH", new File(filesDir, "usr/lib").getAbsolutePath());
            Process p = pb.start();
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                while (br.readLine() != null) {
                    // drain output
                }
            }
            p.waitFor();
            return isAdbInstalled();
        } catch (Throwable t) {
            Log.e(TAG, "autoInstallAdb failed", t);
            return false;
        }
    }

    private static String parseConnectedDevice(String devicesOut) {
        if (devicesOut == null) return "";
        String[] lines = devicesOut.split("\\r?\\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("List of devices")) continue;
            if (trimmed.endsWith("\tdevice") || trimmed.contains(" device")) {
                return trimmed.split("\\s+")[0];
            }
        }
        return "";
    }

    /** Returns the currently connected ADB target serial/host, refreshing via `adb devices` if needed. */
    public String getConnectedTarget() {
        if (!isAdbInstalled() && !autoInstallAdb()) {
            return "";
        }
        String dev = parseConnectedDevice(runAdb("devices").output);
        if (!dev.isEmpty()) {
            connectedDevice = dev;
            return dev;
        }
        if (connectedDevice != null && !connectedDevice.isEmpty()) {
            runAdb("connect", connectedDevice);
            dev = parseConnectedDevice(runAdb("devices").output);
            if (!dev.isEmpty()) {
                connectedDevice = dev;
                return dev;
            }
        }
        if (connectPort > 0 && !connectHost.isEmpty() && attemptConnectToKnownHost()) {
            return connectedDevice != null ? connectedDevice : "";
        }
        return "";
    }

    /** True when AGY's own built-in ADB has an active connected target (no Shizuku required). */
    public boolean isAdbConnected() {
        return !getConnectedTarget().isEmpty();
    }

    /** Executes a shell command via AGY's built-in ADB (`adb -s <target> shell`). */
    public String execShell(String cmd) {
        if (cmd == null || cmd.trim().isEmpty()) {
            return "error: empty command";
        }
        String target = getConnectedTarget();
        if (target.isEmpty()) {
            return "error: built-in ADB not connected (enable Wireless Debugging and pair in Antigravity)";
        }
        CmdResult res = runAdb("-s", target, "shell", "unset LD_LIBRARY_PATH; " + cmd);
        String out = res.output != null ? res.output.trim() : "";
        if (res.exitCode != 0 && out.isEmpty()) {
            return "error: adb shell exited " + res.exitCode;
        }
        return out;
    }

    /** Pushes an APK and schedules detached `pm install -r` via AGY's built-in ADB (no Shizuku). */
    public boolean pushAndInstallApkDetached(File apkFile, String pkg) {
        try {
            if (apkFile == null || !apkFile.isFile()) return false;
            String target = getConnectedTarget();
            if (target.isEmpty()) return false;

            String remoteTmp = "/data/local/tmp/agy_ota_" + pkg.replace('.', '_') + ".apk";
            runAdb("-s", target, "shell", "rm -f " + remoteTmp);
            CmdResult pushRes = runAdb("-s", target, "push", apkFile.getAbsolutePath(), remoteTmp);
            if (pushRes.exitCode != 0) {
                Log.w(TAG, "Built-in ADB push failed: " + pushRes.output);
                return false;
            }
            String installCmd = "nohup sh -c 'sleep 0.6; pm install -r " + remoteTmp
                    + " >/dev/null 2>&1; rm -f " + remoteTmp
                    + "; monkey -p " + pkg + " -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1'"
                    + " </dev/null >/dev/null 2>&1 &";
            CmdResult shRes = runAdb("-s", target, "shell", installCmd);
            return shRes.exitCode == 0;
        } catch (Throwable t) {
            Log.w(TAG, "Built-in ADB install failed: " + t.getMessage());
            return false;
        }
    }

    private static final class CmdResult {
        final int exitCode;
        final String output;
        CmdResult(int exitCode, String output) {
            this.exitCode = exitCode;
            this.output = output;
        }
    }

    private CmdResult runAdb(String... args) {
        try {
            File filesDir = appContext.getFilesDir();
            List<String> cmd = new ArrayList<>();
            cmd.add(getAdbBinary().getAbsolutePath());
            for (String a : args) cmd.add(a);

            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.redirectErrorStream(true);
            pb.environment().put("HOME", filesDir.getAbsolutePath());
            pb.environment().put("TMPDIR", new File(filesDir, "usr/tmp").getAbsolutePath());
            pb.environment().put("PATH", new File(filesDir, "usr/bin").getAbsolutePath() + ":/system/bin");
            pb.environment().put("LD_LIBRARY_PATH", new File(filesDir, "usr/lib").getAbsolutePath());

            Process p = pb.start();
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (sb.length() > 0) sb.append('\n');
                    sb.append(line);
                }
            }
            int code = p.waitFor();
            return new CmdResult(code, sb.toString());
        } catch (Throwable t) {
            return new CmdResult(1, String.valueOf(t.getMessage()));
        }
    }
}
