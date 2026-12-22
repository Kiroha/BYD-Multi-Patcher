package com.bydspotifymanager.app;

import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.zip.ZipFile;

/** Real-fixture strict guards and byte-for-byte preservation of the earlier patch tables. */
public final class WazeProfileGuardTest {
    public static void main(String[] args) throws Exception {
        String[][] previous = {
                {"STABLE_CLASSES5_PATCHES", "e41edd844dcadf00d034986640053ec6eacdb8f7c02a5cf7d2d3daec53808fff"},
                {"STABLE_CLASSES6_PATCHES", "84dff38bb868fb1a8307fff79a127cd87f222054ef3f37631ca48820abe2fe0a"},
                {"STABLE_CLASSES7_PATCHES", "c968ed8257ad40c93397e61cf736ca5521bfbbf0bce157433f4e7b1da9600212"},
                {"STABLE_EV_CLASSES6_PATCHES", "54db439a096dc1a6e3de4a844dbd25be9355befc716b27f53c75aa53d4a81329"},
                {"BETA_CLASSES5_PATCHES", "4433ae962d50f99d8f4028cd4529fd045142f8295f66a2defcf9611131a4759e"},
                {"BETA_CLASSES6_PATCHES", "51ce6c2f7386f8041550dff4094ec656b527c9e9e66ad4504f8cc816573414a3"},
                {"BETA_CLASSES7_PATCHES", "cf9e83a187ed6db26e08adf51e97154bdb8cf3b7dc99ee0019e01eb0819e1281"}
        };
        for (String[] row : previous) {
            Field field = WazePatchEngine.class.getDeclaredField(row[0]);
            field.setAccessible(true);
            StringBuilder canonical = new StringBuilder();
            for (Object region : (Object[]) field.get(null)) {
                canonical.append(value(region, "offset")).append(':')
                        .append(hex((byte[]) value(region, "before"))).append(':')
                        .append(hex((byte[]) value(region, "after"))).append(':')
                        .append(hex((byte[]) value(region, "searchAnchor"))).append(':')
                        .append(value(region, "patchOffsetInAnchor")).append('\n');
            }
            String hash = hex(MessageDigest.getInstance("SHA-256").digest(canonical.toString().getBytes(StandardCharsets.UTF_8)));
            if (!row[1].equals(hash)) throw new AssertionError("Earlier Waze patch table changed: " + row[0]);
        }
        File bundle = new File(args[0]);
        var validation = WazePatchEngine.validateSource(bundle);
        if (!validation.tested || !validation.exactPatchProfile || !Waze5255Profile.VERSION.equals(validation.patchProfileVersion)) {
            throw new AssertionError("Exact latest source did not select its strict profile: " + validation.detail);
        }
        Path work = Files.createTempDirectory(Path.of(args[1]), "guard-");
        try (ZipFile archive = new ZipFile(bundle)) {
            Path base = work.resolve("base.apk");
            try (InputStream in = archive.getInputStream(archive.getEntry("base.apk"))) { Files.copy(in, base); }
            try (ZipFile zip = new ZipFile(base.toFile())) {
                for (String dex : new String[]{"classes5.dex", "classes6.dex", "classes7.dex"}) {
                    byte[] original;
                    try (InputStream in = zip.getInputStream(zip.getEntry(dex))) { original = in.readAllBytes(); }
                    Waze5255Profile.verifyOriginalDex(dex, original);
                    original[original.length - 1] ^= 1;
                    try {
                        Waze5255Profile.verifyOriginalDex(dex, original);
                        throw new AssertionError("Tampered DEX accepted: " + dex);
                    } catch (IllegalArgumentException expected) { /* Exact identity is mandatory. */ }
                }
            }
            byte[] bytes = Files.readAllBytes(base);
            bytes[bytes.length - 1] ^= 1;
            Files.write(base, bytes);
            Method choose = WazePatchEngine.class.getDeclaredMethod("chooseProfile", String.class);
            choose.setAccessible(true);
            Object profile = choose.invoke(null, Waze5255Profile.VERSION);
            Method patch = WazePatchEngine.class.getDeclaredMethod("patchBaseApk", File.class, File.class,
                    profile.getClass(), boolean.class, boolean.class, boolean.class, WazePatchEngine.Progress.class);
            patch.setAccessible(true);
            for (boolean force : new boolean[]{false, true}) {
                Path target = work.resolve("rejected-" + force + ".apk");
                try {
                    patch.invoke(null, base.toFile(), target.toFile(), profile, force, true, true,
                            (WazePatchEngine.Progress) message -> {});
                    throw new AssertionError("Modified base accepted, force=" + force);
                } catch (InvocationTargetException expected) {
                    if (!(expected.getCause() instanceof IllegalArgumentException)) throw expected;
                }
                if (Files.exists(target)) throw new AssertionError("Output was written before the strict original check");
            }
        } finally {
            try (var paths = Files.walk(work)) {
                for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
        System.out.println("Waze strict 5.25.5.0 guards and all 7 earlier patch-table fingerprints PASS");
    }
    private static Object value(Object object, String name) throws Exception {
        Field field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(object);
    }
    private static String hex(byte[] bytes) {
        if (bytes == null) return "";
        return java.util.HexFormat.of().formatHex(bytes);
    }
}
