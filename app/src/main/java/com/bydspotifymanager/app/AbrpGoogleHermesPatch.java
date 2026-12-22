package com.bydspotifymanager.app;

import java.security.MessageDigest;

/** Optional, exact-profile ABRP JavaScript gates for a vehicle without Google Play Services. */
final class AbrpGoogleHermesPatch {
    /* These edits compose after the existing, SHA-256-pinned 7.1.12 / 8.0.4 layout/TTS patch.
     * Verification reverses only the declared edits and rechecks that complete pin.
     * In particular, a repaired HBC footer alone never authenticates changed bytecode.
     */
    private static final Edit[] PLAY_SERVICES_7112 = {
            // #12147 isGoogleSignInAvailable: synchronous false, with no native bridge call.
            edit("Google sign-in availability", 0x00a25919,
                    "3402003b040202", "96007600100000"),
            // #15873, the result combiner for selectIsAndroidAutomotiveWithoutPlayServices.
            // Its only consumers are Premium/AccountScreen; use their existing no-Play UI.
            // This changes neither server account entitlements nor the global platform type.
            edit("Play purchase/restore UI gate", 0x00a6942a,
                    "3401003b010100", "95007600100000"),
            // #1116: exports startHeadlessTokenUpdate before this point (already a no-op).
            // Skip only the background FCM handler setup, leaving module exports intact.
            edit("FCM background-handler registration", 0x007dd374,
                    "45030202e29d", "930076009300"),
            // #54618 React effect: retain Expo notification handling and response listener;
            // jump over FCM getMessaging/onMessage/getInitialNotification to its cleanup.
            edit("FCM foreground-listener registration", 0x00ebb379,
                    "3b030201", "ae4d9300"),
            // #62969 cleanup: no FCM unsubscribe was registered; retain Expo subscription.remove().
            edit("FCM foreground-listener cleanup", 0x00fd1726,
                    "3b02010193006c020200", "93009300930093009300"),
            // #59121 generator initial state: target +0xf2 instead of +0x105. The stock
            // terminal block sets state=3 and returns {value:undefined, done:true}.
            // Its untouched spawnAsync wrapper therefore still resolves a Promise.
            edit("FCM token effect completion", 0x00f706f5,
                    "d4c10000000c0d", "d4ae0000000c0d"),
            // #58340 subscriptions generator, after rejectWithValue/environment setup:
            // jump to its existing rejection completion at +0x1c4 before initConnection.
            // Redux receives a genuine rejected thunk rather than invented subscriptions.
            edit("Play subscriptions initialization", 0x00f4e0a8,
                    "b0380c080c0000", "af8fffffff9300"),
            // Expo Camera #6287 static capability and #38184 getSupportedFeatures:
            // advertise the Play-delivered scanner as unavailable. CameraView and its
            // bundled barcode detector remain intact; launchScanner's stock guard wins.
            edit("Play scanner static capability", 0x0099d06f,
                    "45060605fef6", "960696069606"),
            edit("Play scanner feature capability", 0x00d0bb02,
                    "45020201fef6", "960296029602")
    };

    private static final Edit[] ANALYTICS_7112 = {
            // #16345/#16346/#16347: stop screen/event/property forwarding to Firebase.
            // Prefixes cover whole original instructions; unreachable filler stays valid HBC.
            edit("Firebase screen forwarding", 0x00a6f961,
                    "3401003b020102", "93007600100000"),
            edit("Firebase event forwarding", 0x00a6f9c2,
                    "3401003b020102", "93007600100000"),
            edit("Firebase user-property forwarding", 0x00a6fa0b,
                    "34010093009308", "93007600100000"),
            // #16348 internalUpdateAnalytics: do not create Analytics, re-enable collection,
            // or set a Firebase user ID. ABRP's other analytics providers are independent.
            edit("Firebase runtime enable and user ID", 0x00a6faea,
                    "340100890601", "930076009300")
    };

    /* ABRP 8.0.4 / Hermes v99. Same intent as the 7.1.12 tables above; offsets, jump
     * encodings and function ids were re-derived for the 8.0.4 bundle (see tests/abrp/HERMES804.md).
     */
    private static final Edit[] PLAY_SERVICES_804 = {
            // #13250 isGoogleSignInAvailable: synchronous false, no native bridge call.
            edit("Google sign-in availability", 0x00c7de93,
                    "3402003b040202", "96007600100000"),
            // #25399 combiner of selectIsAndroidAutomotiveWithoutPlayServices (Premium,
            // AccountScreen and, new in 8.0.4, redeemPromo use the no-Play path).
            edit("Play purchase/restore UI gate", 0x00d5fd4d,
                    "3401003b010100", "95007600100000"),
            // #1189 +0x51: skip only the background FCM handler setup.
            edit("FCM background-handler registration", 0x009e078c,
                    "45030202d392", "930076009300"),
            // #62647 +0x3c: keep Expo notification handling, jump over FCM onMessage setup
            // to the cleanup closure creation (+0x89).
            edit("FCM foreground-listener registration", 0x011f15de,
                    "3b030201", "af4d9300"),
            // #72119 cleanup: no FCM unsubscribe was registered; keep Expo subscription.remove().
            edit("FCM foreground-listener cleanup", 0x01333175,
                    "3b02010193006c020200", "93009300930093009300"),
            // #67745 generator initial state: target +0xfb (stock terminal block, state=3,
            // {value:undefined, done:true}) instead of +0x192.
            edit("FCM token effect completion", 0x012bd4df,
                    "d54e0100000c0d", "d5b70000000c0d"),
            // #66495 subscriptions generator, after rejectWithValue/environment setup:
            // JmpLong to its existing rejection completion at +0x20e before initConnection.
            edit("Play subscriptions initialization", 0x01285c89,
                    "b13c0e090e0000", "b09fffffff930e"),
            // Expo Camera #7112 static capability and #44933 getSupportedFeatures:
            // isModernBarcodeScannerAvailable false; launchScanner's stock guard wins.
            edit("Play scanner static capability", 0x00be979b,
                    "4507070550f4", "960796079607"),
            edit("Play scanner feature capability", 0x010094b8,
                    "4502020150f4", "960296029602")
    };

    private static final Edit[] ANALYTICS_804 = {
            // #27097-#27100: screen/event/property forwarding and runtime enable/user ID.
            edit("Firebase screen forwarding", 0x00d761c8,
                    "3401003b020102", "93007600100000"),
            edit("Firebase event forwarding", 0x00d76228,
                    "3401003b020102", "93007600100000"),
            edit("Firebase user-property forwarding", 0x00d76270,
                    "34010093009308", "93007600100000"),
            edit("Firebase runtime enable and user ID", 0x00d7634e,
                    "340100890601", "930076009300")
    };

    private AbrpGoogleHermesPatch() {}

    static boolean supports(AbrpVersionProfile profile) {
        return profile == AbrpVersionProfile.VERSION_7112 || profile == AbrpVersionProfile.VERSION_804;
    }

    private static boolean is804(AbrpVersionProfile profile) {
        return profile == AbrpVersionProfile.VERSION_804;
    }

    static byte[] patch(byte[] input, AbrpVersionProfile profile,
                        boolean automaticAppearance, boolean nativeTts,
                        boolean disableGooglePlayServices, boolean disableGoogleAnalytics) throws Exception {
        requireSupported(profile, disableGooglePlayServices, disableGoogleAnalytics);
        AbrpPatchUtil.verifyPatchedHermes(input, automaticAppearance, nativeTts);
        if (!disableGooglePlayServices && !disableGoogleAnalytics) return input;
        byte[] output = input.clone();
        apply(output, is804(profile) ? PLAY_SERVICES_804 : PLAY_SERVICES_7112, disableGooglePlayServices);
        apply(output, is804(profile) ? ANALYTICS_804 : ANALYTICS_7112, disableGoogleAnalytics);
        repairFooter(output);
        normalizeAndVerify(output, profile, automaticAppearance, nativeTts,
                disableGooglePlayServices, disableGoogleAnalytics);
        return output;
    }

    /** Verify this overlay and return a copy accepted by the original Hermes verifier. */
    static byte[] normalizeAndVerify(byte[] input, AbrpVersionProfile profile,
                                    boolean automaticAppearance, boolean nativeTts,
                                    boolean disableGooglePlayServices, boolean disableGoogleAnalytics)
            throws Exception {
        requireSupported(profile, disableGooglePlayServices, disableGoogleAnalytics);
        if (!disableGooglePlayServices && !disableGoogleAnalytics) {
            AbrpPatchUtil.verifyPatchedHermes(input, automaticAppearance, nativeTts);
            return input;
        }
        int length = is804(profile) ? AbrpHermes804.LENGTH : AbrpHermes7112.LENGTH;
        if (input == null || input.length != length) {
            throw new IllegalArgumentException("Unexpected ABRP 7.1.12 / 8.0.4 Google-options Hermes length");
        }
        verifyFooter(input);
        byte[] normalized = input.clone();
        restore(normalized, is804(profile) ? PLAY_SERVICES_804 : PLAY_SERVICES_7112, disableGooglePlayServices);
        restore(normalized, is804(profile) ? ANALYTICS_804 : ANALYTICS_7112, disableGoogleAnalytics);
        repairFooter(normalized);
        AbrpPatchUtil.verifyPatchedHermes(normalized, automaticAppearance, nativeTts);
        return normalized;
    }

    private static void requireSupported(AbrpVersionProfile profile, boolean playServices, boolean analytics) {
        if ((playServices || analytics) && !supports(profile)) {
            throw new IllegalArgumentException(
                    "Les options Google nécessitent l'original ABRP 7.1.12 / 6050 ou 8.0.4 / 6166 pris en charge.");
        }
    }

    private static void apply(byte[] data, Edit[] edits, boolean enabled) {
        for (Edit edit : edits) {
            edit.require(data, edit.before);
            if (enabled) System.arraycopy(edit.after, 0, data, edit.offset, edit.after.length);
        }
    }

    private static void restore(byte[] data, Edit[] edits, boolean enabled) {
        for (Edit edit : edits) {
            edit.require(data, enabled ? edit.after : edit.before);
            if (enabled) System.arraycopy(edit.before, 0, data, edit.offset, edit.before.length);
        }
    }

    private static void verifyFooter(byte[] data) throws Exception {
        byte[] expected = footer(data);
        for (int i = 0; i < expected.length; i++) {
            if (data[data.length - 20 + i] != expected[i]) {
                throw new IllegalArgumentException("ABRP Google-options Hermes checksum mismatch");
            }
        }
    }

    private static byte[] footer(byte[] data) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-1");
        digest.update(data, 0, data.length - 20);
        return digest.digest();
    }

    private static void repairFooter(byte[] data) throws Exception {
        byte[] digest = footer(data);
        System.arraycopy(digest, 0, data, data.length - 20, digest.length);
    }

    private static Edit edit(String name, int offset, String before, String after) {
        return new Edit(name, offset, hex(before), hex(after));
    }

    private static byte[] hex(String value) {
        byte[] output = new byte[value.length() / 2];
        for (int i = 0; i < output.length; i++) {
            output[i] = (byte) Integer.parseInt(value.substring(i * 2, i * 2 + 2), 16);
        }
        return output;
    }

    private static final class Edit {
        final String name;
        final int offset;
        final byte[] before, after;

        Edit(String name, int offset, byte[] before, byte[] after) {
            if (before.length != after.length) throw new IllegalArgumentException("Invalid Google Hermes edit");
            this.name = name;
            this.offset = offset;
            this.before = before;
            this.after = after;
        }

        void require(byte[] data, byte[] expected) {
            if (offset < 0 || offset + expected.length > data.length - 20) {
                throw new IllegalArgumentException("ABRP Google Hermes edit out of bounds: " + name);
            }
            for (int i = 0; i < expected.length; i++) {
                if (data[offset + i] != expected[i]) {
                    throw new IllegalArgumentException("ABRP Google Hermes profile mismatch: " + name);
                }
            }
        }
    }
}
