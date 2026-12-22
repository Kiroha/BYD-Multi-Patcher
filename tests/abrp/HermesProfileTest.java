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
public final class HermesProfileTest {
    // Independent reviewed edit bounds, excluding the regenerated SHA-1 footer.
    private static final int[][] BOUNDS_718 = {
            {0x8fe659, 6}, {0xcb4f17, 6}, {0xeab10b, 6}, {0x624447, 9},
            {0xeab175, 3}, {0xeab1bb, 3}, {0xac9de3, 10},
            {0xb2911a, 5}, {0xb29121, 5}, {0xb291eb, 5}, {0xd16c86, 5},
            {0x90a41f, 10}, {0x90a42e, 5}, {0xe68873, 5}, {0xe68878, 6}, {0xe68882, 4}
    };
    private static final String[] EXPECTED_718 = {
            "fefdcbaf2859833722c63991af5edbee787f24d4e29651481979ffd1614efbef",
            "d4c579b8a3aeea09f23a37d5f90d5ddf51a8a539107c2db67693f21d28d4aecc",
            "6493ada4e7548ef768a56aa300507f51886e1ef5d7e8dac006aeb78c843b4aaa",
            "cb222142d3ea74bf5b18a77dbb27313729cc28300bf7401a93ab79da2cc554b0"
    };

    public static void main(String[] args) throws Exception {
        if (args.length < 1 || args.length > 3) {
            throw new IllegalArgumentException("Usage: HermesProfileTest original-718-base.apk"
                    + " [patched-717-base.apk [pre-change-classes-directory]]");
        }
        byte[] original = readMember(Path.of(args[0]), "assets/index.android.bundle");
        check(sha256(original).equals(
                "1d3a0067b6afe50d2c46d99d272559f62f95922becb945ad33c29511127b67a9"),
                "authentic 7.1.8 fixture");
        byte[] preserved = original.clone();
        for (int option = 0; option < 4; option++) {
            boolean automatic = (option & 2) != 0, nativeTts = (option & 1) != 0;
            byte[] patched = AbrpPatchUtil.patchHermesBundle(original, automatic, nativeTts);
            AbrpPatchUtil.verifyPatchedHermes(patched, automatic, nativeTts);
            check(patched.length == original.length && Arrays.equals(original, preserved),
                    "length/input preservation");
            check(sha256(patched).equals(EXPECTED_718[option]), "independent expected patched bytes");
            verifyFooter(patched);
            assertDiffBounds(original, patched, automatic, nativeTts);
            verifyLandscapeSpeedClearance(patched);
            List<Object> stockSettings = literalValues(original, 0x6512a9, 69);
            List<Object> changedSettings = literalValues(patched, 0x6512a9, 69);
            for (int field = 0; field < 69; field++) {
                Object expected = stockSettings.get(field);
                if (automatic && field == 11) expected = "string:612";
                if (nativeTts && field == 37) expected = null;
                if (nativeTts && field == 49) expected = "string:37769";
                if (nativeTts && field == 50) expected = "string:36919";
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
        System.out.println("PASS original 7.1.8: all 4 Hermes variants, settings semantics, exact edit bounds,"
                + " footer, repatch/tamper/unknown rejection and 4 manifest variants");
        if (args.length >= 2) verify717(args[1], args.length == 3 ? args[2] : null);
    }

    private static void verify717(String path, String baselineDirectory) throws Exception {
        byte[] suppliedPatched = readMember(Path.of(path), "assets/index.android.bundle");
        check(sha256(suppliedPatched).equals(
                "e175f13c65f2bae264b0722bc435e794622c35c487d859b79adc07eaadcf9f1d"),
                "known supplied patched 7.1.7 fixture");
        byte[] reconstructed = suppliedPatched.clone();
        // Reconstruct ONLY the original values of the established 7.1.7 edits.
        // This is a regression fixture, not an independently obtained stock APK.
        for (int offset : new int[]{0xbc1d3b, 0xf787e7, 0x115f51c, 0x8a7dd5}) {
            put(reconstructed, offset, "cc010000");
        }
        put(reconstructed, 0x115f585, "12");
        put(reconstructed, 0x115f5cb, "12");
        put(reconstructed, 0xd822df, "9a9999999999e93f");
        put(reconstructed, 0xdeb0dd, "4403030b9c");
        put(reconstructed, 0xdeb120, "440a0b0b9c");
        put(reconstructed, 0xfd058c, "441c1c129c");
        put(reconstructed, 0xfd05ea, "441c1c129c");
        put(reconstructed, 0xfd08b5, "441710129c");
        put(reconstructed, 0xbd5dba, "6f090000");
        put(reconstructed, 0xbd5dc7, "440a0a06d5");
        put(reconstructed, 0x112af89, "4404040057");
        put(reconstructed, 0x112af8e, "4508040120da");
        put(reconstructed, 0x112af98, "5a050600");
        put(reconstructed, 0x91e43a, "228f");
        put(reconstructed, 0x91e459, "017100000000210122122561022671010000002401210261");
        repairFooter(reconstructed);
        verifyFooter(reconstructed);
        check(Arrays.equals(suppliedPatched, AbrpPatchUtil.patchHermesBundle(reconstructed, true, true)),
                "7.1.7 reconstruction exactly regenerates the supplied patched bundle");
        Method baseline = null;
        URLClassLoader loader = null;
        if (baselineDirectory != null) {
            loader = new URLClassLoader(new URL[]{Path.of(baselineDirectory).toUri().toURL()}, null);
            baseline = loader.loadClass("com.bydspotifymanager.app.AbrpPatchUtil")
                    .getDeclaredMethod("patchHermesBundle", byte[].class, boolean.class, boolean.class);
            baseline.setAccessible(true);
        }
        try {
            for (int options = 0; options < 4; options++) {
                boolean automatic = (options & 2) != 0, nativeTts = (options & 1) != 0;
                byte[] actual = AbrpPatchUtil.patchHermesBundle(reconstructed, automatic, nativeTts);
                AbrpPatchUtil.verifyPatchedHermes(actual, automatic, nativeTts);
                verifyFooter(actual);
                if (baseline != null) {
                    byte[] old = (byte[]) baseline.invoke(null, reconstructed, automatic, nativeTts);
                    check(Arrays.equals(actual, old), "byte-identical 7.1.7 pre-change output options=" + options);
                }
            }
        } finally {
            if (loader != null) loader.close();
        }
        System.out.println("PASS reconstructed 7.1.7 regression: all 4 variants"
                + (baseline != null ? " byte-identical to pre-change code" : "")
                + "; this does not validate a stock 7.1.7 APKM end to end");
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
        check(buffer.position() == 0x6512f3, "settings buffer ends at its original boundary");
        return result;
    }

    private static void verifyLandscapeSpeedClearance(byte[] bundle) {
        // In 7.1.8 the two button stacks inherit bottom from the safe-area hook,
        // but the landscape speed style still computes base + button clearance
        // separately. Check both real Add instructions and their shared loaded
        // base, so changing output hashes cannot hide a missing speed override.
        int baseLoad = 0x00d16c86;
        check((bundle[baseLoad] & 0xff) == 0x8b, "speed base uses LoadConstUInt8");
        int baseRegister = bundle[baseLoad + 1] & 0xff;
        int baseValue = bundle[baseLoad + 2] & 0xff;
        check(baseRegister == 27 && baseValue == 76, "speed style base clears BYD navigation bar");
        for (int[] branch : new int[][]{{0x00d16cb0, 29}, {0x00d16d08, 28}}) {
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

    private static void assertDiffBounds(byte[] before, byte[] after, boolean automatic, boolean nativeTts) {
        int changed = 0;
        for (int i = 0; i < before.length; i++) {
            if (before[i] == after[i]) continue;
            changed++;
            boolean allowed = i >= before.length - 20;
            for (int[] range : BOUNDS_718) allowed |= i >= range[0] && i < range[0] + range[1];
            if (automatic) allowed |= i >= 0x6512ba && i < 0x6512bd;
            if (nativeTts) allowed |= i >= 0x6512da && i < 0x6512f0;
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
