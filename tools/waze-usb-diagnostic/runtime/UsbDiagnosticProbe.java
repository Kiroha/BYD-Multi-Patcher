package com.byd.wazeusbprobe;

import android.app.Instrumentation;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** VM-only fixture: deliberately stalls Waze's main thread, never shipped in Waze. */
public final class UsbDiagnosticProbe extends Instrumentation {
    private Bundle args;
    @Override public void onCreate(Bundle args) { this.args = args; start(); }
    @Override public void onStart() {
        Bundle result = new Bundle();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try {
            if (!"sdk_gphone64_x86_64".equals(android.os.Build.PRODUCT))
                throw new IllegalStateException("Dedicated emulator fixture only");
            int delay = Integer.parseInt(args.getString("block_ms", "90000"));
            if (delay < 1000 || delay > 120000) throw new IllegalArgumentException("Invalid duration");
            new Handler(Looper.getMainLooper()).post(() -> {
                entered.countDown();
                try { release.await(125, TimeUnit.SECONDS); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            });
            if (!entered.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Main thread already blocked");
            Bundle status = new Bundle(); status.putString("fixture", "MAIN_THREAD_BLOCKED");
            sendStatus(1, status);
            Log.i("BYD_UsbFixture", "MAIN_THREAD_BLOCKED pid=" + android.os.Process.myPid());
            Thread.sleep(delay);
            result.putString("result", "main thread released");
        } catch (Throwable e) { result.putString("error", e.toString()); }
        finally { release.countDown(); }
        finish(result.containsKey("error") ? -1 : 0, result);
    }
}
