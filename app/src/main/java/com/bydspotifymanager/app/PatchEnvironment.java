package com.bydspotifymanager.app;

import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

/** Assets and target-device settings needed by the shared patch engines. */
public interface PatchEnvironment {
    InputStream openAsset(String path) throws IOException;
    String[] targetAbis();
    int targetDensityDpi();
    Locale targetLocale();
}
