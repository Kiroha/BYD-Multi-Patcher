package com.bydspotifymanager.app;

import java.nio.charset.StandardCharsets;

/** Small, exact-version DEX edits used by the ABRP BYD profile. */
final class AbrpDexUtil {
    private static final String MAIN_APPLICATION = "Lcom/iternio/abrpapp/MainApplication;";
    private static final int ACC_PUBLIC = 0x0001;
    private static final int ACC_FINAL = 0x0010;

    /*
     * Supported ABRP location DEX files are protected by AbrpSourceValidator's exact base.apk
     * SHA-256 before these offsets are ever used.  Assertions below additionally
     * verify every original instruction we replace.
     *
     * Why patch native DEX instead of only the Hermes bundle?
     * - NitroGeolocation can otherwise select Google Fused at runtime.
     * - Mapbox Common can independently select GoogleDeviceLocationProvider.
     * - A native route lock cannot be undone by an ABRP JavaScript/config change.
     */
    private static final int ABRP_717_CLASSES3_LENGTH = 9_239_100;
    private static final int ABRP_718_CLASSES3_LENGTH = 9_249_332;
    private static final int ABRP_717_CLASSES7_LENGTH = 8_811_812;
    private static final int ABRP_718_CLASSES7_LENGTH = 9_019_904;
    // R8 merged all three patched classes into classes2.dex starting in 7.1.12.
    private static final int ABRP_7112_CLASSES2_LENGTH = 9_153_268;
    // 8.0.4 (6166) keeps the same three classes in classes2.dex; classes.dex/classes3.dex hold none of them.
    private static final int ABRP_804_CLASSES2_LENGTH = 8_824_140;
    private static final String STOCK_TTS_DESCRIPTOR = "Landroid/speech/tts/TextToSpeech;";
    // Same UTF-8/UTF-16 length as STOCK_TTS_DESCRIPTOR so the DEX string_data item can
    // be changed in place without rebuilding tables or changing instruction indexes.
    private static final String BYD_TTS_CERENCE_DESCRIPTOR = "Landroid/speech/tts/TextToSpeeci;";

    private static final LocationLayout LOCATION_717 = new LocationLayout(false);
    private static final LocationLayout LOCATION_718 = new LocationLayout(true);
    private static final LocationLayout LOCATION_7112 = new LocationLayout();
    private static final LocationLayout LOCATION_804 = new LocationLayout("8.0.4");

    /** Exact shipped DEX layouts; never search arbitrary bytes for instruction patterns. */
    private static final class LocationLayout {
        final int length, mapboxInsns, androidField, gpsString, locationTag;
        final int routeInsns, platformField, gmsInsns, backgroundInsns;
        final int mapboxMethod, mapboxWords, routeMethod, gmsMethod, backgroundMethod;
        final int mapboxRegisters, typeRegister, providerRegister, gmsWords, backgroundWords, backgroundRegisters;
        final int[] mapboxOriginal, routeOriginal, gmsOriginal;
        // 7.1.x defaults; the 8.0.4 constructor overrides them.  R8 reuses different registers there:
        // the Mapbox tag is v3 (the `this` slot) and the Google availability flag is v0.
        int tagRegister = 0, flagRegister = 1;
        int routeRegisters = 3, routeArgs = 2, gmsRegisters = 3, gmsArgs = 1, mapboxArgs = 6, backgroundArgs = 1;
        String backgroundPrototype = "()V";
        // The background if-ne sits at backgroundInsns + this offset; its two original code units are pinned.
        int backgroundBranchOffset = 36;
        int[] backgroundBranchOriginal = {0x2133, 0x000d};

        LocationLayout(boolean release718) {
            length = release718 ? 10_570_612 : 10_516_744;
            mapboxInsns = release718 ? 0x001abf54 : 0x001aa1b0;
            androidField = release718 ? 0x05a8 : 0x05a2;
            gpsString = release718 ? 0xbe45 : 0xbcff;
            locationTag = release718 ? 0x6384 : 0x62fe;
            routeInsns = release718 ? 0x002d1fe8 : 0x002ccd60;
            platformField = release718 ? 0x7923 : 0x78d0;
            gmsInsns = release718 ? 0x002e2630 : 0x002dd3a8;
            backgroundInsns = release718 ? 0x002ef73c : 0x002ea4b4;
            mapboxMethod = release718 ? 0x1c29 : 0x1c00;
            mapboxWords = release718 ? 132 : 113;
            routeMethod = release718 ? 0x7154 : 0x704e;
            gmsMethod = release718 ? 0x776e : 0x7668;
            backgroundMethod = release718 ? 0x79e2 : 0x78dc;
            mapboxRegisters = 9;
            typeRegister = 5;
            providerRegister = 7;
            gmsWords = 18;
            backgroundWords = 206;
            backgroundRegisters = 7;
            mapboxOriginal = new int[]{0x001a, locationTag, 0x0162,
                    release718 ? 0x05d0 : 0x05ca, 0x106e,
                    release718 ? 0x1b20 : 0x1af8, 0x0001, 0x010a, 0x0928};
            routeOriginal = new int[]{0x0062, release718 ? 0x7aa1 : 0x7a4e,
                    0x0133, 0x0005, 0x0162, platformField, 0x0111,
                    0x0238, 0x0005, 0x0162, platformField - 1, 0x0111,
                    0x0162, platformField, 0x0111};
            gmsOriginal = new int[]{0x0071, release718 ? 0x0c10 : 0x0bf2,
                    0x0000, 0x000c, 0x2154, release718 ? 0x7b81 : 0x7b2e,
                    0x011f, 0x004d, 0x206e, release718 ? 0x0c11 : 0x0bf3,
                    0x0010, 0x000a, 0x0039, 0x0004, 0x1012, 0x000f, 0x0012, 0x000f};
        }

        /** Exact 7.1.12 (6050), after its R8 multi-DEX/re-gister allocation changes. */
        LocationLayout() {
            length = ABRP_7112_CLASSES2_LENGTH;
            mapboxInsns = 0x002d836c;
            androidField = 0x2d63;
            gpsString = 0xaf93;
            locationTag = 0x6050;
            routeInsns = 0x00335b50;
            platformField = 0x3f43;
            gmsInsns = 0x00345cd0;
            backgroundInsns = 0x00352160;
            mapboxMethod = 0x4fe9;
            mapboxWords = 129;
            routeMethod = 0x6caa;
            gmsMethod = 0x7267;
            backgroundMethod = 0x74cc;
            mapboxRegisters = 10;
            typeRegister = 6;
            providerRegister = 8;
            gmsWords = 16;
            backgroundWords = 196;
            backgroundRegisters = 6;
            mapboxOriginal = new int[]{0x001a, locationTag, 0x0162, 0x2d7d,
                    0x106e, 0x4eeb, 0x0001, 0x010a, 0x0928};
            routeOriginal = new int[]{0x0062, 0x40b2, 0x0133, 0x0005, 0x0162,
                    platformField, 0x0111, 0x0238, 0x0005, 0x0162,
                    platformField - 1, 0x0111, 0x0162, platformField, 0x0111};
            gmsOriginal = new int[]{0x0071, 0x38da, 0x0000, 0x000c, 0x2154, 0x4141,
                    0x206e, 0x38db, 0x0010, 0x000a, 0x0039, 0x0004,
                    0x1012, 0x000f, 0x0012, 0x000f};
        }

        /** Exact 8.0.4 (6166): same three classes, all in the 8,824,140-byte classes2.dex. */
        LocationLayout(String version) {
            if (!"8.0.4".equals(version)) throw new IllegalArgumentException("Unknown ABRP location layout");
            length = ABRP_804_CLASSES2_LENGTH;
            mapboxInsns = 0x0031bd7c;
            androidField = 0x16e7;
            gpsString = 0xab2e;
            locationTag = 0x57c0;
            routeInsns = 0x003795f4;
            platformField = 0x28ed;
            gmsInsns = 0x0038bd8c;
            backgroundInsns = 0x0039af08;
            mapboxMethod = 0x357d;
            mapboxWords = 123;
            routeMethod = 0x52f1;
            gmsMethod = 0x59ee;
            backgroundMethod = 0x5d1d;
            mapboxRegisters = 9;
            typeRegister = 5;
            providerRegister = 7;
            gmsWords = 16;
            backgroundWords = 221;
            backgroundRegisters = 15;
            tagRegister = 3;
            flagRegister = 0;
            gmsRegisters = 2;
            backgroundArgs = 2;
            backgroundPrototype = "(Ljava/lang/Long;)V";
            backgroundBranchOffset = 188;
            backgroundBranchOriginal = new int[]{0x3033, 0x000e}; // if-ne v0,v3,+0xe
            mapboxOriginal = new int[]{0x001a | (tagRegister << 8), locationTag, 0x0062, 0x1701,
                    0x106e, 0x347f, 0x0000, 0x000a, 0x0928};
            routeOriginal = new int[]{0x0062, 0x2ab0, 0x0133, 0x0005, 0x0162,
                    platformField, 0x0111, 0x0238, 0x0005, 0x0162,
                    platformField - 1, 0x0111, 0x0162, platformField, 0x0111};
            gmsOriginal = new int[]{0x0071, 0x1689, 0x0000, 0x000c, 0x1154, 0x2b5d,
                    0x206e, 0x168a, 0x0010, 0x010a, 0x0139, 0x0004,
                    0x1112, 0x010f, 0x0112, 0x010f};
        }

        int backgroundBranch() { return backgroundInsns + backgroundBranchOffset; }
    }

    private AbrpDexUtil() {}

    static byte[] makeMainApplicationSubclassable(byte[] input) throws Exception {
        requireMainDex(input);
        byte[] out = input.clone();
        int stringIdsSize = i32(out, 56);
        int stringIdsOff = i32(out, 60);
        int typeIdsSize = i32(out, 64);
        int typeIdsOff = i32(out, 68);
        int classDefsSize = i32(out, 96);
        int classDefsOff = i32(out, 100);
        bounds(out, stringIdsOff, stringIdsSize * 4L, "string_ids");
        bounds(out, typeIdsOff, typeIdsSize * 4L, "type_ids");
        bounds(out, classDefsOff, classDefsSize * 32L, "class_defs");

        int stringIndex = -1;
        for (int i = 0; i < stringIdsSize; i++) {
            int dataOff = i32(out, stringIdsOff + i * 4);
            if (MAIN_APPLICATION.equals(readDexString(out, dataOff))) {
                stringIndex = i;
                break;
            }
        }
        if (stringIndex < 0) throw new IllegalArgumentException("ABRP MainApplication descriptor not found in application DEX");

        int typeIndex = -1;
        for (int i = 0; i < typeIdsSize; i++) {
            if (i32(out, typeIdsOff + i * 4) == stringIndex) {
                typeIndex = i;
                break;
            }
        }
        if (typeIndex < 0) throw new IllegalArgumentException("ABRP MainApplication type_id not found");

        int matches = 0;
        for (int i = 0; i < classDefsSize; i++) {
            int def = classDefsOff + i * 32;
            if (i32(out, def) != typeIndex) continue;
            int access = i32(out, def + 4);
            if ((access & ACC_PUBLIC) == 0 || (access & ACC_FINAL) == 0) {
                throw new IllegalArgumentException("Unexpected ABRP MainApplication access flags 0x"
                        + Integer.toHexString(access));
            }
            put32(out, def + 4, access & ~ACC_FINAL);
            matches++;
        }
        if (matches != 1) {
            throw new IllegalArgumentException("Expected one ABRP MainApplication class_def, found " + matches);
        }
        out = DexUtil.repair(out);
        verifyMainApplicationSubclassable(out);
        return out;
    }

    /**
     * Permanently routes supported ABRP foreground and background location stacks away from
     * Google Play Services on the BYD build.
     *
     * NitroGeolocation:
     *   - isGooglePlayServicesAvailable() => false
     *   - selectAndroidProviderRoute(...) => PLATFORM
     *   PLATFORM uses Android LocationManager and its gps/network/passive provider
     *   order; it does not use com.google.android.gms FusedLocationProviderClient.
     *
     * Mapbox Common:
     *   - force DeviceLocationProviderType.ANDROID
     *   - force provider name "gps"
     *   - skip GoogleDeviceLocationProvider availability probing entirely
     */
    static byte[] forceAndroidLocationManager(byte[] input) throws Exception {
        LocationLayout layout = locationLayout(input);
        requireLocationMethods(input, layout);
        byte[] out = input.clone();

        // Mapbox original prologue:
        // const-string v0,"LocationService"
        // sget-object v1, GoogleDeviceLocationProvider.Companion
        // invoke-virtual {v1}, isAvailable()
        // move-result v1
        // goto ...
        //
        // Keep the tag, but replace the Google probe with:
        // sget-object v5, DeviceLocationProviderType.ANDROID
        // const-string v7, "gps"
        // const/4 <flag>, 0   (v1 on 7.1.x, v0 on 8.0.4)
        // nop
        // goto ...
        requireWords(out, layout.mapboxInsns, layout.mapboxOriginal);
        putWord(out, layout.mapboxInsns + 4, 0x0062 | (layout.typeRegister << 8));
        putWord(out, layout.mapboxInsns + 6, layout.androidField);
        putWord(out, layout.mapboxInsns + 8, 0x001a | (layout.providerRegister << 8));
        putWord(out, layout.mapboxInsns + 10, layout.gpsString);
        putWord(out, layout.mapboxInsns + 12, 0x0012 | (layout.flagRegister << 8)); // const/4 flag, #0
        putWord(out, layout.mapboxInsns + 14, 0x0000); // nop
        // +16 remains original goto +9 (0x0928)

        // Nitro route selection originally chooses PLATFORM or FUSED depending on
        // requested LocationProvider and Google availability. Return PLATFORM always.
        requireWords(out, layout.routeInsns, layout.routeOriginal);
        putWord(out, layout.routeInsns, 0x0062); // sget-object v0, PLATFORM
        putWord(out, layout.routeInsns + 2, layout.platformField);
        putWord(out, layout.routeInsns + 4, 0x0011); // return-object v0
        fillWords(out, layout.routeInsns + 6, 12, 0x0000);

        // Avoid even probing Google Play Services from NitroGeolocation.  This is
        // intentionally hard false on the BYD profile; currentProviderRoute is also
        // hard PLATFORM above, so no FusedLocationProviderClient is created/used.
        requireWords(out, layout.gmsInsns, layout.gmsOriginal);
        putWord(out, layout.gmsInsns, 0x0012);     // const/4 v0, #0
        putWord(out, layout.gmsInsns + 2, 0x000f); // return v0
        fillWords(out, layout.gmsInsns + 4, layout.gmsWords - 2, 0x0000);

        // Background/navigation has a separate provider selector from the foreground
        // Nitro route above.  Original startNativeLocationUpdates() does:
        //   sget-object v2, AndroidBackgroundProvider.ANDROID_PLATFORM
        //   if-ne v1, v2, :fused_path
        //   ... startPlatformLocationUpdates() ...
        // NOP the two-code-unit if-ne so PLATFORM is used even if ABRP persisted or
        // requests AUTO/PLAYSERVICES. This also prevents its background location path
        // from creating FusedLocationProviderClient / Google PendingIntent updates.
        requireWords(out, layout.backgroundBranch(), layout.backgroundBranchOriginal);
        putWord(out, layout.backgroundBranch(), 0x0000);
        putWord(out, layout.backgroundBranch() + 2, 0x0000);

        out = DexUtil.repair(out);
        verifyAndroidLocationManagerForced(out);
        return out;
    }


    /**
     * Redirect every ABRP RN-TTS reference to android.speech.tts.TextToSpeech in
     * the profile's TTS DEX to the API-compatible Cerence facade in the runtime hook DEX.
     * The replacement descriptors are deliberately the same length and remain in
     * the original string-table sort window, so method/type indexes stay stable.
     */
    static byte[] redirectTextToSpeechToByd(byte[] input) throws Exception {
        requireTtsDex(input);
        byte[] out = replaceDexStringSameLength(input, STOCK_TTS_DESCRIPTOR, BYD_TTS_CERENCE_DESCRIPTOR, true);
        out = DexUtil.repair(out);
        verifyTextToSpeechRedirect(out);
        return out;
    }

    static void verifyTextToSpeechRedirect(byte[] dex) {
        requireTtsDex(dex);
        int oldCount = countDexString(dex, STOCK_TTS_DESCRIPTOR);
        int cerenceCount = countDexString(dex, BYD_TTS_CERENCE_DESCRIPTOR);
        if (oldCount != 0 || cerenceCount != 1) {
            throw new IllegalArgumentException("ABRP TTS redirect verification failed; stock="
                    + oldCount + " Cerence=" + cerenceCount);
        }
        verifyDexStringSortWindow(dex, BYD_TTS_CERENCE_DESCRIPTOR);
    }

    static void verifyTextToSpeechStock(byte[] dex) {
        requireTtsDex(dex);
        int oldCount = countDexString(dex, STOCK_TTS_DESCRIPTOR);
        int cerenceCount = countDexString(dex, BYD_TTS_CERENCE_DESCRIPTOR);
        if (oldCount != 1 || cerenceCount != 0) {
            throw new IllegalArgumentException("ABRP stock TTS verification failed; stock="
                    + oldCount + " Cerence=" + cerenceCount);
        }
    }

    private static byte[] replaceDexStringSameLength(byte[] input, String oldValue, String newValue, boolean exactlyOne) {
        if (oldValue.length() != newValue.length()
                || oldValue.getBytes(StandardCharsets.UTF_8).length != newValue.getBytes(StandardCharsets.UTF_8).length) {
            throw new IllegalArgumentException("DEX in-place string replacement requires equal-length ASCII strings");
        }
        byte[] out = input.clone();
        int size = i32(out, 56);
        int off = i32(out, 60);
        bounds(out, off, size * 4L, "string_ids");
        int matches = 0;
        byte[] replacement = newValue.getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i < size; i++) {
            int dataOff = i32(out, off + i * 4);
            int[] u = readUleb128(out, dataOff);
            int textOff = u[1];
            String value = readDexString(out, dataOff);
            if (!oldValue.equals(value)) continue;
            System.arraycopy(replacement, 0, out, textOff, replacement.length);
            matches++;
        }
        if (exactlyOne && matches != 1)
            throw new IllegalArgumentException("Expected one DEX string " + oldValue + ", found " + matches);
        return out;
    }

    private static void verifyDexStringSortWindow(byte[] dex, String value) {
        int size = i32(dex, 56);
        int off = i32(dex, 60);
        int index = -1;
        for (int i = 0; i < size; i++) {
            int dataOff = i32(dex, off + i * 4);
            if (value.equals(readDexString(dex, dataOff))) { index = i; break; }
        }
        if (index <= 0 || index >= size - 1) {
            throw new IllegalArgumentException("ABRP TTS descriptor is not in a valid DEX sort window");
        }
        String before = readDexString(dex, i32(dex, off + (index - 1) * 4));
        String after = readDexString(dex, i32(dex, off + (index + 1) * 4));
        if (before.compareTo(value) >= 0 || value.compareTo(after) >= 0) {
            throw new IllegalArgumentException("ABRP TTS descriptor would break DEX string ordering: "
                    + before + " < " + value + " < " + after);
        }
    }

    private static int countDexString(byte[] dex, String value) {
        int size = i32(dex, 56);
        int off = i32(dex, 60);
        bounds(dex, off, size * 4L, "string_ids");
        int matches = 0;
        for (int i = 0; i < size; i++) {
            int dataOff = i32(dex, off + i * 4);
            if (value.equals(readDexString(dex, dataOff))) matches++;
        }
        return matches;
    }

    static void verifyAndroidLocationManagerForced(byte[] dex) {
        LocationLayout layout = locationLayout(dex);
        requireLocationMethods(dex, layout);

        requireWords(dex, layout.mapboxInsns,
                0x001a | (layout.tagRegister << 8), layout.locationTag,
                0x0062 | (layout.typeRegister << 8), layout.androidField,
                0x001a | (layout.providerRegister << 8), layout.gpsString,
                0x0012 | (layout.flagRegister << 8), 0x0000, 0x0928);

        requireWords(dex, layout.routeInsns,
                0x0062, layout.platformField, 0x0011,
                0x0000, 0x0000, 0x0000, 0x0000, 0x0000, 0x0000, 0x0000,
                0x0000, 0x0000, 0x0000, 0x0000, 0x0000);

        int[] gmsPatched = new int[layout.gmsWords];
        gmsPatched[0] = 0x0012;
        gmsPatched[1] = 0x000f;
        requireWords(dex, layout.gmsInsns, gmsPatched);

        requireWords(dex, layout.backgroundBranch(), 0x0000, 0x0000);
    }

    static void verifyMainApplicationSubclassable(byte[] dex) {
        requireMainDex(dex);
        int stringIdsSize = i32(dex, 56);
        int stringIdsOff = i32(dex, 60);
        int typeIdsSize = i32(dex, 64);
        int typeIdsOff = i32(dex, 68);
        int classDefsSize = i32(dex, 96);
        int classDefsOff = i32(dex, 100);
        int stringIndex = -1;
        for (int i = 0; i < stringIdsSize; i++) {
            int dataOff = i32(dex, stringIdsOff + i * 4);
            if (MAIN_APPLICATION.equals(readDexString(dex, dataOff))) {
                stringIndex = i;
                break;
            }
        }
        if (stringIndex < 0) throw new IllegalArgumentException("Patched ABRP MainApplication descriptor missing");
        int typeIndex = -1;
        for (int i = 0; i < typeIdsSize; i++) {
            if (i32(dex, typeIdsOff + i * 4) == stringIndex) { typeIndex = i; break; }
        }
        int matches = 0;
        for (int i = 0; i < classDefsSize; i++) {
            int def = classDefsOff + i * 32;
            if (i32(dex, def) == typeIndex) {
                int access = i32(dex, def + 4);
                if ((access & ACC_PUBLIC) == 0 || (access & ACC_FINAL) != 0) {
                    throw new IllegalArgumentException("Patched ABRP MainApplication still has invalid access flags 0x"
                            + Integer.toHexString(access));
                }
                matches++;
            }
        }
        if (matches != 1) throw new IllegalArgumentException("Patched ABRP MainApplication verification found " + matches + " definitions");
    }

    private static void requireMainDex(byte[] dex) {
        requireDex(dex);
        if (dex.length != ABRP_717_CLASSES3_LENGTH && dex.length != ABRP_718_CLASSES3_LENGTH
                && dex.length != ABRP_7112_CLASSES2_LENGTH && dex.length != ABRP_804_CLASSES2_LENGTH) {
            throw new IllegalArgumentException("Unsupported ABRP application DEX; expected 7.1.7, 7.1.8, 7.1.12 or 8.0.4");
        }
    }

    private static void requireTtsDex(byte[] dex) {
        requireDex(dex);
        if (dex.length != ABRP_717_CLASSES7_LENGTH && dex.length != ABRP_718_CLASSES7_LENGTH
                && dex.length != ABRP_7112_CLASSES2_LENGTH && dex.length != ABRP_804_CLASSES2_LENGTH) {
            throw new IllegalArgumentException("Unsupported ABRP TTS DEX; expected 7.1.7, 7.1.8, 7.1.12 or 8.0.4");
        }
    }

    private static LocationLayout locationLayout(byte[] dex) {
        requireDex(dex);
        if (dex.length == LOCATION_717.length) return LOCATION_717;
        if (dex.length == LOCATION_718.length) return LOCATION_718;
        if (dex.length == LOCATION_7112.length) return LOCATION_7112;
        if (dex.length == LOCATION_804.length) return LOCATION_804;
        throw new IllegalArgumentException("Unsupported ABRP location DEX; expected 7.1.7, 7.1.8, 7.1.12 or 8.0.4");
    }

    private static void requireDex(byte[] dex) {
        if (dex == null || dex.length < 112
                || dex[0] != 'd' || dex[1] != 'e' || dex[2] != 'x' || dex[3] != '\n'
                || i32(dex, 32) != dex.length || i32(dex, 36) != 112
                || i32(dex, 40) != 0x12345678) {
            throw new IllegalArgumentException("Invalid ABRP DEX header");
        }
    }

    private static void requireLocationMethods(byte[] dex, LocationLayout layout) {
        requireMethodAnchor(dex, layout.mapboxMethod,
                "Lcom/mapbox/common/location/LocationServiceImpl;", "getDeviceLocationProvider",
                "(Landroid/content/Context;Lcom/mapbox/common/location/DeviceLocationProviderType;"
                        + "Lcom/mapbox/common/location/LocationProviderRequest;Ljava/lang/String;Landroid/os/Looper;)"
                        + "Lcom/mapbox/bindgen/Expected;",
                layout.mapboxInsns, layout.mapboxWords, layout.mapboxRegisters, layout.mapboxArgs);
        requireMethodAnchor(dex, layout.routeMethod,
                "Lcom/margelo/nitro/nitrogeolocation/AndroidProviderRouteKt;", "selectAndroidProviderRoute",
                "(Lcom/margelo/nitro/nitrogeolocation/LocationProvider;Z)"
                        + "Lcom/margelo/nitro/nitrogeolocation/AndroidProviderRoute;",
                layout.routeInsns, 15, layout.routeRegisters, layout.routeArgs);
        requireMethodAnchor(dex, layout.gmsMethod,
                "Lcom/margelo/nitro/nitrogeolocation/NitroGeolocation;", "isGooglePlayServicesAvailable",
                "()Z", layout.gmsInsns, layout.gmsWords, layout.gmsRegisters, layout.gmsArgs);
        requireMethodAnchor(dex, layout.backgroundMethod,
                "Lcom/margelo/nitro/nitrogeolocation/background/NitroBackgroundLocationController;",
                "startNativeLocationUpdates", layout.backgroundPrototype, layout.backgroundInsns,
                layout.backgroundWords, layout.backgroundRegisters, layout.backgroundArgs);
        requireFieldAnchor(dex, layout.androidField,
                "Lcom/mapbox/common/location/DeviceLocationProviderType;", "ANDROID");
        requireFieldAnchor(dex, layout.platformField,
                "Lcom/margelo/nitro/nitrogeolocation/AndroidProviderRoute;", "PLATFORM");
        if (!"gps".equals(dexStringAt(dex, layout.gpsString))
                || !"LocationService".equals(dexStringAt(dex, layout.locationTag))) {
            throw new IllegalArgumentException("Unexpected ABRP native location string indexes");
        }
    }

    /** Match table identity and class_data code ownership before trusting a fixed instruction offset. */
    private static void requireMethodAnchor(byte[] dex, int index, String owner, String name,
                                            String prototype, int insns, int words, int registers, int args) {
        int id = tableItem(dex, 88, 92, index, 8, "method_ids");
        int ownerIndex = u16(dex, id);
        if (!owner.equals(dexTypeAt(dex, ownerIndex))
                || !name.equals(dexStringAt(dex, i32(dex, id + 4)))
                || !prototype.equals(dexPrototypeAt(dex, u16(dex, id + 2)))) {
            throw new IllegalArgumentException("Unexpected ABRP native method identity at 0x" + Integer.toHexString(index));
        }
        int defs = i32(dex, 96), off = i32(dex, 100);
        bounds(dex, off, defs * 32L, "class_defs");
        for (int i = 0; i < defs; i++) {
            int def = off + i * 32;
            if (i32(dex, def) != ownerIndex) continue;
            int[] sizes = new int[4];
            int p = i32(dex, def + 24);
            if (p <= 0) break;
            for (int k = 0; k < 4; k++) {
                int[] u = readUleb128(dex, p); sizes[k] = u[0]; p = u[1];
                bounds(dex, p, sizes[k], "class_data count");
            }
            for (long k = 0; k < (long) sizes[0] + sizes[1]; k++) {
                p = readUleb128(dex, p)[1]; p = readUleb128(dex, p)[1];
            }
            for (int kind = 2; kind < 4; kind++) {
                int method = 0;
                for (int k = 0; k < sizes[kind]; k++) {
                    int[] diff = readUleb128(dex, p);
                    method += diff[0]; p = readUleb128(dex, diff[1])[1]; // access_flags
                    int[] code = readUleb128(dex, p); p = code[1];
                    if (method != index) continue;
                    bounds(dex, code[0], 16L + words * 2L, "native code_item");
                    if (code[0] != insns - 16 || i32(dex, code[0] + 12) != words
                            || u16(dex, code[0]) != registers || u16(dex, code[0] + 2) != args) {
                        throw new IllegalArgumentException("Unexpected ABRP native code_item for " + name);
                    }
                    return;
                }
            }
            break;
        }
        throw new IllegalArgumentException("ABRP native method code ownership not found: " + name);
    }

    private static void requireFieldAnchor(byte[] dex, int index, String owner, String name) {
        int id = tableItem(dex, 80, 84, index, 8, "field_ids");
        if (!owner.equals(dexTypeAt(dex, u16(dex, id)))
                || !owner.equals(dexTypeAt(dex, u16(dex, id + 2)))
                || !name.equals(dexStringAt(dex, i32(dex, id + 4)))) {
            throw new IllegalArgumentException("Unexpected ABRP native field identity: " + name);
        }
    }

    private static String dexPrototypeAt(byte[] dex, int index) {
        int proto = tableItem(dex, 72, 76, index, 12, "proto_ids");
        StringBuilder descriptor = new StringBuilder("(");
        int parameters = i32(dex, proto + 8);
        if (parameters != 0) {
            int count = i32(dex, parameters);
            bounds(dex, parameters + 4, count * 2L, "type_list");
            for (int i = 0; i < count; i++) descriptor.append(dexTypeAt(dex, u16(dex, parameters + 4 + i * 2)));
        }
        return descriptor.append(')').append(dexTypeAt(dex, i32(dex, proto + 4))).toString();
    }

    private static String dexTypeAt(byte[] dex, int index) {
        return dexStringAt(dex, i32(dex, tableItem(dex, 64, 68, index, 4, "type_ids")));
    }

    private static String dexStringAt(byte[] dex, int index) {
        return readDexString(dex, i32(dex, tableItem(dex, 56, 60, index, 4, "string_ids")));
    }

    private static int tableItem(byte[] dex, int sizeOffset, int tableOffset, int index, int width, String name) {
        int size = i32(dex, sizeOffset), off = i32(dex, tableOffset);
        bounds(dex, off, size * (long) width, name);
        if (index < 0 || index >= size) throw new IllegalArgumentException("Invalid DEX " + name + " index");
        return off + index * width;
    }

    private static void requireWords(byte[] b, int off, int... words) {
        bounds(b, off, words.length * 2L, "DEX instruction assertion");
        for (int i = 0; i < words.length; i++) {
            int actual = u16(b, off + i * 2);
            int expected = words[i] & 0xffff;
            if (actual != expected) {
                throw new IllegalArgumentException("Unexpected ABRP location DEX instruction at 0x"
                        + Integer.toHexString(off + i * 2) + ": expected 0x"
                        + Integer.toHexString(expected) + " found 0x" + Integer.toHexString(actual));
            }
        }
    }

    private static void fillWords(byte[] b, int off, int count, int word) {
        for (int i = 0; i < count; i++) putWord(b, off + i * 2, word);
    }

    private static void putWord(byte[] b, int off, int word) {
        bounds(b, off, 2, "DEX instruction write");
        b[off] = (byte) word;
        b[off + 1] = (byte) (word >>> 8);
    }

    private static int u16(byte[] b, int off) {
        bounds(b, off, 2, "DEX u16");
        return (b[off] & 0xff) | ((b[off + 1] & 0xff) << 8);
    }

    private static String readDexString(byte[] b, int off) {
        if (off < 0 || off >= b.length) return null;
        int[] u = readUleb128(b, off);
        int p = u[1];
        int end = p;
        while (end < b.length && b[end] != 0) end++;
        if (end >= b.length) return null;
        return new String(b, p, end - p, StandardCharsets.UTF_8);
    }

    private static int[] readUleb128(byte[] b, int off) {
        int result = 0;
        int shift = 0;
        int p = off;
        while (p < b.length && shift <= 28) {
            int v = b[p++] & 0xff;
            result |= (v & 0x7f) << shift;
            if ((v & 0x80) == 0) return new int[]{result, p};
            shift += 7;
        }
        throw new IllegalArgumentException("Malformed DEX uleb128");
    }

    private static void bounds(byte[] b, int off, long len, String name) {
        if (off < 0 || len < 0 || off + len > b.length) {
            throw new IllegalArgumentException("Malformed DEX " + name);
        }
    }

    private static int i32(byte[] b, int o) {
        if (o < 0 || o + 4 > b.length) throw new IllegalArgumentException("Malformed DEX offset");
        return (b[o] & 0xff) | ((b[o + 1] & 0xff) << 8) | ((b[o + 2] & 0xff) << 16) | (b[o + 3] << 24);
    }

    private static void put32(byte[] b, int o, int v) {
        b[o] = (byte) v;
        b[o + 1] = (byte) (v >>> 8);
        b[o + 2] = (byte) (v >>> 16);
        b[o + 3] = (byte) (v >>> 24);
    }
}
