package com.bydspotifymanager.app;

import android.content.Context;
import android.os.Build;

import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

/** Supplies the current Android device settings to the shared patch engines. */
final class AndroidPatchEnvironment implements PatchEnvironment {
    private final Context context;

    AndroidPatchEnvironment(Context context) {
        Context application = context.getApplicationContext();
        this.context = application != null ? application : context;
    }

    @Override public InputStream openAsset(String path) throws IOException {
        return context.getAssets().open(path);
    }

    @Override public String[] targetAbis() {
        return Build.SUPPORTED_ABIS.clone();
    }

    @Override public int targetDensityDpi() {
        return context.getResources().getDisplayMetrics().densityDpi;
    }

    @Override public Locale targetLocale() {
        return context.getResources().getConfiguration().getLocales().get(0);
    }
}
