package com.bydspotifymanager.app;

import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Real, user-supplied fixture checks. No proprietary APK/bundle is distributed. */
public final class Hermes7112Test {
    // Independent reviewed edit bounds, excluding the regenerated SHA-1 footer.
    private static final int[][] BOUNDS_7112 = {
            {0x903a49, 6},
            {0xcc241f, 6},
            {0xeba3b3, 6},
            {0x6cc58e, 9},
            {0xeba41d, 3},
            {0xeba463, 3},
            {0xaf1597, 10},
            {0xb33825, 5},
            {0xb3382c, 5},
            {0xb338f6, 5},
            {0xd248f3, 5},
            {0x90fe96, 10},
            {0x90fea5, 5},
            {0xe7732b, 5},
            {0xe77330, 6},
            {0xe7733a, 4}
    };
    private static final String[] EXPECTED_7112 = {
            "08bab8e574ef8c0684f9f943d5708fbacbea5be863554ee81a09f3dcfa6536b0",
            "e4a89e34cc6aed083b417e86e2e67552d79f22a8ab333b1e52e2a6ad59c890a4",
            "985e84965021bf92f8f33fec955ab3ea6b3974117c089be6223c349b0e0461bd",
            "1756918ded8d4a159fdf820c4731846e484abd3a0bff2226ad0535e15bf7fd78"
    };

    public static void main(String[] args) throws Exception {
        if (args.length < 1 || args.length > 4) {
            throw new IllegalArgumentException("Usage: Hermes7112Test original-7112-base.apk"
                    + " [original-718-base.apk [patched-717-base.apk [pre-change-classes-directory]]]");
        }
        byte[] original = readMember(Path.of(args[0]), "assets/index.android.bundle");
        check(sha256(original).equals(
                "7d28fb8c382d7fe1805ecc2557e310be851ab0bdd128769e29379e62f8e309c8"),
                "authentic 7.1.12 fixture");
        byte[] preserved = original.clone();
        for (int option = 0; option < 4; option++) {
            boolean automatic = (option & 2) != 0, nativeTts = (option & 1) != 0;
            byte[] patched = AbrpPatchUtil.patchHermesBundle(original, automatic, nativeTts);
            AbrpPatchUtil.verifyPatchedHermes(patched, automatic, nativeTts);
            check(patched.length == original.length && Arrays.equals(original, preserved),
                    "length/input preservation");
            check(sha256(patched).equals(EXPECTED_7112[option]), "independent expected patched bytes");
            verifyFooter(patched);
            assertDiffBounds(original, patched, automatic, nativeTts);
            verifyLandscapeSpeedClearance(patched);
            verifyLayoutSemantics(patched);
            List<Object> stockSettings = literalValues(original, 0x69180b, 67);
            List<Object> changedSettings = literalValues(patched, 0x69180b, 67);
            for (int field = 0; field < 67; field++) {
                Object expected = stockSettings.get(field);
                if (automatic && field == 11) expected = "string:605";
                if (nativeTts && field == 36) expected = null;
                if (nativeTts && field == 48) expected = "string:37716";
                if (nativeTts && field == 49) expected = "string:36895";
                check(java.util.Objects.equals(expected, changedSettings.get(field)),
                        "fresh device-settings field " + field + " options=" + option);
            }
            // Wrong options must not certify an output; neither may a second patch.
            expectFailure(() -> AbrpPatchUtil.verifyPatchedHermes(patched, !automatic, nativeTts));
            expectFailure(() -> AbrpPatchUtil.verifyPatchedHermes(patched, automatic, !nativeTts));
            expectFailure(() -> AbrpPatchUtil.patchHermesBundle(patched, automatic, nativeTts));
            byte[] corrupt = patched.clone();
            corrupt[0x20000] ^= 1;
            repairFooter(corrupt); // A correct HBC footer must not bypass the profile pin.
            expectFailure(() -> AbrpPatchUtil.verifyPatchedHermes(corrupt, automatic, nativeTts));
        }
        byte[] tampered = original.clone();
        tampered[0x20000] ^= 1;
        repairFooter(tampered);
        expectFailure(() -> AbrpPatchUtil.patchHermesBundle(tampered, true, true));
        byte[] badFooter = original.clone();
        badFooter[badFooter.length - 1] ^= 1;
        expectFailure(() -> AbrpPatchUtil.patchHermesBundle(badFooter, true, true));
        expectFailure(() -> AbrpPatchUtil.patchHermesBundle(new byte[original.length], true, true));
        expectFailure(() -> AbrpPatchUtil.patchHermesBundle(new byte[99], true, true));
        expectFailure(() -> AbrpPatchUtil.verifyPatchedHermes(null, true, true));
        expectFailure(() -> AbrpPatchUtil.verifyPatchedHermes(new byte[99], true, true));

        // Same production manifest path for every direct telemetry / TTS combination.
        if (args[0].endsWith(".apk")) {
            byte[] manifest = readMember(Path.of(args[0]), "AndroidManifest.xml");
            for (boolean direct : new boolean[]{false, true}) {
                for (boolean nativeTts : new boolean[]{false, true}) {
                    byte[] patched = AbrpPatchUtil.patchManifestForByd(manifest, direct, nativeTts);
                    AbrpPatchUtil.verifyPatchedManifest(patched, direct, nativeTts);
                }
            }
        }
        System.out.println("PASS original 7.1.12: all 4 Hermes variants, settings semantics, exact edit bounds,"
                + " footer, repatch/tamper/unknown rejection and 4 manifest variants");
        if (args.length >= 2) {
            if (args.length == 4) verify718Baseline(args[1], args[3]);
            HermesProfileTest.main(Arrays.copyOfRange(args, 1, args.length));
        }
    }

    private static void verify718Baseline(String path, String baselineDirectory) throws Exception {
        byte[] original = readMember(Path.of(path), "assets/index.android.bundle");
        try (URLClassLoader loader = new URLClassLoader(
                new URL[]{Path.of(baselineDirectory).toUri().toURL()}, null)) {
            Method baseline = loader.loadClass("com.bydspotifymanager.app.AbrpPatchUtil")
                    .getDeclaredMethod("patchHermesBundle", byte[].class, boolean.class, boolean.class);
            baseline.setAccessible(true);
            for (int options = 0; options < 4; options++) {
                boolean automatic = (options & 2) != 0, nativeTts = (options & 1) != 0;
                byte[] actual = AbrpPatchUtil.patchHermesBundle(original, automatic, nativeTts);
                byte[] old = (byte[]) baseline.invoke(null, original, automatic, nativeTts);
                check(Arrays.equals(actual, old), "byte-identical 7.1.8 pre-change output options=" + options);
            }
        }
        System.out.println("PASS original 7.1.8 regression: all 4 variants byte-identical to pre-7.1.12 code");
    }

    private static List<Object> literalValues(byte[] input, int start, int count) {
        ByteBuffer buffer = ByteBuffer.wrap(input).order(ByteOrder.LITTLE_ENDIAN);
        buffer.position(start);
        List<Object> result = new ArrayList<>();
        while (result.size() < count) {
            int first = buffer.get() & 0xff, tag = (first >>> 4) & 7, run = first & 15;
            if ((first & 128) != 0) run = (run << 8) | (buffer.get() & 0xff);
            check(run > 0 && run <= count - result.size(), "valid literal run");
            for (int i = 0; i < run; i++) {
                Object value;
                switch (tag) {
                    case 0: value = null; break;
                    case 1: value = Boolean.TRUE; break;
                    case 2: value = Boolean.FALSE; break;
                    case 3: value = buffer.getDouble(); break;
                    case 4: value = "string:" + buffer.getInt(); break;
                    case 5: value = "string:" + (buffer.getShort() & 0xffff); break;
                    case 6: value = "undefined"; break;
                    case 7: value = buffer.getInt(); break;
                    default: throw new AssertionError("Unknown literal tag");
                }
                result.add(value);
            }
        }
        check(buffer.position() == 0x691855, "settings buffer ends at its original boundary");
        return result;
    }

    private static void verifyLandscapeSpeedClearance(byte[] bundle) {
        // In 7.1.12 the two button stacks inherit bottom from the safe-area hook,
        // but the landscape speed style still computes base + button clearance
        // separately. Check both real Add instructions and their shared loaded
        // base, so changing output hashes cannot hide a missing speed override.
        int baseLoad = 0x00d248f3;
        check((bundle[baseLoad] & 0xff) == 0x8b, "speed base uses LoadConstUInt8");
        int baseRegister = bundle[baseLoad + 1] & 0xff;
        int baseValue = bundle[baseLoad + 2] & 0xff;
        check(baseRegister == 27 && baseValue == 76, "speed style base clears BYD navigation bar");
        for (int[] branch : new int[][]{{0x00d2491d, 29}, {0x00d24975, 28}}) {
            int add = branch[0];
            check((bundle[add] & 0xff) == 0x1e, "speed placement uses Add");
            check((bundle[add + 1] & 0xff) == branch[1]
                    && (bundle[add + 2] & 0xff) == baseRegister
                    && (bundle[add + 3] & 0xff) == 12,
                    "both left/right speed placements consume the protected base");
            // Evaluate the actual encoded Add with an absent/present button stack.
            for (int buttonClearance : new int[]{0, 56}) {
                int[] registers = new int[43];
                registers[baseRegister] = baseValue;
                registers[12] = buttonClearance;
                registers[bundle[add + 1] & 0xff] = registers[bundle[add + 2] & 0xff]
                        + registers[bundle[add + 3] & 0xff];
                check(registers[branch[1]] == 76 + buttonClearance,
                        "landscape speed clearance preserves extra button-stack height");
            }
        }
    }

    private static void verifyLayoutSemantics(byte[] bundle) {
        // Both real Android branches feed Math.max(nativeBottom+xs, minimum).
        for (int constant : new int[]{0xb33825, 0xb3382c}) {
            check((bundle[constant] & 255) == 0x8b && (bundle[constant + 1] & 255) == 3,
                    "Android branch loads the Math.max minimum register");
            int minimum = bundle[constant + 2] & 255;
            for (int nativeBottom : new int[]{0, 12, 80}) {
                check(Math.max(nativeBottom + 4, minimum) == Math.max(nativeBottom + 4, 76),
                        "normal/companion bottom minimum preserves larger native insets");
            }
        }
        // Automotive JmpTrue r11 bypasses the fallback when the native inset is nonzero.
        int branch = 0xb3371a + 0x1d4, fallback = 0xb338f6;
        check((bundle[branch] & 255) == 0xb0 && bundle[branch + 1] == 13
                && bundle[branch + 2] == 11, "Automotive nonzero-inset branch is preserved");
        check((bundle[fallback] & 255) == 0x8b && bundle[fallback + 1] == 11
                && (bundle[fallback + 2] & 255) == 76, "Automotive zero-inset fallback is 76dp");
        for (int nativeBottom : new int[]{0, 12, 80}) {
            int result = nativeBottom != 0 ? nativeBottom : bundle[fallback + 2] & 255;
            check(result == (nativeBottom != 0 ? nativeBottom : 76), "Automotive native inset survives");
        }
        // The real hook's bottom is selected into r29 and consumed by both stack styles.
        int overlays = 0xd24390;
        check(Arrays.equals(Arrays.copyOfRange(bundle, overlays + 0x13d, overlays + 0x142),
                new byte[]{0x44, 12, 13, 9, 74}), "stack bottom is read from the custom hook result");
        check(Arrays.equals(Arrays.copyOfRange(bundle, overlays + 0x15d, overlays + 0x160),
                new byte[]{0x10, 29, 12}), "positive hook bottom enters stack placement register");
        for (int slot : new int[]{0x235, 0x286, 0x2ce, 0x361}) {
            check(Arrays.equals(Arrays.copyOfRange(bundle, overlays + slot, overlays + slot + 4),
                    new byte[]{0x52, 20, 29, 0}), "both alternate stack styles consume the hook inset");
        }
        // The shape changes only paddingTop -> paddingBottom, retaining flex/value-buffer slots.
        ByteBuffer data = ByteBuffer.wrap(bundle).order(ByteOrder.LITTLE_ENDIAN);
        check(data.getInt(0x90fe96 + 2) == 3193 && data.getInt(0x90fe96 + 6) == 265591,
                "driving content retains values and selects the existing bottom-padding shape");
        check((bundle[0x90fea5] & 255) == 0x8b && (bundle[0x90fea7] & 255) == 76,
                "driving content bottom padding clears navigation bar");
        // Evaluate the encoded first snap expression; subsequent additions retain r6 and r8.
        int snap = 0xe7730f;
        check(Arrays.equals(Arrays.copyOfRange(bundle, snap + 0x1c, snap + 0x21),
                new byte[]{(byte) 0x8b, 8, 16, (byte) 0x93, 19}), "snap gap register remains 16dp");
        check(Arrays.equals(Arrays.copyOfRange(bundle, snap + 0x21, snap + 0x27),
                new byte[]{0x26, 4, 6, 8, (byte) 0x93, 19}), "first snap computes height minus row gap");
        check(Arrays.equals(Arrays.copyOfRange(bundle, snap + 0x2b, snap + 0x33),
                new byte[]{0x5a, 5, 4, 0, 0x1e, 4, 6, 8}), "only snap zero consumes lowered height");
    }

    private static void assertDiffBounds(byte[] before, byte[] after, boolean automatic, boolean nativeTts) {
        int changed = 0;
        for (int i = 0; i < before.length; i++) {
            if (before[i] == after[i]) continue;
            changed++;
            boolean allowed = i >= before.length - 20;
            for (int[] range : BOUNDS_7112) allowed |= i >= range[0] && i < range[0] + range[1];
            if (automatic) allowed |= i >= 0x69181c && i < 0x69181f;
            if (nativeTts) allowed |= i >= 0x69183c && i < 0x691852;
            check(allowed, "unexpected edited byte at 0x" + Integer.toHexString(i));
        }
        check(changed > 40 && changed < 180, "bounded edit count " + changed);
    }

    private static byte[] readMember(Path path, String member) throws Exception {
        if (path.toString().endsWith(".apk")) {
            try (ZipFile zip = new ZipFile(path.toFile())) {
                ZipEntry entry = zip.getEntry(member);
                check(entry != null, "fixture member " + member);
                try (java.io.InputStream input = zip.getInputStream(entry)) { return input.readAllBytes(); }
            }
        }
        return Files.readAllBytes(path);
    }

    private static String sha256(byte[] bytes) throws Exception {
        StringBuilder text = new StringBuilder();
        for (byte value : MessageDigest.getInstance("SHA-256").digest(bytes)) {
            text.append(String.format("%02x", value & 0xff));
        }
        return text.toString();
    }

    private static void verifyFooter(byte[] bytes) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-1");
        digest.update(bytes, 0, bytes.length - 20);
        check(Arrays.equals(digest.digest(), Arrays.copyOfRange(bytes, bytes.length - 20, bytes.length)),
                "valid HBC SHA-1 footer");
    }

    private static void repairFooter(byte[] bytes) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-1");
        digest.update(bytes, 0, bytes.length - 20);
        System.arraycopy(digest.digest(), 0, bytes, bytes.length - 20, 20);
    }

    private static void put(byte[] bytes, int offset, String text) {
        for (int i = 0; i < text.length() / 2; i++) {
            bytes[offset + i] = (byte) Integer.parseInt(text.substring(i * 2, i * 2 + 2), 16);
        }
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static void expectFailure(Throwing action) throws Exception {
        try { action.run(); throw new AssertionError("Expected profile rejection"); }
        catch (IllegalArgumentException expected) { /* Expected validation failure. */ }
    }

    private interface Throwing { void run() throws Exception; }
}
