package com.agy.runtime;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Environment;
import android.os.PowerManager;
import android.os.StatFs;
import android.system.Os;
import android.system.OsConstants;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.WindowManager;

import com.agy.adb.AdbPairingManager;
import com.agy.util.AtomicFileWriter;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.util.Locale;

/**
 * Collects a deep, read-only snapshot of the host Android device (SoC, CPU/LSE/ABIs,
 * kernel, page size, SELinux, OEM ROM, RAM/storage, display, battery, network/DNS,
 * permissions, installed CLI toolchains, and built-in ADB state) without spawning
 * slow shell subprocesses.
 */
public final class DeviceProfileCollector {

    private static final String TAG = "DeviceProfile";
    public static final String SNAPSHOT_RELATIVE_PATH = ".gemini/device_profile.json";

    private DeviceProfileCollector() {
    }

    public static File snapshotFile(Context context) {
        return new File(context.getFilesDir(), SNAPSHOT_RELATIVE_PATH);
    }

    public static String collectJson(Context context) {
        try {
            return collect(context.getApplicationContext()).toString(2);
        } catch (Throwable t) {
            Log.w(TAG, "collectJson failed: " + t.getMessage());
            return "{}";
        }
    }

    public static void writeSnapshot(Context context) {
        try {
            Context app = context.getApplicationContext();
            File target = snapshotFile(app);
            File parent = target.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            AtomicFileWriter.writeText(target, collect(app).toString(2) + "\n");
        } catch (Throwable t) {
            Log.w(TAG, "writeSnapshot failed: " + t.getMessage());
        }
    }

    public static void writeSnapshotAsync(final Context context) {
        Thread t = new Thread(() -> writeSnapshot(context), "DeviceProfileWriter");
        t.setPriority(Thread.MIN_PRIORITY);
        t.setDaemon(true);
        t.start();
    }

    public static JSONObject collect(Context ctx) {
        JSONObject root = new JSONObject();
        try {
            root.put("collectedAtMs", System.currentTimeMillis());
            root.put("device", collectDevice());
            root.put("os", collectOs());
            root.put("cpu", collectCpu());
            root.put("memory", collectMemory(ctx));
            root.put("storage", collectStorage(ctx));
            root.put("display", collectDisplay(ctx));
            root.put("power", collectPower(ctx));
            root.put("network", collectNetwork(ctx));
            root.put("environment", collectEnvironment(ctx));
        } catch (Throwable t) {
            Log.w(TAG, "partial collect error: " + t.getMessage());
        }
        return root;
    }

    private static JSONObject collectDevice() throws Exception {
        JSONObject o = new JSONObject();
        o.put("manufacturer", safe(Build.MANUFACTURER));
        o.put("brand", safe(Build.BRAND));
        o.put("model", safe(Build.MODEL));
        o.put("device", safe(Build.DEVICE));
        o.put("product", safe(Build.PRODUCT));
        o.put("hardware", safe(Build.HARDWARE));
        o.put("board", safe(Build.BOARD));
        o.put("platform", getProp("ro.board.platform", ""));
        o.put("fingerprint", safe(Build.FINGERPRINT));
        if (Build.VERSION.SDK_INT >= 31) {
            o.put("socManufacturer", safe(Build.SOC_MANUFACTURER));
            o.put("socModel", safe(Build.SOC_MODEL));
            o.put("sku", safe(Build.SKU));
        }
        return o;
    }

    private static JSONObject collectOs() throws Exception {
        JSONObject o = new JSONObject();
        o.put("androidRelease", safe(Build.VERSION.RELEASE));
        o.put("sdkInt", Build.VERSION.SDK_INT);
        o.put("codename", safe(Build.VERSION.CODENAME));
        if (Build.VERSION.SDK_INT >= 23) {
            o.put("securityPatch", safe(Build.VERSION.SECURITY_PATCH));
        }
        o.put("buildId", safe(Build.ID));
        o.put("buildType", safe(Build.TYPE));
        o.put("buildTags", safe(Build.TAGS));
        o.put("incremental", safe(Build.VERSION.INCREMENTAL));
        o.put("locale", Locale.getDefault().toLanguageTag());
        o.put("romHint", detectRomHint());
        o.put("kernelRelease", safe(System.getProperty("os.version")));
        String procVer = readFirstLine(new File("/proc/version"));
        if (!procVer.isEmpty()) {
            o.put("kernelVersion", procVer);
        }
        o.put("pageSizeBytes", getPageSizeBytes());
        o.put("selinux", detectSelinux());
        o.put("trebleEnabled", "true".equalsIgnoreCase(getProp("ro.treble.enabled", "")));
        o.put("abUpdates", "true".equalsIgnoreCase(getProp("ro.build.ab_update", "")));
        return o;
    }

    private static JSONObject collectCpu() throws Exception {
        JSONObject o = new JSONObject();
        o.put("arch", safe(System.getProperty("os.arch")));
        o.put("cores", Runtime.getRuntime().availableProcessors());
        o.put("supportedAbis", toJsonArray(Build.SUPPORTED_ABIS));
        o.put("supported64BitAbis", toJsonArray(Build.SUPPORTED_64_BIT_ABIS));
        o.put("supported32BitAbis", toJsonArray(Build.SUPPORTED_32_BIT_ABIS));

        String features = "";
        String hardware = "";
        try (BufferedReader br = new BufferedReader(new FileReader("/proc/cpuinfo"))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (features.isEmpty() && line.startsWith("Features")) {
                    int idx = line.indexOf(':');
                    if (idx >= 0) features = line.substring(idx + 1).trim();
                } else if (hardware.isEmpty() && line.startsWith("Hardware")) {
                    int idx = line.indexOf(':');
                    if (idx >= 0) hardware = line.substring(idx + 1).trim();
                }
                if (!features.isEmpty() && !hardware.isEmpty()) break;
            }
        } catch (Throwable ignored) {
        }
        boolean hasLse = features.contains("atomics") || features.contains("lse");
        o.put("hasLseAtomics", hasLse);
        if (!features.isEmpty()) {
            o.put("features", features.length() > 260 ? features.substring(0, 260) : features);
        }
        if (!hardware.isEmpty()) {
            o.put("cpuHardware", hardware);
        }
        int maxKhz = readMaxCpuFreqKhz();
        if (maxKhz > 0) {
            o.put("maxFreqMhz", Math.round(maxKhz / 1000f));
        }
        return o;
    }

    private static int readMaxCpuFreqKhz() {
        int max = 0;
        int cores = Math.min(Runtime.getRuntime().availableProcessors(), 16);
        for (int i = 0; i < cores; i++) {
            String s = readFirstLine(new File("/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_max_freq"));
            if (!s.isEmpty()) {
                try {
                    int v = Integer.parseInt(s.trim());
                    if (v > max) max = v;
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return max;
    }

    private static JSONObject collectMemory(Context ctx) throws Exception {
        JSONObject o = new JSONObject();
        ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
        if (am != null) {
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            long totalMb = mi.totalMem / (1024L * 1024L);
            o.put("totalMb", totalMb);
            o.put("availMb", mi.availMem / (1024L * 1024L));
            o.put("thresholdMb", mi.threshold / (1024L * 1024L));
            o.put("lowMemory", mi.lowMemory);
            o.put("recommendedGoMemLimit",
                    totalMb <= 4200 ? "300MiB"
                            : (totalMb <= 6400 ? "450MiB"
                            : (totalMb <= 8600 ? "650MiB" : "1024MiB")));
        }
        return o;
    }

    private static JSONObject collectStorage(Context ctx) throws Exception {
        JSONObject o = new JSONObject();
        try {
            StatFs dataFs = new StatFs(ctx.getFilesDir().getAbsolutePath());
            o.put("dataTotalMb", dataFs.getTotalBytes() / (1024L * 1024L));
            o.put("dataFreeMb", dataFs.getAvailableBytes() / (1024L * 1024L));
        } catch (Throwable ignored) {
        }
        try {
            File ext = Environment.getExternalStorageDirectory();
            if (ext != null && ext.exists()) {
                StatFs extFs = new StatFs(ext.getAbsolutePath());
                o.put("externalTotalMb", extFs.getTotalBytes() / (1024L * 1024L));
                o.put("externalFreeMb", extFs.getAvailableBytes() / (1024L * 1024L));
            }
        } catch (Throwable ignored) {
        }
        return o;
    }

    private static JSONObject collectDisplay(Context ctx) throws Exception {
        JSONObject o = new JSONObject();
        Configuration cfg = ctx.getResources().getConfiguration();
        o.put("smallestWidthDp", cfg.smallestScreenWidthDp);
        o.put("isTablet", cfg.smallestScreenWidthDp >= 600);
        o.put("nightMode", (cfg.uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES);
        WindowManager wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        if (wm != null) {
            DisplayMetrics dm = new DisplayMetrics();
            @SuppressWarnings("deprecation")
            Display display = wm.getDefaultDisplay();
            if (display != null) {
                display.getRealMetrics(dm);
                o.put("widthPx", dm.widthPixels);
                o.put("heightPx", dm.heightPixels);
                o.put("densityDpi", dm.densityDpi);
                o.put("density", dm.density);
                o.put("refreshRateHz", Math.round(display.getRefreshRate() * 10f) / 10f);
                if (Build.VERSION.SDK_INT >= 23) {
                    float maxHz = display.getRefreshRate();
                    for (Display.Mode m : display.getSupportedModes()) {
                        if (m.getRefreshRate() > maxHz) maxHz = m.getRefreshRate();
                    }
                    o.put("maxRefreshRateHz", Math.round(maxHz * 10f) / 10f);
                }
            }
        }
        return o;
    }

    private static JSONObject collectPower(Context ctx) throws Exception {
        JSONObject o = new JSONObject();
        try {
            Intent b = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b != null) {
                int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                if (level >= 0 && scale > 0) {
                    o.put("batteryPct", Math.round(level * 100f / scale));
                }
                int status = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                o.put("charging", status == BatteryManager.BATTERY_STATUS_CHARGING
                        || status == BatteryManager.BATTERY_STATUS_FULL);
                int tempTenths = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
                if (tempTenths >= 0) {
                    o.put("batteryTempC", tempTenths / 10.0);
                }
            }
        } catch (Throwable ignored) {
        }
        PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            o.put("powerSaveMode", pm.isPowerSaveMode());
            if (Build.VERSION.SDK_INT >= 23) {
                o.put("ignoringBatteryOptimizations",
                        pm.isIgnoringBatteryOptimizations(ctx.getPackageName()));
            }
        }
        return o;
    }

    private static JSONObject collectNetwork(Context ctx) throws Exception {
        JSONObject o = new JSONObject();
        ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
        boolean connected = false;
        String transport = "none";
        JSONArray ips = new JSONArray();
        JSONArray dns = new JSONArray();
        if (cm != null && Build.VERSION.SDK_INT >= 23) {
            try {
                Network active = cm.getActiveNetwork();
                if (active != null) {
                    NetworkCapabilities nc = cm.getNetworkCapabilities(active);
                    if (nc != null) {
                        connected = nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
                        if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) transport = "wifi";
                        else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) transport = "cellular";
                        else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) transport = "ethernet";
                        else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) transport = "vpn";
                    }
                    LinkProperties lp = cm.getLinkProperties(active);
                    if (lp != null) {
                        for (LinkAddress la : lp.getLinkAddresses()) {
                            InetAddress addr = la.getAddress();
                            if (addr != null && !addr.isLoopbackAddress()) {
                                ips.put(addr.getHostAddress());
                            }
                        }
                        for (InetAddress d : lp.getDnsServers()) {
                            if (d != null) dns.put(d.getHostAddress());
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        o.put("connected", connected);
        o.put("transport", transport);
        o.put("ips", ips);
        o.put("dnsServers", dns);
        return o;
    }

    private static JSONObject collectEnvironment(Context ctx) throws Exception {
        JSONObject o = new JSONObject();
        File files = ctx.getFilesDir();
        File usrBin = new File(files, "usr/bin");
        o.put("packageName", ctx.getPackageName());
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            o.put("appVersion", safe(pi.versionName));
            o.put("appVersionCode", Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode);
        } catch (Throwable ignored) {
        }
        o.put("homeDir", files.getAbsolutePath());
        o.put("prefixDir", new File(files, "usr").getAbsolutePath());
        o.put("binDir", new File(files, "runtime/bin").getAbsolutePath());
        o.put("externalStoragePath", Environment.getExternalStorageDirectory().getAbsolutePath());

        String[] toolNames = {"adb", "git", "node", "python3", "gh", "pkg", "rish", "java", "javac", "clang", "curl", "tar", "xz", "ffmpeg"};
        JSONObject tools = new JSONObject();
        for (String name : toolNames) {
            File f = new File(usrBin, name);
            if (!f.exists()) f = new File(files, "runtime/bin/" + name);
            tools.put(name, f.exists() && f.canExecute());
        }
        o.put("tools", tools);

        try {
            JSONObject adbSt = new JSONObject(AdbPairingManager.getInstance(ctx).getStatusJson());
            String dev = adbSt.optString("connectedDevice", "");
            o.put("adbConnected", !dev.isEmpty());
            o.put("adbTarget", dev);
        } catch (Throwable ignored) {
            o.put("adbConnected", false);
        }

        if (Build.VERSION.SDK_INT >= 23) {
            o.put("micPermissionGranted",
                    ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                            == PackageManager.PERMISSION_GRANTED);
            o.put("storagePermissionGranted",
                    Build.VERSION.SDK_INT >= 30
                            ? Environment.isExternalStorageManager()
                            : ctx.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                                    == PackageManager.PERMISSION_GRANTED);
        }
        return o;
    }

    private static String detectRomHint() {
        String oneUi = getProp("ro.build.version.oneui", "");
        if (!oneUi.isEmpty()) return "One UI " + oneUi;
        String origin = getProp("ro.vivo.os.build.display.id", "");
        if (!origin.isEmpty()) return origin;
        String hyper = getProp("ro.mi.os.version.name", "");
        if (!hyper.isEmpty()) return "HyperOS " + hyper;
        String miui = getProp("ro.miui.ui.version.name", "");
        if (!miui.isEmpty()) return "MIUI " + miui;
        String colorOs = getProp("ro.build.version.oplusrom", "");
        if (!colorOs.isEmpty()) return "ColorOS/OxygenOS " + colorOs;
        String magic = getProp("ro.build.version.magic", "");
        if (!magic.isEmpty()) return "MagicOS " + magic;
        String emui = getProp("ro.build.version.emui", "");
        if (!emui.isEmpty()) return emui;
        return safe(Build.DISPLAY);
    }

    private static String detectSelinux() {
        String v = readFirstLine(new File("/sys/fs/selinux/enforce"));
        if ("1".equals(v)) return "Enforcing";
        if ("0".equals(v)) return "Permissive";
        String prop = getProp("ro.boot.selinux", "");
        if (!prop.isEmpty()) return prop;
        return "Unknown";
    }

    private static long getPageSizeBytes() {
        try {
            return Os.sysconf(OsConstants._SC_PAGESIZE);
        } catch (Throwable ignored) {
            return 4096L;
        }
    }

    private static String getProp(String key, String def) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Method get = sp.getMethod("get", String.class, String.class);
            Object val = get.invoke(null, key, def);
            return val != null ? String.valueOf(val).trim() : def;
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static String readFirstLine(File file) {
        if (!file.isFile() || !file.canRead()) return "";
        try (BufferedReader br = new BufferedReader(new FileReader(file))) {
            String line = br.readLine();
            return line != null ? line.trim() : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static JSONArray toJsonArray(String[] arr) {
        JSONArray a = new JSONArray();
        if (arr != null) {
            for (String s : arr) a.put(s);
        }
        return a;
    }

    private static String safe(String s) {
        return s != null ? s : "";
    }
}
