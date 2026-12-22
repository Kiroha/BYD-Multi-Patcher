package com.bydspotifymanager.app;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/** Exact original APKMirror variants; never selected by an unchecked user version label. */
final class AbrpVersionProfile {
    static final AbrpVersionProfile VERSION_717 = new AbrpVersionProfile("7.1.7", 5980L,
            "01fb6a0da82ddcd904c2b96a984bd86426f0c34f975f7cc1bd348cded4be5450");
    static final AbrpVersionProfile VERSION_718 = new AbrpVersionProfile("7.1.8", 6013L,
            "5e030c0a8d5fd4633a68b20ef28c02715a93edbdaea23829d6e2c1ffb670de69");
    static final AbrpVersionProfile VERSION_7112 = new AbrpVersionProfile("7.1.12", 6050L,
            "bfaf4841d859316e1063f4570902d119c2e63c4dda7fd9b7faa1cd818218e2bf");
    static final String SUPPORTED_LABEL = "7.1.7 / 7.1.8 / 7.1.12";
    final String versionName;
    final long versionCode;
    final String baseSha256;
    final Set<String> apkNames;
    final String mainApplicationDexEntry;
    final String locationDexEntry;
    final String ttsDexEntry;
    final String hookDexEntry;
    final String hookAsset;

    private AbrpVersionProfile(String versionName, long versionCode, String baseSha256) {
        this.versionName = versionName;
        this.versionCode = versionCode;
        this.baseSha256 = baseSha256;
        boolean mergedDex = versionCode == 6050L;
        this.mainApplicationDexEntry = mergedDex ? "classes2.dex" : "classes3.dex";
        this.locationDexEntry = mergedDex ? "classes2.dex" : "classes5.dex";
        this.ttsDexEntry = mergedDex ? "classes2.dex" : "classes7.dex";
        this.hookDexEntry = mergedDex ? "classes3.dex" : "classes8.dex";
        this.hookAsset = mergedDex ? "abrp_direct_hook_7112/classes.dex" : "abrp_direct_hook/classes.dex";
        Set<String> names = new LinkedHashSet<>();
        names.add("base.apk");
        for (String split : new String[]{"arm64_v8a", "armeabi_v7a", "ldpi", "mdpi", "tvdpi", "hdpi",
                "xhdpi", "xxhdpi", "xxxhdpi", "ar", "de", "en", "es", "et", "fi", "fr", "hi", "hu",
                "in", "it", "ja", "ko", "ms", "nl", "pl", "pt", "ru", "sv", "th", "tr", "uk", "vi", "zh"}) {
            names.add("split_config." + split + ".apk");
        }
        if (versionCode != 6050L) {
            names.add("split_config.x86.apk");
            names.add("split_config.x86_64.apk");
        }
        this.apkNames = Collections.unmodifiableSet(names);
    }

    static AbrpVersionProfile find(String name, long code) {
        for (AbrpVersionProfile profile : new AbrpVersionProfile[]{VERSION_717, VERSION_718, VERSION_7112}) {
            if (profile.versionName.equals(name) && profile.versionCode == code) return profile;
        }
        return null;
    }
}
