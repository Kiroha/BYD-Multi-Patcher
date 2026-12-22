package com.byd.waze.pause;

import java.util.IdentityHashMap;

/** Event-driven controller; only the existing native dispatcher touches provider ownership. */
public final class PauseController {
    public interface Backend {
        boolean isNativeThread();
        boolean post(Runnable runnable, boolean priority);
        boolean retain();
        boolean release(boolean rearmBackground);
        boolean isShutdown();
        Object currentProvider() throws Exception;
        boolean supported(Object provider);
        boolean started(Object provider) throws Exception;
        boolean permitted();
        void stop(Object provider) throws Exception;
        void start(Object provider) throws Exception;
        void event(String event);
    }
    private final Backend backend;
    private final Object lock = new Object();
    private final IdentityHashMap<Object, Boolean> activities = new IdentityHashMap<>();
    private final IdentityHashMap<Object, IdentityHashMap<Object, Integer>> surfaces = new IdentityHashMap<>();
    private long generation;
    private boolean ready, background, coordinatorKnown, coordinatorVisible, idleConfirmed;
    private boolean shutdown, fault, enabled = true;
    private boolean initialBackgroundReplayPending;
    private int routeReason = -1;
    private boolean lastNavigating;
    private boolean navigationSeen;
    private volatile Object ownedProvider;
    private volatile boolean retained;
    private boolean internalOperation;
    private boolean failureReported;

    public PauseController(Backend backend) { this.backend = backend; }

    public void initialized() { synchronized (lock) { ready = true; generation++; } evaluate(false); }
    public void coordinator(boolean visible) {
        synchronized (lock) { coordinatorKnown = true; coordinatorVisible = visible; generation++; }
        evaluate(visible);
    }
    public void activityStarted(Object activity) {
        synchronized (lock) { activities.put(activity, Boolean.TRUE); generation++; }
        evaluate(true);
    }
    public void activityStopped(Object activity) {
        synchronized (lock) {
            if (activities.remove(activity) == null) fault = true;
            generation++;
        }
        evaluate(false);
    }
    public void surfaceAdded(Object owner, Object surface) {
        synchronized (lock) {
            IdentityHashMap<Object, Integer> owned = surfaces.get(owner);
            if (owned == null) { owned = new IdentityHashMap<>(); surfaces.put(owner, owned); }
            Integer count = owned.get(surface);
            owned.put(surface, count == null ? 1 : count + 1);
            generation++;
        }
        evaluate(true);
    }
    /** Called after the original registry removal, never merely when removal was requested. */
    public void surfaceRemoved(Object owner, Object surface) {
        synchronized (lock) {
            IdentityHashMap<Object, Integer> owned = surfaces.get(owner);
            Integer count = owned == null ? null : owned.get(surface);
            if (count == null) fault = true;
            else if (count == 1) { owned.remove(surface); if (owned.isEmpty()) surfaces.remove(owner); }
            else owned.put(surface, count - 1);
            generation++;
        }
        evaluate(false);
    }
    public void navigation(boolean navigating, int reason) {
        boolean changed;
        synchronized (lock) {
            changed = !navigationSeen || lastNavigating != navigating || routeReason != reason;
            navigationSeen = true;
            lastNavigating = navigating;
            routeReason = reason;
            // A default StateFlow value or an initial false bool never passes this gate.
            idleConfirmed = !navigating && (reason == 1 || reason == 6 || reason == 7);
            generation++;
        }
        if (changed) backend.event("NAV navigating=" + navigating + " reason=" + reason + " ready=" + isReady());
        evaluate(!isIdle());
    }
    /** Before native route/deeplink work; a later explicit native idle callback is required again. */
    public void navigationRequested() {
        synchronized (lock) { idleConfirmed = false; routeReason = -1; generation++; }
        evaluate(true);
    }
    /** Only lg.t on main can claim its missed initial background transition. */
    public boolean claimInitialBackgroundReplay(boolean actualCoordinatorHidden, boolean appStarted) {
        synchronized (lock) {
            if (!enabled || !ready || background || initialBackgroundReplayPending || shutdown || fault
                || !appStarted || !actualCoordinatorHidden || !coordinatorKnown || coordinatorVisible
                || !activities.isEmpty() || !surfaces.isEmpty()) return false;
            initialBackgroundReplayPending = true;
            generation++;
            return true;
        }
    }
    public void nativeBackground() {
        synchronized (lock) { background = true; initialBackgroundReplayPending = false; generation++; }
        evaluate(false);
    }
    /** This hook runs inline before onAppForegroundNTV on the native dispatcher. */
    public void nativeForeground() {
        synchronized (lock) { background = false; generation++; }
        evaluate(true);
    }
    public void shutdown() {
        synchronized (lock) { shutdown = true; generation++; }
        evaluate(true);
    }
    public void enable() {
        synchronized (lock) { enabled = true; generation++; }
        evaluate(false);
    }
    public void disable() {
        synchronized (lock) { enabled = false; generation++; }
        evaluate(true);
    }
    public void failAwake() {
        synchronized (lock) { fault = true; generation++; }
        evaluate(true);
    }
    private boolean isReady() { synchronized (lock) { return ready; } }
    private boolean isIdle() { synchronized (lock) { return idleConfirmed; } }
    private boolean shouldRetain() { synchronized (lock) { return enabled && ready && background && !shutdown; } }
    private boolean shouldPause() {
        synchronized (lock) {
            return enabled && ready && background && !shutdown && !fault && coordinatorKnown
                && !coordinatorVisible && idleConfirmed && activities.isEmpty() && surfaces.isEmpty();
        }
    }
    private boolean stopped() { synchronized (lock) { return shutdown; } }
    private long generation() { synchronized (lock) { return generation; } }
    private void evaluate(boolean priority) {
        if (!isReady() && !backend.isNativeThread()) return;
        if (backend.isNativeThread()) reconcile();
        else if (!backend.post(this::reconcile, priority)) {
            // Never make a provider dormant when its dispatcher is unavailable.
            synchronized (lock) { fault = true; generation++; }
        }
    }
    public void reconcile() {
        if (!backend.isNativeThread()) throw new IllegalStateException("Wrong dispatcher");
        try {
            if (stopped() || backend.isShutdown()) {
                ownedProvider = null;
                if (retained) backend.release(false);
                retained = false;
                return;
            }
            if (!shouldRetain()) {
                resumeOwned();
                if (retained) backend.release(background());
                retained = false;
                return;
            }
            // Retention is independent of route state. It never claims that navigation is idle.
            // Reapply after original native background events, which can install a new timeout.
            if (!backend.retain()) {
                resumeOwned();
                if (retained) backend.release(background());
                retained = false;
                reportFailure("NATIVE_RETENTION_UNAVAILABLE");
                return;
            }
            retained = true;
            if (!shouldPause()) { resumeOwned(); return; }
            if (ownedProvider != null) {
                if (backend.currentProvider() != ownedProvider) {
                    ownedProvider = null;
                    failAwake();
                    backend.event("PROVIDER_REPLACED_NOT_RESTARTED");
                }
                return;
            }
            Object provider = backend.currentProvider();
            if (provider == null || !backend.supported(provider) || !backend.permitted() || !backend.started(provider)) return;
            long expected = generation();
            ownedProvider = provider;
            internalOperation = true;
            try { backend.stop(provider); } finally { internalOperation = false; }
            if (backend.started(provider)) throw new IllegalStateException("Provider stop was ineffective");
            if (expected != generation() || !shouldPause()) { resumeOwned(); return; }
            backend.event("GPS_SUSPENDED_ENGINE_RETAINED");
        } catch (Throwable error) {
            synchronized (lock) { fault = true; generation++; }
            try { resumeOwned(); } catch (Throwable ignored) { ownedProvider = null; }
            reportFailure("FAIL_AWAKE " + error.getClass().getSimpleName());
        }
    }
    private boolean background() { synchronized (lock) { return background; } }
    private void reportFailure(String event) {
        if (!failureReported) { failureReported = true; backend.event(event); }
    }
    private void resumeOwned() throws Exception {
        Object provider = ownedProvider;
        if (provider == null) return;
        ownedProvider = null;
        if (stopped() || backend.isShutdown() || backend.currentProvider() != provider) return;
        if (!backend.permitted()) { backend.event("GPS_RESTART_SKIPPED_PERMISSION"); return; }
        internalOperation = true;
        try { backend.start(provider); } finally { internalOperation = false; }
        if (!backend.started(provider)) throw new IllegalStateException("Provider restart was ineffective");
        backend.event("GPS_RESUMED");
    }
    /** A watchdog already queued before stop cannot reacquire our sleeping provider. */
    public boolean skipWatchdog(Object provider) {
        if (provider != ownedProvider) return false;
        if (shouldPause()) return true;
        evaluate(true);
        return false;
    }
    /** Ordinary Waze requests must wake, rather than being silently discarded. */
    public boolean allowProviderStart(Object provider) {
        if (!backend.isNativeThread() && ownedProvider != null) {
            synchronized (lock) { idleConfirmed = false; generation++; }
            if (backend.post(() -> {
                try {
                    if (stopped() || backend.isShutdown()) return;
                    if (backend.currentProvider() != provider || !backend.permitted()) { reconcile(); return; }
                    if (ownedProvider == provider) ownedProvider = null;
                    internalOperation = true;
                    try { backend.start(provider); } finally { internalOperation = false; }
                    if (!backend.started(provider)) throw new IllegalStateException("Deferred start ineffective");
                    backend.event("GPS_RESUME_BY_DEFERRED_WAZE_START");
                } catch (Throwable error) { failAwake(); }
            }, true)) return false;
            failAwake();
        }
        providerStarting(provider);
        return true;
    }
    public boolean allowProviderStop(Object provider) {
        if (!backend.isNativeThread() && provider == ownedProvider) {
            synchronized (lock) { idleConfirmed = false; generation++; }
            if (backend.post(() -> {
                if (ownedProvider == provider) ownedProvider = null;
                internalOperation = true;
                try { backend.stop(provider); } catch (Throwable error) { failAwake(); }
                finally { internalOperation = false; }
                backend.event("GPS_STOP_BY_DEFERRED_WAZE_STOP");
            }, true)) return false;
            failAwake();
        }
        providerStopping(provider);
        return true;
    }
    public void providerStarting(Object provider) {
        if (internalOperation && backend.isNativeThread()) return;
        if (ownedProvider != null) {
            synchronized (lock) { idleConfirmed = false; generation++; }
            if (backend.isNativeThread() && provider == ownedProvider) {
                ownedProvider = null; // The original start immediately below this hook owns the restart.
                backend.event("GPS_RESUME_BY_WAZE_START");
            } else evaluate(true);
        }
    }
    /** Waze's own stop cancels ownership, so foreground cannot restart an intentionally stopped GPS. */
    public void providerStopping(Object provider) {
        if (internalOperation && backend.isNativeThread()) return;
        if (provider == ownedProvider) {
            ownedProvider = null;
            synchronized (lock) { idleConfirmed = false; generation++; }
            backend.event("GPS_OWNERSHIP_RELEASED_BY_WAZE_STOP");
        }
    }
    public String snapshot() {
        synchronized (lock) {
            return "ready=" + ready + " background=" + background + " coordinatorKnown=" + coordinatorKnown
                + " visible=" + coordinatorVisible + " activities=" + activities.size() + " surfaceOwners=" + surfaces.size()
                + " idle=" + idleConfirmed + " reason=" + routeReason + " shutdown=" + shutdown + " fault=" + fault
                + " gpsOwned=" + (ownedProvider != null) + " retained=" + retained
                + " initialBgReplayPending=" + initialBackgroundReplayPending + " generation=" + generation;
        }
    }
}
