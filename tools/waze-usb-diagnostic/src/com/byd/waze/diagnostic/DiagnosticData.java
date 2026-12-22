package com.byd.waze.diagnostic;

import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.hardware.display.DisplayManager;
import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.os.Build;
import android.os.Process;
import android.util.Xml;
import android.view.Display;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;

final class DiagnosticData {
    static final String BUILD = "byd-waze-usb-diagnostic-v1";
    static final int MAX_BYTES = 96 * 1024;
    static File directory(Context context) { return new File(context.getFilesDir(), "byd-wake-diagnostic"); }
    static String socketName() { return "byd_waze_diagnostic_" + Process.myUid(); }
    static byte[] boundedRead(InputStream stream, int limit) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] block = new byte[4096]; int count;
        while ((count = stream.read(block)) != -1) {
            if (bytes.size() + count > limit) throw new IllegalStateException("Diagnostic response limit exceeded");
            bytes.write(block, 0, count);
        }
        return bytes.toByteArray();
    }
    static JSONObject error(String state, Throwable error) {
        JSONObject result = new JSONObject();
        try { result.put("status", state).put("errorType", error.getClass().getName()); } catch (Exception ignored) {}
        return result;
    }
    private static JSONObject liveProcess() {
        // Connecting to an existing abstract socket never starts Waze or a service.
        ScheduledExecutorService deadline = Executors.newSingleThreadScheduledExecutor();
        String stage = "connect";
        long began = android.os.SystemClock.uptimeMillis();
        try (LocalSocket socket = new LocalSocket()) {
            // Android's timed-connect overload is not implemented on some releases.
            deadline.schedule(() -> { try { socket.close(); } catch (Exception ignored) {} }, 2500, TimeUnit.MILLISECONDS);
            socket.connect(new LocalSocketAddress(socketName(), LocalSocketAddress.Namespace.ABSTRACT));
            stage = "peer_authentication";
            if (socket.getPeerCredentials().getUid() != Process.myUid()) throw new SecurityException("Unexpected diagnostic peer");
            socket.setSoTimeout(2000);
            stage = "request";
            socket.getOutputStream().write('S'); socket.getOutputStream().flush();
            stage = "read_response";
            byte[] bytes = boundedRead(socket.getInputStream(), MAX_BYTES);
            stage = "parse_response";
            return new JSONObject(new String(bytes, StandardCharsets.UTF_8));
        } catch (Exception failure) {
            JSONObject result = error("no_live_response", failure);
            try { result.put("stage", stage).put("durationMillis", android.os.SystemClock.uptimeMillis() - began); } catch (Exception ignored) {}
            return result;
        }
        finally { deadline.shutdownNow(); }
    }
    private static JSONObject warmupPreferences(Context context) {
        JSONObject result = new JSONObject();
        File path = new File(context.getApplicationInfo().dataDir, "shared_prefs/byd_waze_warmup.xml");
        if (!path.exists()) path = new File(path + ".bak");
        if (!path.exists()) return result;
        // Plain reads only: AtomicFile.openRead can restore/rename Waze's own preference files.
        try (FileInputStream stream = new FileInputStream(path)) {
            byte[] bytes = boundedRead(stream, 16 * 1024);
            XmlPullParser parser = Xml.newPullParser();
            parser.setInput(new java.io.ByteArrayInputStream(bytes), "UTF-8");
            int type;
            while ((type = parser.next()) != XmlPullParser.END_DOCUMENT) {
                if (type != XmlPullParser.START_TAG) continue;
                String key = parser.getAttributeValue(null, "name");
                if (!("armed".equals(key) || "last_state".equals(key) || "online_seen".equals(key)
                        || "initializer_complete".equals(key) || "recovery_pending".equals(key))) continue;
                if ("boolean".equals(parser.getName())) result.put(key, Boolean.parseBoolean(parser.getAttributeValue(null, "value")));
                else if ("string".equals(parser.getName())) result.put(key, parser.nextText());
            }
        } catch (Exception failure) { return error("preference_read_failed", failure); }
        return result;
    }
    private static JSONArray journal(Context context) {
        JSONArray result = new JSONArray();
        for (String name : new String[]{"events.previous.jsonl", "events.jsonl"}) {
            File file = new File(directory(context), name);
            if (!file.exists()) continue;
            try (FileInputStream stream = new FileInputStream(file)) {
                String text = new String(boundedRead(stream, MAX_BYTES), StandardCharsets.UTF_8);
                for (String line : text.split("\n")) {
                    try {
                        JSONObject row = new JSONObject(line);
                        if (result.length() >= 300) result.remove(0);
                        result.put(row);
                    } catch (Exception partialLine) { /* Concurrent final line can be incomplete. */ }
                }
            } catch (Exception failure) { result.put(error("journal_read_failed", failure)); }
        }
        return result;
    }
    static JSONObject collect(Context context) throws Exception {
        JSONObject report = new JSONObject().put("format", BUILD).put("capturedAtUtcMillis", System.currentTimeMillis())
                .put("diagnosticProcess", Application.getProcessName()).put("diagnosticPid", Process.myPid())
                .put("diagnosticApplication", context.getApplicationContext().getClass().getName())
                .put("androidApi", Build.VERSION.SDK_INT).put("manufacturer", Build.MANUFACTURER).put("model", Build.MODEL);
        PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
        report.put("wazeVersion", info.versionName).put("wazeVersionCode", info.getLongVersionCode());
        report.put("fineLocationGranted", context.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == 0);
        report.put("backgroundLocationGranted", context.checkSelfPermission(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION) == 0);
        report.put("liveWazeProcess", liveProcess()).put("warmupPersisted", warmupPreferences(context)).put("events", journal(context));
        JSONArray tasks = new JSONArray();
        try {
            ActivityManager manager = context.getSystemService(ActivityManager.class);
            for (ActivityManager.AppTask task : manager.getAppTasks()) {
                ActivityManager.RecentTaskInfo t = task.getTaskInfo();
                tasks.put(new JSONObject().put("taskId", t.taskId).put("numActivities", t.numActivities)
                        .put("topActivity", t.topActivity == null ? JSONObject.NULL : t.topActivity.getClassName())
                        .put("baseActivity", t.baseActivity == null ? JSONObject.NULL : t.baseActivity.getClassName()));
            }
        } catch (Exception failure) { report.put("taskReadError", failure.getClass().getName()); }
        report.put("ownPackageTasks", tasks);
        report.put("taskDisplayLimit", "Task display IDs are not public Android APIs. Live Activity display IDs and lifecycle history are included when available.");
        JSONArray displays = new JSONArray();
        try {
            for (Display display : context.getSystemService(DisplayManager.class).getDisplays()) {
                displays.put(new JSONObject().put("displayId", display.getDisplayId()).put("state", display.getState()).put("flags", display.getFlags()));
            }
        } catch (Exception failure) { report.put("displayReadError", failure.getClass().getName()); }
        report.put("displays", displays);
        report.put("limits", "Own app Java state only. No system logcat, native stacks, GPS coordinates, routes, account data or automatic recovery. A stack is an instant observation, not proof of a stall.");
        return report;
    }
}
