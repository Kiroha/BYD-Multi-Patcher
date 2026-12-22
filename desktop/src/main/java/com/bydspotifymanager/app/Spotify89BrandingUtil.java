package com.bydspotifymanager.app;

import java.io.IOException;

/** Desktop binding for the same 8.9 launcher treatment as the Android renderer. */
final class Spotify89BrandingUtil {
    static final String[] DENSITY_ICONS = IconBrandingUtil.DENSITY_ICONS;
    private Spotify89BrandingUtil() {}

    static byte[] brandDensityIcon(byte[] data, int hue, boolean badge) throws IOException {
        return IconBrandingUtil.brandDensityIcon(data, hue, badge);
    }

    static byte[] buildAdaptiveForeground(byte[] data, int hue, boolean badge) throws IOException {
        return IconBrandingUtil.buildAdaptiveForegroundPng(data, hue, badge);
    }
}
