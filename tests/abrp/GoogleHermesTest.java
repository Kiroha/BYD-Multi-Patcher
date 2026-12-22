package com.bydspotifymanager.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.zip.ZipFile;

/** Exact original-artifact checks; APKs/Hermes files remain local and are not distributed. */
public final class GoogleHermesTest {
    // Independently prepared from reviewed original HASM and legacy expected bundles.
    // Rows: legacy automatic/TTS bits; columns: disable-GMS bit 1 / Analytics bit 2.
    private static final String[][] SHA256_7112 = {
            {"08bab8e574ef8c0684f9f943d5708fbacbea5be863554ee81a09f3dcfa6536b0",
                    "6fc61206c2dea0e21be848ba1a773beb4ea3d1e31f1eb673f3f24cf0b40536e0",
                    "ab7e44acc2a8cce4e2906e3aa58cab6c1549cbc87964df24151b5443284e01c9",
                    "30a3d3e79b85e66fe36eef6c3787c772dbd8825a2b49a100d9d68271520d7710"},
            {"e4a89e34cc6aed083b417e86e2e67552d79f22a8ab333b1e52e2a6ad59c890a4",
                    "accfe926c2e21a9fe550e151e340875ca9533d4c796ea7cf8f0451cfa8e7eb62",
                    "bf240dfdb879cfc6221051128073995ae992abc7a92eb420ce0826ffa1912f86",
                    "30b63e42756dfa3cd2ffecf368eb056d4e6402dc0821a0b706e34268caea0f1a"},
            {"985e84965021bf92f8f33fec955ab3ea6b3974117c089be6223c349b0e0461bd",
                    "6d3862b3ef8675af8019de551141c7f6b53926e72677540a83286cfbfb3d51fb",
                    "2b020a6d55b0a3881b54a05532054449235815f934662bf35f9b4e6df8722d97",
                    "05e2b84f34041b3eff139358b34b211e0f6680e2f8bbcf6d89e4ddc83be741ee"},
            {"1756918ded8d4a159fdf820c4731846e484abd3a0bff2226ad0535e15bf7fd78",
                    "1f947492d9dc7d68aa8a98b9b7ac7d7f303356e5be3c107c1156f5b637281f7b",
                    "eda45cb53d3544058ec7fa7c59f519da22b42bb4ebc60639beb2e7474c528d9d",
                    "ee44c24a4f443556167b2f137fd3483395534e4ccbb65b19cde257d3feadf719"}
    };
    private static final int[][] PLAY_BOUNDS_7112 = {
            {0xa25919, 7}, {0xa6942a, 7}, {0x7dd374, 6}, {0xebb379, 4},
            {0xfd1726, 10}, {0xf706f5, 7}, {0xf4e0a8, 7}, {0x99d06f, 6}, {0xd0bb02, 6}
    };
    private static final int[][] ANALYTICS_BOUNDS_7112 = {
            {0xa6f961, 7}, {0xa6f9c2, 7}, {0xa6fa0b, 7}, {0xa6faea, 6}
    };

    // ABRP 8.0.4 / Hermes v99: same layout, computed by applying the reviewed hermes-* specs
    // independently of the Java patcher (Python over the original bundle, footer SHA-1 recomputed).
    private static final String[][] SHA256_804 = {
            {"134252a502ca36269248876fe9dbdae42b86a06e3756aca6dcb14ef01206e97d",
                    "a212474187e32696dde50e82962633e5be444f9719f3300108aa5a95c914a52f",
                    "9dacb0dbd846f89ab508cb9084aec234fe1910885366c8d6cc917ec58bacd82b",
                    "584407bc6879b70c7b54d4516d99515b7d7817f14ec1758652a04387d9104144"},
            {"fc4c4204440f03964d5c96217749f8b3cbabd5d141664989adfbff74f50b2da8",
                    "a187792d0a614b373fb721afc682877aca723d73dc7d0446fb4129ef2a51b981",
                    "8ed6acae40b9f3396d5c87e8f65fe566951f21c973b2bbddaa00220d13e91879",
                    "ecc0a073838211983fcd05e9075ae5537f2d9564f4b2c719ecf6d5f3a3ed8931"},
            {"9e9dc5368463c1c16e41fc5bb61b6b207bccd00b167cd2cd7a39b5aa1556c6c0",
                    "fe94343b8d6a168b6dd01561df0a4842eded48a80fbb75c2f434325732e9f720",
                    "58f0dd944730efb0ee2fc5132e38cfc9076cba46938b10f38d14281195169951",
                    "eaf2a8fd5f7b3025be6e4ceb3654ed4d5cf2e3bb021c0e2755ada9d09102ae92"},
            {"1bf144030857554e7312510f465e6cfd1dc2f80130d36dd50b4ad4a05d92a553",
                    "e919a238cfbcece071d938394f0fa5e9f56f2581262d3e25ecfa85cf93ad513a",
                    "d83c83f91dae310114388c7198a325103a2ce9bcdd4f07c91e4e931248d0fb5f",
                    "3767abf7a9d6f5ee7ca17ac5946354ef442d43eaf5c40bc3a5860696b66a0d2f"}
    };
    private static final int[][] PLAY_BOUNDS_804 = {
            {0xc7de93, 7}, {0xd5fd4d, 7}, {0x9e078c, 6}, {0x11f15de, 4},
            {0x1333175, 10}, {0x12bd4df, 7}, {0x1285c89, 7}, {0xbe979b, 6}, {0x10094b8, 6}
    };
    private static final int[][] ANALYTICS_BOUNDS_804 = {
            {0xd761c8, 7}, {0xd76228, 7}, {0xd76270, 7}, {0xd7634e, 6}
    };

    public static void main(String[] args) throws Exception {
        if (args.length < 1 || args.length > 5) {
            throw new IllegalArgumentException("GoogleHermesTest original-7.1.12-base.apk-or-bundle"
                    + " [original-7.1.8-base.apk-or-bundle|- [output-both-7112.bundle|- [original-8.0.4-base.apk-or-bundle"
                    + " [output-both-804.bundle]]]]");
        }
        byte[] original = read(Path.of(args[0]));
        check(hash(original).equals("7d28fb8c382d7fe1805ecc2557e310be851ab0bdd128769e29379e62f8e309c8"),
                "authentic 7.1.12 original");
        String out7112 = args.length >= 3 && !args[2].equals("-") ? args[2] : null;
        runProfile(AbrpVersionProfile.VERSION_7112, original, SHA256_7112, PLAY_BOUNDS_7112,
                ANALYTICS_BOUNDS_7112, out7112);
        if (args.length >= 4) {
            byte[] original804 = read(Path.of(args[3]));
            check(hash(original804).equals(
                    "4c3b84a018fb7658f437813fb836dd07cc4db551c167001b30f29fa481993e7b"), "authentic 8.0.4 original");
            runProfile(AbrpVersionProfile.VERSION_804, original804, SHA256_804, PLAY_BOUNDS_804,
                    ANALYTICS_BOUNDS_804, args.length == 5 ? args[4] : null);
            // Options of one profile never certify the other profile's bundle.
            fails(() -> AbrpGoogleHermesPatch.patch(original804, AbrpVersionProfile.VERSION_7112,
                    true, true, true, false));
            fails(() -> AbrpGoogleHermesPatch.patch(original, AbrpVersionProfile.VERSION_804,
                    true, true, true, false));
        }
        check(!AbrpGoogleHermesPatch.supports(AbrpVersionProfile.VERSION_717)
                && !AbrpGoogleHermesPatch.supports(AbrpVersionProfile.VERSION_718)
                && AbrpGoogleHermesPatch.supports(AbrpVersionProfile.VERSION_7112)
                && AbrpGoogleHermesPatch.supports(AbrpVersionProfile.VERSION_804), "explicit old-profile limit");
        fails(() -> AbrpGoogleHermesPatch.patch(original, AbrpVersionProfile.VERSION_717,
                true, true, true, false));
        fails(() -> AbrpGoogleHermesPatch.patch(original, AbrpVersionProfile.VERSION_718,
                true, true, false, true));
        fails(() -> AbrpGoogleHermesPatch.normalizeAndVerify(null, AbrpVersionProfile.VERSION_7112,
                true, true, true, true));
        fails(() -> AbrpGoogleHermesPatch.normalizeAndVerify(null, AbrpVersionProfile.VERSION_804,
                true, true, true, true));
        if (args.length >= 2 && !args[1].equals("-")) {
            byte[] old = read(Path.of(args[1]));
            for (int legacy = 0; legacy < 4; legacy++) {
                boolean auto = (legacy & 2) != 0, tts = (legacy & 1) != 0;
                byte[] baseline = AbrpPatchUtil.patchHermesBundle(old, auto, tts);
                byte[] actual = AbrpGoogleHermesPatch.patch(baseline, AbrpVersionProfile.VERSION_718,
                        auto, tts, false, false);
                check(actual == baseline, "7.1.8 disabled options preserve bytes and allocation");
                check(AbrpGoogleHermesPatch.normalizeAndVerify(actual, AbrpVersionProfile.VERSION_718,
                        auto, tts, false, false) == actual, "7.1.8 verification unchanged");
            }
        }
        System.out.println("PASS Google Hermes: 16 exact 7.1.12 combinations"
                + (args.length >= 4 ? " and 16 exact 8.0.4 combinations" : "")
                + "; Promise/Redux/Expo contracts;"
                + " original preservation, normalization, option mismatch, repaired-footer tamper,"
                + " repatch and unsupported profile rejection; optional 7.1.8 regression");
    }

    private static void runProfile(AbrpVersionProfile profile, byte[] original, String[][] expected,
                                   int[][] playBounds, int[][] analyticsBounds, String outputPath) throws Exception {
        final boolean is804 = profile == AbrpVersionProfile.VERSION_804;
        final int gateOffset = playBounds[0][0];
        for (int legacy = 0; legacy < 4; legacy++) {
            final boolean auto = (legacy & 2) != 0, tts = (legacy & 1) != 0;
            byte[] baseline = AbrpPatchUtil.patchHermesBundle(original, auto, tts);
            byte[] unchanged = baseline.clone();
            for (int options = 0; options < 4; options++) {
                final boolean gms = (options & 1) != 0, analytics = (options & 2) != 0;
                byte[] output = AbrpGoogleHermesPatch.patch(baseline, profile, auto, tts, gms, analytics);
                check(Arrays.equals(unchanged, baseline), "input preserved");
                check(hash(output).equals(expected[legacy][options]), "independent complete output identity");
                byte[] normalized = AbrpGoogleHermesPatch.normalizeAndVerify(output, profile,
                        auto, tts, gms, analytics);
                check(Arrays.equals(normalized, baseline), "exact legacy normalization");
                diffBounds(baseline, output, gms, analytics, playBounds, analyticsBounds);
                if (gms) { if (is804) verifyPlayContracts804(output); else verifyPlayContracts(output); }
                if (analytics) verifyAnalyticsContracts(output, analyticsBounds);
                for (int wrong = 0; wrong < 4; wrong++) {
                    if (wrong == options) continue;
                    final boolean wrongGms = (wrong & 1) != 0, wrongAnalytics = (wrong & 2) != 0;
                    fails(() -> AbrpGoogleHermesPatch.normalizeAndVerify(output, profile,
                            auto, tts, wrongGms, wrongAnalytics));
                }
                byte[] corrupt = output.clone();
                corrupt[0x20000] ^= 1;
                repairFooter(corrupt);
                final byte[] corruptUnrelated = corrupt;
                fails(() -> AbrpGoogleHermesPatch.normalizeAndVerify(corruptUnrelated, profile,
                        auto, tts, gms, analytics));
                corrupt = output.clone();
                corrupt[gateOffset] ^= 1;
                repairFooter(corrupt);
                final byte[] corruptGate = corrupt;
                fails(() -> AbrpGoogleHermesPatch.normalizeAndVerify(corruptGate, profile,
                        auto, tts, gms, analytics));
                final byte[] badFooter = output.clone();
                badFooter[badFooter.length - 1] ^= 1;
                fails(() -> AbrpGoogleHermesPatch.normalizeAndVerify(badFooter, profile,
                        auto, tts, gms, analytics));
                if (options != 0) fails(() -> AbrpGoogleHermesPatch.patch(output, profile,
                        auto, tts, gms, analytics));
                if (legacy == 3 && options == 3 && outputPath != null) Files.write(Path.of(outputPath), output);
            }
        }
    }

    private static void verifyPlayContracts(byte[] data) {
        check(syncReturn(data, 0xa25919) == Boolean.FALSE, "native Google login reports unavailable");
        check(syncReturn(data, 0xa6942a) == Boolean.TRUE, "existing no-Play purchase UI selected");
        check(syncReturn(data, 0x7dd374) == null, "FCM module exits without touching exported functions");
        // Check the executed generator branch and its stock terminal block, rather than only edit bytes.
        int fcm = 0xf706b1, branch = fcm + 0x44;
        check(u8(data, branch) == 0xd4 && u8(data, branch + 5) == 12
                && u8(data, branch + 6) == 13, "FCM initial-state equality branch");
        int target = branch + i32(data, branch + 1);
        check(target == fcm + 0xf2, "FCM initial state reaches terminal completion");
        check(u8(data, target) == 0x10 && u8(data, target + 1) == 2
                && u8(data, target + 2) == 7, "FCM terminal state register remains three");
        check(u8(data, target + 3) == 0x39 && u8(data, target + 5) == 6
                && u8(data, target + 6) == 7, "FCM generator state stored before return");
        check(u8(data, target + 7) == 0x02 && i32(data, target + 13) == 432235
                && u8(data, target + 17) == 0x76, "FCM returns stock undefined/done:true object");
        int billing = 0xf4de73, reject = billing + 0x235;
        check(u8(data, reject) == 0xaf && reject + i32(data, reject + 1) == billing + 0x1c4,
                "Billing uses existing rejectWithValue completion");
        check(u8(data, billing + 0x1d0) == 0x6e, "Billing rejection still invokes rejectWithValue");
        int effect = 0xebb33b;
        check(u8(data, effect + 0x3e) == 0xae
                && 0x3e + data[effect + 0x3f] == 0x8b,
                "notifications retain pre-FCM Expo setup and jump to cleanup creation");
        check(u8(data, effect + 0x27) == 0x45 && u8(data, effect + 0x8b) == 0x84,
                "Expo listener and cleanup creation remain executable");
        int cleanup = 0xfd1723;
        check(u8(data, cleanup + 0xd) == 0x3b && u8(data, cleanup + 0x16) == 0x6c,
                "Expo subscription.remove cleanup remains executable");
        check(u8(data, 0x99d06f) == 0x96 && u8(data, 0x99d070) == 6
                && u8(data, 0xd0bb02) == 0x96 && u8(data, 0xd0bb03) == 2,
                "both Expo modern Play scanner capabilities report false");
    }

    private static void verifyPlayContracts804(byte[] data) {
        check(syncReturn(data, 0xc7de93) == Boolean.FALSE, "native Google login reports unavailable");
        check(syncReturn(data, 0xd5fd4d) == Boolean.TRUE, "existing no-Play purchase UI selected");
        check(syncReturn(data, 0x9e078c) == null, "FCM module exits without touching exported functions");
        // Executed generator branch and its stock terminal block (function #67745).
        int fcm = 0x12bd49b, branch = fcm + 0x44;
        check(u8(data, branch) == 0xd5 && u8(data, branch + 5) == 12
                && u8(data, branch + 6) == 13, "FCM initial-state equality branch");
        int target = branch + i32(data, branch + 1);
        check(target == fcm + 0xfb, "FCM initial state reaches terminal completion");
        check(u8(data, target) == 0x10 && u8(data, target + 1) == 2
                && u8(data, target + 2) == 7, "FCM terminal state register remains three");
        check(u8(data, target + 3) == 0x39 && u8(data, target + 5) == 6
                && u8(data, target + 6) == 7, "FCM generator state stored before return");
        check(u8(data, target + 7) == 0x02 && i32(data, target + 13) == 0x6a31e
                && u8(data, target + 17) == 0x76, "FCM returns stock undefined/done:true object");
        // Subscriptions thunk #66495: JmpLong to the stock rejectWithValue completion.
        int billing = 0x1285a1a, reject = billing + 0x26f;
        check(u8(data, reject) == 0xb0 && reject + i32(data, reject + 1) == billing + 0x20e,
                "Billing uses existing rejectWithValue completion");
        check(u8(data, billing + 0x20e + 0xc) == 0x6e, "Billing rejection still invokes rejectWithValue");
        // Effect #62647: Jmp over FCM onMessage to the cleanup closure creation (CreateClosureLongIndex 72119).
        int effect = 0x11f15a2;
        check(u8(data, effect + 0x3c) == 0xaf && 0x3c + data[effect + 0x3d] == 0x89,
                "notifications retain pre-FCM Expo setup and jump to cleanup creation");
        check(u8(data, effect + 0x89) == 0x85 && i32(data, effect + 0x8c) == 72119,
                "cleanup closure creation remains executable");
        int cleanup = 0x1333172;
        check(u8(data, cleanup + 0xd) == 0x3b && u8(data, cleanup + 0x16) == 0x6c,
                "Expo subscription.remove cleanup remains executable");
        check(u8(data, 0xbe979b) == 0x96 && u8(data, 0xbe979c) == 7
                && u8(data, 0x10094b8) == 0x96 && u8(data, 0x10094b9) == 2,
                "both Expo modern Play scanner capabilities report false");
    }

    private static void verifyAnalyticsContracts(byte[] data, int[][] bounds) {
        for (int[] start : bounds) {
            check(syncReturn(data, start[0]) == null, "Firebase forwarding returns undefined synchronously");
        }
    }

    private static Boolean syncReturn(byte[] data, int start) {
        int opcode = u8(data, start), register = u8(data, start + 1);
        check((opcode == 0x93 || opcode == 0x95 || opcode == 0x96)
                && u8(data, start + 2) == 0x76 && u8(data, start + 3) == register,
                "side-effect-free constant return");
        return opcode == 0x93 ? null : opcode == 0x95;
    }

    private static void diffBounds(byte[] before, byte[] after, boolean gms, boolean analytics,
                                   int[][] playBounds, int[][] analyticsBounds) {
        check(before.length == after.length, "unchanged bundle size");
        for (int i = 0; i < before.length - 20; i++) {
            if (before[i] == after[i]) continue;
            check((gms && inside(i, playBounds)) || (analytics && inside(i, analyticsBounds)),
                    "changed byte is inside reviewed function prefix/branch bounds");
        }
    }

    private static boolean inside(int offset, int[][] bounds) {
        for (int[] bound : bounds) if (offset >= bound[0] && offset < bound[0] + bound[1]) return true;
        return false;
    }

    private static byte[] read(Path path) throws Exception {
        if (!path.toString().endsWith(".apk")) return Files.readAllBytes(path);
        try (ZipFile zip = new ZipFile(path.toFile())) {
            return zip.getInputStream(zip.getEntry("assets/index.android.bundle")).readAllBytes();
        }
    }

    private static String hash(byte[] data) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
        StringBuilder out = new StringBuilder();
        for (byte value : digest) out.append(String.format("%02x", value & 255));
        return out.toString();
    }

    private static void repairFooter(byte[] data) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-1");
        digest.update(data, 0, data.length - 20);
        System.arraycopy(digest.digest(), 0, data, data.length - 20, 20);
    }

    private static int u8(byte[] data, int offset) { return data[offset] & 255; }
    private static int i32(byte[] data, int offset) {
        return u8(data, offset) | u8(data, offset + 1) << 8 | u8(data, offset + 2) << 16
                | data[offset + 3] << 24;
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    private static void fails(Action action) throws Exception {
        try { action.run(); } catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("Expected rejection");
    }
    private interface Action { void run() throws Exception; }
}
