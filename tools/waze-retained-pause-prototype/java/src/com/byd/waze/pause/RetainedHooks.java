package com.byd.waze.pause;

import android.Manifest;
import android.app.Activity;
import android.app.Application;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Isolated Waze 5.25.5.0 prototype. No exported IPC, polling, task creation or process freezing. */
public final class RetainedHooks {
    private static final String TAG = "BYD_WazePause";
    private static volatile Application application;
    private static volatile Object manager;
    private static volatile Object lastCoordinator;
    private static volatile Thread nativeThread;
    private static volatile Handler dispatcher;
    private static boolean installed;
    private static final PauseController CONTROL = new PauseController(new Backend());
    private RetainedHooks() {}

    private static Object get(Object owner, String fieldName) throws Exception {
        Class<?> type = owner.getClass();
        while (type != null) {
            try { Field f = type.getDeclaredField(fieldName); f.setAccessible(true); return f.get(owner); }
            catch (NoSuchFieldException notHere) { type = type.getSuperclass(); }
        }
        throw new NoSuchFieldException(fieldName);
    }
    private static Object call(Object object, String method) throws Exception {
        return object.getClass().getMethod(method).invoke(object);
    }
    private static void failure(Throwable error) {
        CONTROL.failAwake();
        Log.e(TAG, "HOOK_FAIL_AWAKE " + error.getClass().getSimpleName());
    }
    public static void install(Application app) {
        try {
            synchronized (RetainedHooks.class) {
                if (installed) return;
                installed = true;
                application = app;
            }
            app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
                // PreStarted is API29+ and runs before the Activity's native foreground work.
                @Override public void onActivityPreStarted(Activity a) { CONTROL.activityStarted(a); }
                @Override public void onActivityStarted(Activity a) { CONTROL.activityStarted(a); }
                @Override public void onActivityStopped(Activity a) { CONTROL.activityStopped(a); }
                @Override public void onActivityCreated(Activity a, Bundle b) {}
                @Override public void onActivityResumed(Activity a) {}
                @Override public void onActivityPaused(Activity a) {}
                @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
                @Override public void onActivityDestroyed(Activity a) {}
            });
            Log.i(TAG, "HOOKS_INSTALLED");
        } catch (Throwable error) { failure(error); }
    }
    /** Injected at the actual native-looper initialization entry, never inferred from a thread name. */
    public static void bind(Object existingManager) {
        try {
            if (nativeThread != null && nativeThread != Thread.currentThread()) throw new IllegalStateException("Dispatcher changed");
            Object existingDispatcher = get(existingManager, "mWazeNativeLooperDispatcher");
            if (!(existingDispatcher instanceof Handler)
                || ((Handler) existingDispatcher).getLooper() != Looper.myLooper()) throw new IllegalStateException("Not native looper");
            manager = existingManager;
            dispatcher = (Handler) existingDispatcher;
            nativeThread = Thread.currentThread();
            Log.i(TAG, NativePower.bindCurrentThread() ? "NATIVE_DISPATCHER_BOUND" : "NATIVE_BIND_UNAVAILABLE");
        } catch (Throwable error) { failure(error); }
    }
    public static void initialized() { try { CONTROL.initialized(); } catch (Throwable e) { failure(e); } }
    public static void coordinator(Object coordinator) {
        lastCoordinator = coordinator;
        try { CONTROL.coordinator((Boolean)get(coordinator, "j") || (Boolean)get(coordinator, "k")); }
        catch (Throwable e) { failure(e); }
    }
    public static void surfaceAdd(Object renderThread, Object surface) {
        try { CONTROL.surfaceAdded(get(renderThread, "e"), surface); }
        catch (Throwable e) { failure(e); }
    }
    /** Original e.f has already replaced p0 with its registry List by this return point. */
    public static void surfaceRemoved(Object registry, Object surface) {
        try { CONTROL.surfaceRemoved(registry, surface); } catch (Throwable e) { failure(e); }
    }
    public static void legacySurfaceAdd(Object surface) { try { CONTROL.surfaceAdded(surface, surface); } catch (Throwable e) { failure(e); } }
    public static void legacySurfaceRemoved(Object surface) { try { CONTROL.surfaceRemoved(surface, surface); } catch (Throwable e) { failure(e); } }
    public static void navigation(boolean navigating, int reason) { try { CONTROL.navigation(navigating, reason); } catch (Throwable e) { failure(e); } }
    public static void navigationRequested() { try { CONTROL.navigationRequested(); } catch (Throwable e) { failure(e); } }
    /** Bypasses only lg.t's dedupe for a real, missed headless background transition. */
    public static boolean claimInitialBackgroundReplay() {
        try {
            if (Looper.myLooper() != Looper.getMainLooper()) return false;
            Object currentManager = manager, coordinator = lastCoordinator;
            if (currentManager == null || coordinator == null || Boolean.TRUE.equals(call(currentManager, "isShutdown"))) return false;
            boolean appStarted = Boolean.TRUE.equals(currentManager.getClass().getMethod("isAppStarted").invoke(null));
            boolean hidden = !(Boolean)get(coordinator, "j") && !(Boolean)get(coordinator, "k");
            boolean claimed = CONTROL.claimInitialBackgroundReplay(hidden, appStarted);
            if (claimed) Log.i(TAG, "INITIAL_BACKGROUND_REPLAY_CLAIMED");
            return claimed;
        } catch (Throwable error) { failure(error); return false; }
    }
    public static void background() { try { CONTROL.nativeBackground(); } catch (Throwable e) { failure(e); } }
    public static void foreground() { try { CONTROL.nativeForeground(); } catch (Throwable e) { failure(e); } }
    public static void shutdown() { try { CONTROL.shutdown(); } catch (Throwable e) { failure(e); } }
    public static boolean providerStarting(Object provider) { try { return CONTROL.allowProviderStart(provider); } catch (Throwable e) { failure(e); return true; } }
    public static boolean providerStopping(Object provider) { try { return CONTROL.allowProviderStop(provider); } catch (Throwable e) { failure(e); return true; } }
    public static boolean skipWatchdog(Object provider) {
        try { return CONTROL.skipWatchdog(provider); } catch (Throwable e) { failure(e); return false; }
    }
    public static String snapshotForTest() { return CONTROL.snapshot(); }
    /** Same-process instrumentation only; refuses synthetic idle on the physical vehicle. */
    private static boolean isVm() {
        return ("ranchu".equals(Build.HARDWARE) || "goldfish".equals(Build.HARDWARE))
            && (Build.FINGERPRINT.startsWith("google/sdk_gphone") || Build.FINGERPRINT.startsWith("generic/"));
    }
    public static boolean setEnabledForVmTest(boolean enabled) {
        if (!isVm()) return false;
        if (enabled) CONTROL.enable(); else CONTROL.disable();
        return true;
    }
    public static String nativeDiagnosticForTest() { return NativePower.diagnostic(); }
    public static boolean navigationForVmTest(boolean navigating, int reason) {
        if (!isVm()) return false;
        Log.i(TAG, "VM_SYNTHETIC_NAVIGATION");
        navigation(navigating, reason);
        return true;
    }
    private static final class Backend implements PauseController.Backend {
        @Override public boolean isNativeThread() { return nativeThread != null && Thread.currentThread() == nativeThread; }
        @Override public boolean post(Runnable runnable, boolean priority) {
            Object current = manager;
            if (current == null || dispatcher == null) return false;
            try {
                Method method = current.getClass().getMethod(priority ? "PostPriorityEvent" : "PostRunnable", Runnable.class);
                return Boolean.TRUE.equals(method.invoke(current, runnable));
            } catch (Throwable error) { return false; }
        }
        @Override public boolean retain() { return NativePower.pause(); }
        @Override public boolean release(boolean rearmBackground) { return NativePower.resume(rearmBackground); }
        @Override public boolean isShutdown() {
            try { return manager == null || Boolean.TRUE.equals(call(manager, "isShutdown")); }
            catch (Throwable error) { return true; }
        }
        @Override public Object currentProvider() throws Exception { return call(manager, "getLocationListner"); }
        @Override public boolean supported(Object provider) { return "com.waze.ch.a.a".equals(provider.getClass().getName()); }
        @Override public boolean started(Object provider) throws Exception { return (Boolean)get(provider, "mStarted"); }
        @Override public boolean permitted() {
            Application current = application;
            return current != null && current.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        }
        @Override public void stop(Object provider) throws Exception { call(provider, "stop"); }
        @Override public void start(Object provider) throws Exception { call(provider, "start"); }
        @Override public void event(String event) { Log.i(TAG, event); }
    }
}
