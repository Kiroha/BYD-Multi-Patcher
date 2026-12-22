package com.byd.wazepauseprobe;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;

/** Separate, bounded probe. Synthetic navigation is restricted to the dedicated emulator. */
public final class RetainedPauseProbe extends Instrumentation {
    private Bundle args;
    private Class<?> hooks;
    private int windowMs;
    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        args = arguments == null ? new Bundle() : arguments;
        start();
    }
    private Object invoke(String method, Class<?>[] types, Object... values) throws Exception {
        return hooks.getMethod(method, types).invoke(null, values);
    }
    private String snapshot() throws Exception { return (String)invoke("snapshotForTest", new Class<?>[0]); }
    private void enabled(boolean value) throws Exception {
        if (!Boolean.TRUE.equals(invoke("setEnabledForVmTest", new Class<?>[]{boolean.class}, value)))
            throw new IllegalStateException("VM enable control rejected");
    }
    private void navigation(boolean navigating, int reason) throws Exception {
        if (!Boolean.TRUE.equals(invoke("navigationForVmTest", new Class<?>[]{boolean.class, int.class}, navigating, reason)))
            throw new IllegalStateException("VM navigation control rejected");
    }
    private String await(String token) throws Exception {
        long until = SystemClock.elapsedRealtime() + 7000;
        String value;
        do {
            value = snapshot();
            if (value.contains("fault=true")) throw new IllegalStateException("Controller fault: " + value);
            if (value.contains(token)) return value;
            SystemClock.sleep(100);
        } while (SystemClock.elapsedRealtime() < until);
        throw new IllegalStateException("Missing state " + token + ": " + value);
    }
    private JSONObject nativeSnapshot(Context context) throws Exception {
        Field field = hooks.getDeclaredField("manager");
        field.setAccessible(true);
        Object manager = field.get(null);
        if (manager == null) throw new IllegalStateException("Native manager unavailable");
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<String> state = new AtomicReference<>();
        AtomicReference<Throwable> error = new AtomicReference<>();
        Runnable work = () -> {
            try {
                Class<?> power = Class.forName("com.byd.waze.pause.NativePower", false, context.getClassLoader());
                state.set((String)power.getMethod("diagnostic").invoke(null));
            } catch (Throwable failure) { error.set(failure); }
            finally { done.countDown(); }
        };
        Method post = manager.getClass().getMethod("PostPriorityEvent", Runnable.class);
        if (!Boolean.TRUE.equals(post.invoke(manager, work)) || !done.await(5, TimeUnit.SECONDS))
            throw new IllegalStateException("Native observation not dispatched");
        if (error.get() != null) throw new IllegalStateException("Native observation failed", error.get());
        return new JSONObject().put("state", state.get());
    }
    private JSONObject phase(String name, Context context) throws Exception {
        String before = snapshot();
        long wall = SystemClock.elapsedRealtime(), cpu = Process.getElapsedCpuTime();
        SystemClock.sleep(windowMs);
        long cpuDelta = Process.getElapsedCpuTime() - cpu, wallDelta = SystemClock.elapsedRealtime() - wall;
        return new JSONObject().put("name", name).put("before", before).put("after", snapshot())
                .put("elapsed_ms", wallDelta).put("process_cpu_ms", cpuDelta)
                .put("cpu_one_core_percent", 100.0 * cpuDelta / wallDelta)
                .put("native", nativeSnapshot(context));
    }
    @Override public void onStart() {
        JSONObject output = new JSONObject();
        JSONArray phases = new JSONArray();
        Bundle result = new Bundle();
        SharedPreferences prefs = null;
        boolean markerSaved = false, existed = false, previous = false, vm = false;
        int status = 0;
        try {
            String mode = args.getString("mode", "vm-cycle");
            vm = "vm-cycle".equals(mode) || "vm-wake".equals(mode);
            if (!vm && !"observe".equals(mode)) throw new IllegalArgumentException("Unknown mode");
            if (vm && !("ranchu".equals(Build.HARDWARE) || "goldfish".equals(Build.HARDWARE)))
                throw new IllegalStateException("Synthetic tests require the emulator");
            windowMs = Integer.parseInt(args.getString("window_ms", "8000"));
            if (windowMs < 1000 || windowMs > 20000) throw new IllegalArgumentException("Invalid measurement window");
            runOnMainSync(() -> {});
            Context context = getTargetContext();
            hooks = Class.forName("com.byd.waze.pause.RetainedHooks", false, context.getClassLoader());
            prefs = context.getSharedPreferences("byd_waze_warmup", 0);
            existed = prefs.contains("armed"); previous = prefs.getBoolean("armed", false); markerSaved = true;
            output.put("marker_before_exists", existed).put("marker_before_value", previous);
            if (!prefs.edit().putBoolean("armed", true).commit()) throw new IllegalStateException("Marker update failed");
            runOnMainSync(() -> context.startForegroundService(new Intent("com.byd.waze.action.BACKGROUND_WARMUP")
                    .setClassName("com.waze", "com.byd.waze.warmup.BootstrapService")));
            await("ready=true");
            await("background=true");
            await("retained=true");
            output.put("initial", snapshot()).put("mode", mode);
            SystemClock.sleep(10000);
            if ("vm-wake".equals(mode)) {
                navigation(false, 6); await("gpsOwned=true");
                phases.put(phase("hidden_before_activity", context));
                int pid = Process.myPid();
                Intent launch = context.getPackageManager().getLaunchIntentForPackage("com.waze");
                if (launch == null) throw new IllegalStateException("No Waze launcher Activity");
                long launchAt = SystemClock.elapsedRealtime();
                runOnMainSync(() -> context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
                await("background=false"); await("gpsOwned=false"); await("retained=false");
                output.put("activity_foreground_transition_ms", SystemClock.elapsedRealtime() - launchAt)
                        .put("same_process_after_open", pid == Process.myPid());
                SystemClock.sleep(2000);
                phases.put(phase("activity_foreground", context));
                runOnMainSync(() -> context.startActivity(new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
                await("activities=0"); await("background=true"); await("retained=true");
                await("surfaceOwners=0");
                if (snapshot().contains("idle=true")) await("gpsOwned=true");
                output.put("returned_home", true).put("state_after_home", snapshot());
            } else if (vm) {
                enabled(false); await("retained=false");
                phases.put(phase("disabled_unknown_route", context));
                enabled(true); await("retained=true");
                phases.put(phase("retained_unknown_route", context));
                navigation(false, 6); await("gpsOwned=true");
                phases.put(phase("retained_confirmed_idle", context));
                navigation(true, 9); await("gpsOwned=false");
                phases.put(phase("active_route_restored", context));
                navigation(false, 5); await("gpsOwned=false");
                if (snapshot().contains("shutdown=true")) throw new IllegalStateException("Navigation end marked application shutdown");
                output.put("navigation_end_keeps_application", true);
            } else {
                // No synthetic route state, disabling, or GPS command is issued on the vehicle.
                phases.put(phase("observe_actual_background_state", context));
            }
            output.put("completed", true);
        } catch (Throwable failure) {
            status = 1;
            try { output.put("failure", failure.toString()); if (hooks != null) output.put("last_state", snapshot()); }
            catch (Throwable ignored) {}
            if (hooks != null) {
                try { output.put("failure_native_state", nativeSnapshot(getTargetContext())); }
                catch (Throwable observationFailed) {
                    try { output.put("failure_native_observation", observationFailed.toString()); } catch (Exception ignored) {}
                }
            }
        } finally {
            if (vm && hooks != null) {
                try { enabled(false); await("retained=false"); }
                catch (Throwable failure) { status = 1; try { output.put("disable_cleanup_failed", failure.toString()); } catch (Exception ignored) {} }
            }
            if (markerSaved) {
                SharedPreferences.Editor edit = prefs.edit();
                if (existed) edit.putBoolean("armed", previous); else edit.remove("armed");
                boolean restored = edit.commit() && prefs.contains("armed") == existed && prefs.getBoolean("armed", false) == previous;
                try { output.put("marker_restored", restored); } catch (Exception ignored) {}
                if (!restored) status = 1;
            }
        }
        try { output.put("phases", phases).put("instrumentation_cpu_included", true).put("gpu_measured", false); }
        catch (Exception ignored) { status = 1; }
        String encoded = output.toString();
        if (encoded.length() > 200000) { encoded = "{\"failure\":\"OUTPUT_TOO_LARGE\"}"; status = 1; }
        result.putString("retained_pause_json", encoded);
        finish(status, result);
    }
}
