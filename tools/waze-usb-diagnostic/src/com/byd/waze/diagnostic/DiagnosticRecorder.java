package com.byd.waze.diagnostic;

import android.app.Activity;
import android.app.Application;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.os.Bundle;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ConcurrentHashMap;
import org.json.JSONArray;
import org.json.JSONObject;

/** Temporary diagnostic variant: no polling, wake locks, networking or recovery commands. */
public final class DiagnosticRecorder {
    private static Application application;
    private static ExecutorService writer;
    private static boolean installed;
    private static final ConcurrentHashMap<Activity, Boolean> activities = new ConcurrentHashMap<>();
    private DiagnosticRecorder() {}

    public static synchronized void install(Application app) {
        try {
            if (installed || !"com.waze".equals(Application.getProcessName())) return;
            installed = true; application = app;
            writer = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "BYD-DiagnosticJournal"); t.setDaemon(true); return t; });
            app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
                private void save(String state, Activity activity) {
                    try {
                        activities.put(activity, Boolean.TRUE);
                        JSONObject data = new JSONObject().put("activity", activity.getClass().getName()).put("taskId", activity.getTaskId())
                                .put("displayId", activity.getWindowManager().getDefaultDisplay().getDisplayId()).put("finishing", activity.isFinishing());
                        record(state, data);
                    } catch (Exception ignored) {}
                }
                @Override public void onActivityPreCreated(Activity a, Bundle state) { save("ACTIVITY_PRE_CREATED", a); }
                @Override public void onActivityCreated(Activity a, Bundle state) { save("ACTIVITY_CREATED", a); }
                @Override public void onActivityStarted(Activity a) { save("ACTIVITY_STARTED", a); }
                @Override public void onActivityResumed(Activity a) { save("ACTIVITY_RESUMED", a); }
                @Override public void onActivityPaused(Activity a) { save("ACTIVITY_PAUSED", a); }
                @Override public void onActivityStopped(Activity a) { save("ACTIVITY_STOPPED", a); }
                @Override public void onActivitySaveInstanceState(Activity a, Bundle state) {}
                @Override public void onActivityDestroyed(Activity a) { save("ACTIVITY_DESTROYED", a); activities.remove(a); }
            });
            record("DIAGNOSTIC_INSTALLED", null);
            Thread server = new Thread(DiagnosticRecorder::serve, "BYD-DiagnosticSocket"); server.setDaemon(true); server.start();
        } catch (Throwable ignored) { /* Diagnostic failure must never prevent Waze startup. */ }
    }
    public static void event(String marker, Throwable error) {
        try {
            JSONObject data = new JSONObject().put("marker", marker);
            if (error != null) data.put("errorType", error.getClass().getName());
            record("WARMUP", data);
            // The original recovery exits immediately after this marker; bound its journal flush.
            if ("RECOVERY_ON_ACTUAL_ACTIVITY".equals(marker) && writer != null)
                writer.submit(() -> {}).get(100, TimeUnit.MILLISECONDS);
        } catch (Throwable ignored) {}
    }
    private static void record(String state, JSONObject data) {
        try {
            if (writer == null) return;
            JSONObject row = new JSONObject().put("timeUtcMillis", System.currentTimeMillis()).put("uptimeMillis", SystemClock.uptimeMillis())
                    .put("pid", Process.myPid()).put("state", state);
            if (data != null) row.put("data", data);
            final byte[] bytes = (row.toString() + "\n").getBytes(StandardCharsets.UTF_8);
            writer.execute(() -> {
                try {
                    File directory = DiagnosticData.directory(application);
                    if (!directory.isDirectory() && !directory.mkdirs()) return;
                    File file = new File(directory, "events.jsonl");
                    if (file.length() + bytes.length > 64 * 1024) {
                        File old = new File(directory, "events.previous.jsonl");
                        if (old.exists() && !old.delete()) return;
                        if (file.exists() && !file.renameTo(old)) return;
                    }
                    try (FileOutputStream stream = new FileOutputStream(file, true)) { stream.write(bytes); }
                } catch (Exception ignored) {}
            });
        } catch (Throwable ignored) {}
    }
    private static JSONObject snapshot() throws Exception {
        Thread main = Looper.getMainLooper().getThread();
        JSONArray frames = new JSONArray(); int count = 0;
        for (StackTraceElement frame : main.getStackTrace()) { if (++count > 64) break; frames.put(frame.toString()); }
        JSONObject result = new JSONObject().put("status", "captured").put("pid", Process.myPid())
                .put("application", application.getClass().getName()).put("process", Application.getProcessName())
                .put("mainThread", new JSONObject().put("state", main.getState().name()).put("stack", frames));
        JSONObject warmup = new JSONObject();
        Class<?> hooks = Class.forName("com.byd.waze.warmup.WarmupHooks", false, application.getClassLoader());
        for (String name : new String[]{"requested", "online", "initializerComplete", "recoveryPending", "visibleActivities"}) {
            Field field = hooks.getDeclaredField(name); field.setAccessible(true); warmup.put(name, field.get(null));
        }
        JSONArray activityInfo = new JSONArray();
        for (Activity a : activities.keySet()) {
            try {
                activityInfo.put(new JSONObject().put("activity", a.getClass().getName()).put("taskId", a.getTaskId())
                        .put("displayId", a.getWindowManager().getDefaultDisplay().getDisplayId()).put("finishing", a.isFinishing()));
            } catch (Exception ignored) {}
        }
        return result.put("warmupObserved", warmup).put("activitiesObserved", activityInfo);
    }
    private static void serve() {
        try (LocalServerSocket server = new LocalServerSocket(DiagnosticData.socketName())) {
            while (true) {
                try (LocalSocket client = server.accept()) {
                    if (client.getPeerCredentials().getUid() != Process.myUid()) continue;
                    client.setSoTimeout(2000);
                    if (client.getInputStream().read() != 'S') continue;
                    JSONObject response;
                    try { response = snapshot(); }
                    catch (Exception failure) { response = DiagnosticData.error("snapshot_failed", failure); }
                    byte[] data = response.toString().getBytes(StandardCharsets.UTF_8);
                    if (data.length > DiagnosticData.MAX_BYTES) continue;
                    client.getOutputStream().write(data); client.getOutputStream().flush();
                } catch (Exception ignored) { /* A failed request does not stop the listener. */ }
            }
        } catch (Exception ignored) { event("DIAGNOSTIC_SOCKET_UNAVAILABLE", null); }
    }
}
