package com.bydspotifymanager.app;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Real original 7.1.12 or 8.0.4 fixture checks; plain Java so no Android emulator is required. */
public final class GooglePolicyTest {
    private static int checks;
    private static final String ANDROID = "http://schemas.android.com/apk/res/android";

    public static void main(String[] args) throws Exception {
        // --native-only skips the manifest policy so the DEX guards can be checked on a profile whose manifest policy is tested elsewhere.
        boolean nativeOnly = args.length == 3 && "--native-only".equals(args[2]);
        if (args.length != 2 && !nativeOnly) throw new IllegalArgumentException("original-base.apk output-directory [--native-only]");
        Path base = Path.of(args[0]), output = Path.of(args[1]);
        Files.createDirectories(output);
        byte[] sourceHash = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(base));
        try (ZipFile zip = new ZipFile(base.toFile())) {
            if (!nativeOnly) manifestPolicy(zip, output);
            for (String entry : new String[]{"classes.dex", "classes2.dex"}) {
                byte[] source = read(zip, entry);
                check(AbrpGoogleNativePolicy.patchDex(entry, source, false) == source, "native policy disabled is exact identity");
                byte[] patched = AbrpGoogleNativePolicy.patchDex(entry, source, true);
                AbrpGoogleNativePolicy.verifyDex(entry, patched, true);
                check(Arrays.equals(source, read(zip, entry)), "source DEX remains intact");
                // Pinned edit windows (billing words 5..12 / 3..10, sign-in words 0..1, FCM whole body) per profile.
                boolean v804 = zip.getEntry("classes3.dex") != null && read(zip, "classes2.dex").length == 8_824_140;
                int[][] windows = v804
                        ? (entry.equals("classes.dex") ? new int[][]{{5811376 + 16 + 6, 5811376 + 16 + 22}}
                        : new int[][]{{3904828 + 16, 3904828 + 16 + 4}, {4465912 + 16, 4465912 + 16 + 128}})
                        : (entry.equals("classes.dex") ? new int[][]{{4123966, 4123982}}
                        : new int[][]{{3551724, 3551728}, {4544984, 4545112}});
                int diff = 0;
                for (int p = 0; p < source.length; p++) if (source[p] != patched[p]) {
                    boolean inside = p >= 8 && p < 32;
                    for (int[] w : windows) inside |= p >= w[0] && p < w[1];
                    check(inside, "native byte edit stays in pinned method/checksum bounds");
                    diff++;
                }
                check(diff > 24, "native code actually changed");
                // Wrong entry for this DEX (e.g. classes2 bytes presented as classes.dex) must fail closed.
                byte[] other = read(zip, entry.equals("classes.dex") ? "classes2.dex" : "classes.dex");
                rejects(() -> AbrpGoogleNativePolicy.patchDex(entry, other, true), "wrong-layout DEX for entry rejected");
                rejects(() -> AbrpGoogleNativePolicy.verifyDex(entry, other, true), "wrong-layout DEX verification rejected");
                rejects(() -> AbrpGoogleNativePolicy.verifyDex(entry, source, true), "stock DEX fails native verification");
                rejects(() -> AbrpGoogleNativePolicy.patchDex(entry, patched, true), "native repatch rejected");
                byte[] corrupted = patched.clone();
                int code = v804 ? (entry.equals("classes.dex") ? 5811376 : 3904828) : entry.equals("classes.dex") ? 4123940 : 3551708;
                corrupted[code + 16] ^= 1;
                rejects(() -> AbrpGoogleNativePolicy.verifyDex(entry, corrupted, true), "native tamper rejected");
                byte[] truncated = Arrays.copyOf(source, source.length - 4);
                rejects(() -> AbrpGoogleNativePolicy.patchDex(entry, truncated, true), "unknown native profile rejected");
                Files.write(output.resolve(entry), patched);
            }
            if (zip.getEntry("classes3.dex") != null) {
                // 8.0.4 has a third stock DEX that carries no guard: it must pass through untouched.
                byte[] third = read(zip, "classes3.dex");
                check(AbrpGoogleNativePolicy.patchDex("classes3.dex", third, true) == third, "unguarded DEX entry is left untouched");
            }
        }
        check(Arrays.equals(sourceHash, MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(base))), "original APK unchanged");
        System.out.println("GOOGLE_POLICY_PASS checks=" + checks);
    }

    private static void manifestPolicy(ZipFile zip, Path output) throws Exception {
            byte[] manifest = read(zip, "AndroidManifest.xml");
            Map<String, Map<String, String>> before = applicationEntries(manifest);
            for (int mask = 0; mask < 4; mask++) {
                boolean gms = (mask & 1) != 0, analytics = (mask & 2) != 0;
                byte[] changed = AbrpGooglePolicyUtil.patchManifest(manifest, gms, analytics);
                AbrpGooglePolicyUtil.verifyManifest(changed, gms, analytics);
                check(Arrays.equals(manifest, read(zip, "AndroidManifest.xml")), "source XML remains intact");
                if (mask == 0) check(changed == manifest, "disabled policy returns exact original array");
                int prefix = resourceEnd(manifest);
                check(Arrays.equals(Arrays.copyOfRange(manifest, 8, prefix), Arrays.copyOfRange(changed, 8, prefix)),
                        "string pool and resource map retain every existing index");
                Map<String, Map<String, String>> after = applicationEntries(changed);
                check(before.keySet().equals(after.keySet()), "all application declarations retained");
                for (String provider : new String[]{"com.google.firebase.provider.FirebaseInitProvider",
                        "io.invertase.firebase.app.ReactNativeFirebaseAppInitProvider",
                        "com.google.mlkit.common.internal.MlKitInitProvider", "androidx.startup.InitializationProvider"})
                    check(before.get("provider:" + provider).equals(after.get("provider:" + provider)), "preserved provider " + provider);
                for (Map.Entry<String, Map<String, String>> entry : before.entrySet()) {
                    String name = entry.getKey();
                    if (!name.startsWith("meta-data:") && !name.contains("firebase.messaging")
                            && !name.contains("firebase.iid") && !name.contains("FirebaseMessaging")
                            && !name.contains("credentials.playservices") && !name.contains("com.google.android.gms")
                            && !name.contains("com.android.billingclient") && !name.contains("GmsBarcodeScanning")
                            && !name.contains("com.google.android.play.core"))
                        check(entry.getValue().equals(after.get(name)), "unrelated declaration preserved " + name);
                }
                check(flag(after, "firebase_analytics_collection_deactivated") == analytics, "permanent Analytics opt-out");
                // 8.0.4 ships the ad ID flag already off; the policy may only turn it off, never on.
                check(flag(after, "google_analytics_adid_collection_enabled") == (flag(before, "google_analytics_adid_collection_enabled") && !(gms || analytics)), "ad ID independent policy");
                check(flag(after, "firebase_messaging_auto_init_enabled") == !gms, "FCM startup policy");
                check(countStringNamedElements(changed, "com.google.firebase.components:com.google.firebase.messaging.FirebaseMessagingRegistrar")
                        == (gms ? 0 : 1), "FCM registrar policy");
                check(countStringNamedElements(changed, "com.google.firebase.components:com.google.firebase.analytics.connector.internal.AnalyticsConnectorRegistrar")
                        == 1, "unrelated Firebase registrar retained");
                check(countStringNamedElements(changed, "com.google.firebase.components:com.google.mlkit.vision.barcode.internal.BarcodeRegistrar")
                        == 1, "embedded barcode registrar retained");
                if (gms) {
                    check("0:18".equals(after.get("activity:com.google.mlkit.vision.codescanner.internal.GmsBarcodeScanningDelegateActivity")
                            .get("enabled")), "only GMS scanner activity disabled");
                    byte[] tampered = changed.clone();
                    int enabled = attributeOffset(tampered, "com.google.mlkit.vision.codescanner.internal.GmsBarcodeScanningDelegateActivity", "enabled");
                    Spotify89BinaryUtil.put32(tampered, enabled + 16, -1);
                    rejects(() -> AbrpGooglePolicyUtil.verifyManifest(tampered, true, analytics), "re-enabled scanner rejected");
                }
                Files.write(output.resolve("manifest-" + mask + ".bin"), changed);
            }
            byte[] malformed = manifest.clone(); Spotify89BinaryUtil.put32(malformed, 4, malformed.length - 4);
            rejects(() -> AbrpGooglePolicyUtil.patchManifest(malformed, true, false), "malformed XML rejected");
            byte[] resourceTamper = manifest.clone();
            int stringIndex = Spotify89BinaryUtil.parsePool(manifest, 8).strings.indexOf("enabled");
            int resources = 8 + Spotify89BinaryUtil.parsePool(manifest, 8).size;
            Spotify89BinaryUtil.put32(resourceTamper, resources + 8 + stringIndex * 4, 0x0101000f);
            rejects(() -> AbrpGooglePolicyUtil.patchManifest(resourceTamper, true, false), "wrong enabled resource ID rejected");
    }

    private static byte[] read(ZipFile zip, String name) throws Exception { ZipEntry entry = zip.getEntry(name); return zip.getInputStream(entry).readAllBytes(); }
    private static int resourceEnd(byte[] bytes) {
        int p = 8 + Spotify89BinaryUtil.parsePool(bytes, 8).size;
        return p + Spotify89BinaryUtil.i32(bytes, p + 4);
    }
    private static Map<String, Map<String, String>> applicationEntries(byte[] bytes) {
        java.util.List<String> strings = Spotify89BinaryUtil.parsePool(bytes, 8).strings;
        Map<String, Map<String, String>> entries = new LinkedHashMap<>();
        int depth = 0;
        for (int p = resourceEnd(bytes); p < bytes.length; p += Spotify89BinaryUtil.i32(bytes, p + 4)) {
            int type = Spotify89BinaryUtil.u16(bytes, p);
            if (type == 0x0102) {
                if (depth == 2) {
                    String tag = strings.get(Spotify89BinaryUtil.i32(bytes, p + 20));
                    Map<String, String> attrs = new LinkedHashMap<>(); String name = null;
                    int count = Spotify89BinaryUtil.u16(bytes, p + 28), start = p + 16 + Spotify89BinaryUtil.u16(bytes, p + 24);
                    for (int n = 0; n < count; n++) {
                        int a = start + n * 20, ns = Spotify89BinaryUtil.i32(bytes, a), raw = Spotify89BinaryUtil.i32(bytes, a + 8);
                        String attr = strings.get(Spotify89BinaryUtil.i32(bytes, a + 4));
                        if (ns >= 0 && ANDROID.equals(strings.get(ns))) {
                            int value = Spotify89BinaryUtil.i32(bytes, a + 16), valueType = bytes[a + 15] & 255;
                            String text = raw >= 0 ? strings.get(raw) : valueType == 3 ? strings.get(value) : value + ":" + valueType;
                            attrs.put(attr, text); if ("name".equals(attr)) name = text;
                        }
                    }
                    if (name != null && entries.put(tag + ":" + name, attrs) != null) throw new AssertionError("duplicate application name " + name);
                }
                depth++;
            } else if (type == 0x0103) depth--;
        }
        return entries;
    }
    private static boolean flag(Map<String, Map<String, String>> entries, String key) {
        String value = entries.get("meta-data:" + key).get("value");
        if ("-1:18".equals(value)) return true;
        if ("0:18".equals(value)) return false;
        throw new AssertionError("nonboolean metadata " + value);
    }
    private static int countStringNamedElements(byte[] bytes, String name) {
        java.util.List<String> strings = Spotify89BinaryUtil.parsePool(bytes, 8).strings; int count = 0;
        for (int p = resourceEnd(bytes); p < bytes.length; p += Spotify89BinaryUtil.i32(bytes, p + 4)) {
            if (Spotify89BinaryUtil.u16(bytes, p) != 0x0102) continue;
            int attributes = Spotify89BinaryUtil.u16(bytes, p + 28), start = p + 16 + Spotify89BinaryUtil.u16(bytes, p + 24);
            for (int n = 0; n < attributes; n++) {
                int a = start + n * 20;
                if ("name".equals(strings.get(Spotify89BinaryUtil.i32(bytes, a + 4))) && (bytes[a + 15] & 255) == 3
                        && name.equals(strings.get(Spotify89BinaryUtil.i32(bytes, a + 16)))) count++;
            }
        }
        return count;
    }
    private static int attributeOffset(byte[] bytes, String name, String attribute) {
        java.util.List<String> strings = Spotify89BinaryUtil.parsePool(bytes, 8).strings;
        for (int p = resourceEnd(bytes); p < bytes.length; p += Spotify89BinaryUtil.i32(bytes, p + 4)) {
            if (Spotify89BinaryUtil.u16(bytes, p) != 0x0102) continue;
            int attributes = Spotify89BinaryUtil.u16(bytes, p + 28), start = p + 16 + Spotify89BinaryUtil.u16(bytes, p + 24);
            boolean match = false; int found = -1;
            for (int n = 0; n < attributes; n++) {
                int a = start + n * 20; String key = strings.get(Spotify89BinaryUtil.i32(bytes, a + 4));
                if ("name".equals(key) && (bytes[a + 15] & 255) == 3 && name.equals(strings.get(Spotify89BinaryUtil.i32(bytes, a + 16)))) match = true;
                if (attribute.equals(key)) found = a;
            }
            if (match && found >= 0) return found;
        }
        throw new AssertionError("attribute not found " + name + "/" + attribute);
    }
    private static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }
    private static void rejects(Checked code, String message) throws Exception {
        checks++;
        try { code.run(); } catch (IllegalArgumentException expected) { return; }
        throw new AssertionError(message);
    }
    @FunctionalInterface private interface Checked { void run() throws Exception; }
}
