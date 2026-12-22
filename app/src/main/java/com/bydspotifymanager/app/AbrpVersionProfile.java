package com.bydspotifymanager.app;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/** Exact original APKMirror variants; never selected by an unchecked user version label. */
final class AbrpVersionProfile {
    private static final String[] LANGUAGES = {"ar", "de", "en", "es", "et", "fi", "fr", "hi", "hu",
            "in", "it", "ja", "ko", "ms", "nl", "pl", "pt", "ru", "sv", "th", "tr", "uk", "vi", "zh"};
    private static final String[] ALL_DENSITIES = {"ldpi", "mdpi", "tvdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"};

    // 7.1.7 / 7.1.8: universal bundles, seven DEX files.
    static final AbrpVersionProfile VERSION_717 = new AbrpVersionProfile("7.1.7", 5980L,
            "01fb6a0da82ddcd904c2b96a984bd86426f0c34f975f7cc1bd348cded4be5450",
            "classes3.dex", "classes5.dex", "classes7.dex", "classes8.dex", "abrp_direct_hook/classes.dex",
            new String[]{"arm64_v8a", "armeabi_v7a", "x86", "x86_64"}, ALL_DENSITIES, "universal · 120-640dpi");
    static final AbrpVersionProfile VERSION_718 = new AbrpVersionProfile("7.1.8", 6013L,
            "5e030c0a8d5fd4633a68b20ef28c02715a93edbdaea23829d6e2c1ffb670de69",
            "classes3.dex", "classes5.dex", "classes7.dex", "classes8.dex", "abrp_direct_hook/classes.dex",
            new String[]{"arm64_v8a", "armeabi_v7a", "x86", "x86_64"}, ALL_DENSITIES, "universal · 120-640dpi");
    // 7.1.12: ARM bundle; R8 merged all three patched classes into classes2.dex.
    static final AbrpVersionProfile VERSION_7112 = new AbrpVersionProfile("7.1.12", 6050L,
            "bfaf4841d859316e1063f4570902d119c2e63c4dda7fd9b7faa1cd818218e2bf",
            "classes2.dex", "classes2.dex", "classes2.dex", "classes3.dex", "abrp_direct_hook_7112/classes.dex",
            new String[]{"arm64_v8a", "armeabi_v7a"}, ALL_DENSITIES, "arm64-v8a + armeabi-v7a · 120-640dpi");
    // 8.0.4: arm64 / 480-640dpi / Android 10+ bundle; three stock DEX files, patched classes in classes2.dex.
    static final AbrpVersionProfile VERSION_804 = new AbrpVersionProfile("8.0.4", 6166L,
            "92df8cf6915b5086bcb97ca4ca8b3b622da67121179ab1a2f575cca2716c0b26",
            "classes2.dex", "classes2.dex", "classes2.dex", "classes4.dex", "abrp_direct_hook_804/classes.dex",
            new String[]{"arm64_v8a"}, new String[]{"xxhdpi", "xxxhdpi"}, "arm64-v8a · 480-640dpi · Android 10+");
    static final String SUPPORTED_LABEL = "7.1.7 / 7.1.8 / 7.1.12 / 8.0.4";
    private static final AbrpVersionProfile[] ALL = {VERSION_717, VERSION_718, VERSION_7112, VERSION_804};

    final String versionName;
    final long versionCode;
    final String baseSha256;
    final Set<String> apkNames;
    final String mainApplicationDexEntry;
    final String locationDexEntry;
    final String ttsDexEntry;
    final String hookDexEntry;
    final String hookAsset;
    /** Human-readable APKMirror variant, as shown on the download page. */
    final String variantLabel;

    private AbrpVersionProfile(String versionName, long versionCode, String baseSha256,
                               String mainApplicationDexEntry, String locationDexEntry, String ttsDexEntry,
                               String hookDexEntry, String hookAsset, String[] abis, String[] densities,
                               String variantLabel) {
        this.versionName = versionName;
        this.versionCode = versionCode;
        this.baseSha256 = baseSha256;
        this.mainApplicationDexEntry = mainApplicationDexEntry;
        this.locationDexEntry = locationDexEntry;
        this.ttsDexEntry = ttsDexEntry;
        this.hookDexEntry = hookDexEntry;
        this.hookAsset = hookAsset;
        this.variantLabel = variantLabel;
        Set<String> names = new LinkedHashSet<>();
        names.add("base.apk");
        for (String abi : abis) names.add("split_config." + abi + ".apk");
        for (String density : densities) names.add("split_config." + density + ".apk");
        for (String language : LANGUAGES) names.add("split_config." + language + ".apk");
        this.apkNames = Collections.unmodifiableSet(names);
    }

    static AbrpVersionProfile find(String name, long code) {
        for (AbrpVersionProfile profile : ALL) {
            if (profile.versionName.equals(name) && profile.versionCode == code) return profile;
        }
        return null;
    }
}
