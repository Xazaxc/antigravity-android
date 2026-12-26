package com.agy.core;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.agy.bridge.NotificationBridge;
import com.agy.host.HostRpcClient;
import com.agy.i18n.AppLanguageManager;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Native background watcher for active Antigravity agent tasks.
 *
 * <p>Android freezes Chromium WebView JS timers/streams shortly after the app
 * moves to the background, causing web-only completion notifications to fire
 * late (only after the user re-opens the app). This watcher runs inside the
 * foreground {@link CoreServerService} strictly while the UI is backgrounded
 * AND at least one top-level conversation is actively running, polling the
 * local loopback {@code GetAllCascadeTrajectories} RPC every 4s. As soon as
 * all tracked tasks finish (or the UI returns to the foreground), polling
 * stops completely (zero idle battery drain).</p>
 */
public final class BackgroundTaskNotifier {

    private static final String TAG = "BgTaskNotifier";
    private static final long POLL_INTERVAL_MS = 4_000L;

    private final Context appContext;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "AgyBgTaskWatcher");
        t.setDaemon(true);
        return t;
    });

    private final Map<String, String> runningTitles = new HashMap<>();
    private final Set<String> notifiedKeys = new HashSet<>();

    private volatile boolean running = false;
    private volatile boolean pollInFlight = false;

    private final Runnable pollTick = new Runnable() {
        @Override
        public void run() {
            if (!running) {
                return;
            }
            if (CoreRuntimeState.uiInForeground || CoreRuntimeState.serverUrl == null) {
                stop();
                return;
            }
            triggerPollAsync();
        }
    };

    public BackgroundTaskNotifier(Context context) {
        this.appContext = context.getApplicationContext();
    }

    /** Called by CoreServerService whenever foreground/power state changes. */
    public synchronized void onStateChanged() {
        if (CoreRuntimeState.uiInForeground || CoreRuntimeState.serverUrl == null) {
            stop();
            return;
        }
        if (!running) {
            running = true;
            handler.removeCallbacks(pollTick);
            // Probe immediately upon entering background; if nothing is running, stops after 1 RPC.
            handler.postDelayed(pollTick, 900L);
        }
    }

    public synchronized void stop() {
        running = false;
        handler.removeCallbacks(pollTick);
        runningTitles.clear();
    }

    public void shutdown() {
        stop();
        try {
            executor.shutdownNow();
        } catch (Throwable ignored) {
        }
    }

    private void triggerPollAsync() {
        if (pollInFlight) {
            return;
        }
        pollInFlight = true;
        executor.execute(() -> {
            boolean keepPolling = false;
            try {
                keepPolling = pollOnce();
            } catch (Throwable t) {
                Log.d(TAG, "background task poll skipped: " + t.getMessage());
            } finally {
                pollInFlight = false;
            }
            synchronized (BackgroundTaskNotifier.this) {
                if (!running) {
                    return;
                }
                if (keepPolling && !CoreRuntimeState.uiInForeground && CoreRuntimeState.serverUrl != null) {
                    handler.removeCallbacks(pollTick);
                    handler.postDelayed(pollTick, POLL_INTERVAL_MS);
                } else {
                    running = false;
                    runningTitles.clear();
                }
            }
        });
    }

    private boolean pollOnce() {
        if (CoreRuntimeState.uiInForeground || CoreRuntimeState.serverUrl == null) {
            return false;
        }
        JSONObject resp = HostRpcClient.queryCascadeTrajectories(3000);
        if (resp == null) {
            return !runningTitles.isEmpty()
                    && CoreRuntimeState.isAgentRecentlyActive(System.currentTimeMillis());
        }
        JSONObject summaries = resp.optJSONObject("trajectorySummaries");
        if (summaries == null) {
            return false;
        }

        Set<String> currentlyRunning = new HashSet<>();
        Iterator<String> keys = summaries.keys();
        while (keys.hasNext()) {
            String cascadeId = keys.next();
            if (cascadeId == null || cascadeId.isEmpty()) continue;
            JSONObject item = summaries.optJSONObject(cascadeId);
            if (item == null) continue;
            if (isSubagent(item)) continue;

            boolean active = isTrajectoryRunning(item);
            String title = extractTitle(item);
            if (active) {
                currentlyRunning.add(cascadeId);
                runningTitles.put(cascadeId, title);
            } else if (runningTitles.containsKey(cascadeId)) {
                String prevTitle = runningTitles.remove(cascadeId);
                if (!isUserCanceled(item)) {
                    int stepCount = item.optInt("stepCount", 0);
                    String tag = "agent-finished-" + cascadeId + "-" + stepCount;
                    if (notifiedKeys.add(tag)) {
                        String finalTitle = !title.isEmpty() ? title : (prevTitle != null ? prevTitle : "");
                        postCompletionNotification(cascadeId, finalTitle, tag);
                    }
                }
            }
        }

        if (!currentlyRunning.isEmpty()) {
            // Keep WakeLock lease fresh while at least one background turn is actively running.
            CoreRuntimeState.lastAgentActivityMs = System.currentTimeMillis();
            return true;
        }
        return false;
    }

    private void postCompletionNotification(String cascadeId, String summaryTitle, String tag) {
        String lang = AppLanguageManager.resolveLanguage(appContext);
        boolean isId = "id".equals(lang);
        String title = "Antigravity";
        String body;
        if (summaryTitle != null && !summaryTitle.trim().isEmpty()) {
            body = isId
                    ? ("Tugas selesai: " + summaryTitle.trim())
                    : ("Agent finished: " + summaryTitle.trim());
        } else {
            body = isId ? "Tugas selesai" : "Agent finished";
        }
        Log.i(TAG, "posting native background completion notification tag=" + tag);
        NotificationBridge.postLocal(appContext, title, body, tag, false, cascadeId);
    }

    private static boolean isSubagent(JSONObject item) {
        JSONObject meta = item.optJSONObject("trajectoryMetadata");
        if (meta != null) {
            String parent = meta.optString("parentConversationId", "").trim();
            if (!parent.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static boolean isTrajectoryRunning(JSONObject item) {
        if (item.optBoolean("notFullyIdle", false)) {
            return true;
        }
        Object statusObj = item.opt("status");
        if (statusObj instanceof Number) {
            int code = ((Number) statusObj).intValue();
            return code == 2 || code == 4; // RUNNING=2, BUSY=4
        }
        if (statusObj != null) {
            String st = String.valueOf(statusObj).toUpperCase(Locale.US);
            return st.contains("RUNNING") || st.contains("BUSY");
        }
        return false;
    }

    private static boolean isUserCanceled(JSONObject item) {
        Object reasonObj = item.opt("latestExecutorTerminationReason");
        if (reasonObj instanceof Number) {
            return ((Number) reasonObj).intValue() == 2; // USER_CANCELED=2
        }
        if (reasonObj != null) {
            String r = String.valueOf(reasonObj).toUpperCase(Locale.US);
            return r.contains("USER_CANCELED");
        }
        return false;
    }

    private static String extractTitle(JSONObject item) {
        String s = item.optString("summary", "").trim();
        if (!s.isEmpty()) return s;
        JSONObject meta = item.optJSONObject("trajectoryMetadata");
        if (meta != null) {
            String t = meta.optString("summary", "").trim();
            if (!t.isEmpty()) return t;
        }
        return "";
    }
}
