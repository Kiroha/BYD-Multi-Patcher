package com.byd.waze.diagnostic;

import android.app.Application;
import androidx.core.app.CoreComponentFactory;

/** Keep Waze's original constructor out of the diagnostic-only process. */
public final class DiagnosticComponentFactory extends CoreComponentFactory {
    @Override public Application instantiateApplication(ClassLoader loader, String name)
            throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        if ("com.waze:byd_diagnostic".equals(Application.getProcessName())) return new Application();
        return super.instantiateApplication(loader, name);
    }
}
