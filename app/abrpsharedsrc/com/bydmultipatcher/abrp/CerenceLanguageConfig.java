package com.bydmultipatcher.abrp;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Shared patcher/runtime contract: the asset contains exactly one supported BCP 47 tag. */
public final class CerenceLanguageConfig {
    public static final String ASSET_NAME = "byd_cerence_language.txt";
    public static final String ZIP_ENTRY = "assets/" + ASSET_NAME;
    public static final String DEFAULT_TAG = "fr-FR";
    private static final String[] TAGS = {"fr-FR", "en-US", "en-GB", "de-DE", "es-ES", "it-IT", "pt-PT", "pt-BR"};
    private static final String[] LABELS = {"Français (France)", "English (United States)", "English (United Kingdom)",
            "Deutsch (Deutschland)", "Español (España)", "Italiano (Italia)", "Português (Portugal)", "Português (Brasil)"};

    private CerenceLanguageConfig() {}
    public static String[] tags() { return TAGS.clone(); }
    public static String[] labels() { return LABELS.clone(); }
    public static String requireTag(String tag) {
        for (String supported : TAGS) if (supported.equals(tag)) return supported;
        throw new IllegalArgumentException("Unsupported Cerence language tag: " + tag);
    }
    public static String label(String tag) {
        requireTag(tag);
        for (int i = 0; i < TAGS.length; i++) if (TAGS[i].equals(tag)) return LABELS[i];
        throw new AssertionError(tag);
    }
    public static byte[] encode(String tag) { return requireTag(tag).getBytes(StandardCharsets.UTF_8); }
    public static String read(InputStream in) throws IOException {
        byte[] data = new byte[32];
        int size = 0;
        int next;
        while ((next = in.read()) != -1) {
            if (size == data.length) throw new IOException("Cerence language asset is too long");
            data[size++] = (byte) next;
        }
        return requireTag(new String(data, 0, size, StandardCharsets.UTF_8));
    }
}
