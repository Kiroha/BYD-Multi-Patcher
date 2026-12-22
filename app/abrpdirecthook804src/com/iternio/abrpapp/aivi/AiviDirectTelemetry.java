package com.iternio.abrpapp.aivi;

import android.content.Context;

import java.lang.reflect.InvocationTargetException;

/**
 * Named-package entry point kept for the shared DirectTelemetryApplication.
 * ABRP 8.0.4's R8 output lives in the unnamed package, which javac cannot reference from a named
 * package, so the real implementation (default-package AbrpDirectTelemetry804) is bound by name.
 */
public final class AiviDirectTelemetry {
    private AiviDirectTelemetry() {}

    public static void install(Context context) {
        try {
            Class.forName("AbrpDirectTelemetry804")
                    .getMethod("install", Context.class).invoke(null, context);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException(e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Package-private BydBatteryReader is not reachable from the default-package implementation. */
    public static Double readBydSocPercent(Context context) {
        return BydBatteryReader.read(context).percent;
    }
}
