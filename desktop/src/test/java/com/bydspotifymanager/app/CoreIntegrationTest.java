package com.bydspotifymanager.app;

import com.github.luben.zstd.Zstd;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.imageio.ImageIO;

/** Plain-Java integration checks, also runnable with the bundled native Windows runtime. */
public final class CoreIntegrationTest {
    private static final byte[] WEBP = Base64.getDecoder().decode(
            "UklGRugAAABXRUJQVlA4TNsAAAAvX8AXEBcgFkx256+Vn5AgxWSzYsEU7w6w+Q+o/gA5tt26zRssUQr6UT8oBUsM2hQIPDrfZUT/JwAfmFVGqZaQna2ijrqp4SImOqvxyGcyyZlNajnwjZxyY6daH3wnXey0y511RbzkDHkFQ1/JsDtFBeAcuREcvZEcu1Hn53meU30BZ8nnxWCp31+y7P8mWPr9OUs+Dyx8geTYjeDoDefIDXAAIBl2Jxj6coa8wMCl3FkXO+18Jx12OObGTr6REzYY5swmPpMJZhjHRGeYYBkn3SA7w74DM6sMHwgA");
    private static int passed;

    public static void main(String[] args) throws Exception {
        if (args.length == 2 && "--key-fingerprint".equals(args[0])) {
            System.setProperty("byd.patcher.configDir", args[1]);
            System.out.print(Base64.getEncoder().encodeToString(SigningKeyStore.getOrCreate().certificate.getEncoded()));
            return;
        }
        Path root = Files.createTempDirectory("byd-core-tests-");
        String previous = System.getProperty("byd.patcher.configDir");
        try {
            System.setProperty("byd.patcher.configDir", root.resolve("local-key").toString());
            targetAndPackagedAssets();
            resourceDimensions();
            webpAndBranding();
            nativeCompression();
            signing(root);
            sourceRejectionAndPreservation(root);
            System.out.println("PASS " + passed + " core integration groups on " + System.getProperty("os.name"));
            System.out.println("Original supported APKM fixtures are not included; profile patching needs those originals.");
        } finally {
            if (previous == null) System.clearProperty("byd.patcher.configDir");
            else System.setProperty("byd.patcher.configDir", previous);
            try (java.util.stream.Stream<Path> paths = Files.walk(root)) {
                for (Path path : (Iterable<Path>) paths.sorted(Collections.reverseOrder())::iterator) Files.deleteIfExists(path);
            }
        }
    }

    private static void targetAndPackagedAssets() throws Exception {
        DesktopPatchService.Options options = new DesktopPatchService.Options();
        PatchEnvironment environment = DesktopPatchService.environment(options);
        check(Arrays.equals(new String[]{"arm64-v8a"}, environment.targetAbis()), "BYD target must not follow the PC CPU");
        check(Locale.FRANCE.equals(environment.targetLocale()), "French France target");
        check(environment.targetDensityDpi() == 320, "Explicit target DPI");
        for (String asset : new String[]{"abrp_direct_hook/classes.dex", "abrp_direct_hook_7112/classes.dex", "abrp_direct_hook_804/classes.dex", "auto_resume/classes.dex", "lhs_hook/classes.dex", "spotify89/ltr_frame.dex"}) {
            try (InputStream input = environment.openAsset(asset)) {
                byte[] header = new byte[8];
                check(input.read(header) == 8 && header[0] == 'd' && header[1] == 'e' && header[2] == 'x', "Packaged DEX " + asset);
            }
        }
        try (InputStream input = environment.openAsset("patches/v16_primary/manifest.json")) {
            check(input.read() == '[', "Legacy delta manifest packaged");
        }
        options.targetAbi = "x86_64";
        options.densityDpi = 480;
        options.localeTag = "de-DE";
        PatchEnvironment changed = DesktopPatchService.environment(options);
        check(changed.targetAbis()[0].equals("x86_64") && changed.targetDensityDpi() == 480
                && changed.targetLocale().equals(Locale.GERMANY), "Target overrides");
        check(environment.targetAbis()[0].equals("arm64-v8a"), "Environment snapshots target settings");
        expectFailure(() -> environment.openAsset("../signing.p12"), "Asset traversal rejected");
        passed++;
    }

    private static void resourceDimensions() {
        float[] values = {12f, 12f, 12f, 0.25f};
        float[] multipliers = {1f / 256, 1f / 32768, 1f / 8388608, 1f / 2147483648f};
        for (int radix = 0; radix < 4; radix++) for (int sign : new int[]{-1, 1}) {
            int mantissa = Math.round(sign * values[radix] / multipliers[radix]);
            int complex = (mantissa & 0xffffff00) | (radix << 4) | 1;
            byte[] xml = dimensionXml(complex);
            check(ResourceScaler.scaleBinaryXml(xml, 1.5f) == 1, "DIMENSION dp radix " + radix);
            int changed = ByteBuffer.wrap(xml).order(ByteOrder.LITTLE_ENDIAN).getInt(60);
            float actual = (changed & 0xffffff00) * multipliers[radix];
            check(Math.abs(actual - sign * values[radix] * 1.5f) < 0.0001f, "Correct signed radix conversion " + radix);
        }
        check(ResourceScaler.scaleBinaryXml(dimensionXml((12 << 8) | 2), 2f) == 1, "SP scaled");
        check(ResourceScaler.scaleBinaryXml(dimensionXml((12 << 8)), 2f) == 0, "PX preserved");
        check(ResourceScaler.scaleBinaryXml(dimensionXml((321 << 8) | 1), 2f) == 0, "Large geometry preserved");
        passed++;
    }

    private static byte[] dimensionXml(int complex) {
        ByteBuffer xml = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN);
        xml.putShort(0, (short) 3); xml.putShort(2, (short) 8); xml.putInt(4, 64);
        xml.putShort(8, (short) 0x102); xml.putShort(10, (short) 16); xml.putInt(12, 56);
        xml.putShort(32, (short) 20); xml.putShort(34, (short) 20); xml.putShort(36, (short) 1);
        xml.putShort(56, (short) 8); xml.put(59, (byte) 5); xml.putInt(60, complex);
        return xml.array();
    }

    private static void webpAndBranding() throws Exception {
        BufferedImage input = ImageIO.read(new ByteArrayInputStream(WEBP));
        check(input != null && input.getWidth() == 96, "Pure Java WebP decoder loaded");
        BufferedImage baseline = IconBrandingUtil.renderPreview(input, 0, false);
        BufferedImage badge = IconBrandingUtil.renderPreview(input, 0, true);
        int changed = 0, white = 0;
        for (int y = 0; y < 96; y++) for (int x = 0; x < 96; x++) {
            if (baseline.getRGB(x, y) != badge.getRGB(x, y)) changed++;
            if ((badge.getRGB(x, y) & 0xffffff) == 0xffffff && (badge.getRGB(x, y) >>> 24) > 240) white++;
            check(baseline.getRGB(x, y) == input.getRGB(x, y), "Unchanged hue preserves pixels");
        }
        check(changed > 700 && changed < 1300, "Badge footprint: " + changed);
        check(white > 120 && white < 350, "Plus sign pixel count: " + white);
        BufferedImage shifted = IconBrandingUtil.renderPreview(input, 120, false);
        int before = input.getRGB(20, 40), after = shifted.getRGB(20, 40);
        check((before >>> 24) == (after >>> 24) && before != after, "Hue change retains alpha");
        check(shifted.getRGB(45, 32) == input.getRGB(45, 32), "Greyscale preserved");
        check(IconBrandingUtil.normaliseHue(-30) == 330, "Negative hue normalised");
        byte[] payload = IconBrandingUtil.brandDensityIcon(WEBP, 120, true);
        check(payload[0] == (byte) 137 && payload[1] == 'P', "Portable PNG icon encoding");
        check(ImageIO.read(new ByteArrayInputStream(payload)).getWidth() == 96, "Density icon output decodes");
        BufferedImage adaptive = ImageIO.read(new ByteArrayInputStream(IconBrandingUtil.buildAdaptiveForegroundPng(WEBP, 0, true)));
        check(adaptive.getWidth() == 432 && adaptive.getHeight() == 432, "Adaptive canvas size");
        check((adaptive.getRGB(0, 0) >>> 24) == 0 && (adaptive.getRGB(216, 216) >>> 24) == 255, "Adaptive centering/transparent margins");
        byte[] oldResource = IconBrandingUtil.ADAPTIVE_FOREGROUND_XML.getBytes(StandardCharsets.UTF_8);
        check(new String(IconBrandingUtil.retargetAdaptiveForegroundResource(oldResource), StandardCharsets.UTF_8)
                .equals(IconBrandingUtil.ADAPTIVE_FOREGROUND_PNG), "Adaptive resource path replacement");
        passed++;
    }

    private static void nativeCompression() {
        byte[] source = "portable zstd native-library check".repeat(1000).getBytes(StandardCharsets.UTF_8);
        byte[] compressed = Zstd.compress(source);
        check(Arrays.equals(source, Zstd.decompress(compressed, source.length)), "Zstandard native library works");
        passed++;
    }

    private static void signing(Path root) throws Exception {
        Path unsigned = root.resolve("fixture.apk");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(unsigned))) {
            entry(zip, "AndroidManifest.xml", manifest());
            entry(zip, "assets/fixture.txt", "synthetic APK signing fixture".getBytes(StandardCharsets.UTF_8));
        }
        Path first = root.resolve("first.apk"), second = root.resolve("second.apk");
        ApkSignerUtil.sign(unsigned.toFile(), first.toFile());
        byte[] certificate = SigningKeyStore.getOrCreate().certificate.getEncoded();
        ApkSignerUtil.sign(unsigned.toFile(), second.toFile());
        String fingerprint = DesktopPatchService.verifySameSignature(Arrays.asList(first.toFile(), second.toFile()));
        check(fingerprint.length() == 64, "Signed APKs verify with consistent certificate");
        String javaName = System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java";
        Path java = Path.of(System.getProperty("java.home"), "bin", javaName);
        Path childOutput = root.resolve("key-child.txt");
        Process child = new ProcessBuilder(java.toString(), "-cp", System.getProperty("java.class.path"),
                CoreIntegrationTest.class.getName(), "--key-fingerprint", System.getProperty("byd.patcher.configDir"))
                .redirectErrorStream(true).redirectOutput(childOutput.toFile()).start();
        check(child.waitFor(30, TimeUnit.SECONDS) && child.exitValue() == 0, "Key reload in fresh Java process");
        check(Arrays.equals(certificate, Base64.getDecoder().decode(Files.readString(childOutput).trim())), "Key persists across runs");
        String own = System.getProperty("byd.patcher.configDir");
        Path foreign = root.resolve("foreign.apk");
        try {
            System.setProperty("byd.patcher.configDir", root.resolve("other-local-key").toString());
            ApkSignerUtil.sign(unsigned.toFile(), foreign.toFile());
        } finally { System.setProperty("byd.patcher.configDir", own); }
        expectFailure(() -> DesktopPatchService.verifySameSignature(Arrays.asList(first.toFile(), foreign.toFile())), "Mixed split signatures rejected");
        expectFailure(() -> DesktopPatchService.verifySameSignature(Collections.singletonList(unsigned.toFile())), "Unsigned output rejected");
        passed++;
    }

    private static void sourceRejectionAndPreservation(Path root) throws Exception {
        DesktopPatchService service = new DesktopPatchService();
        Path unsafe = root.resolve("unsafe.apkm");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(unsafe))) {
            entry(zip, "..\\outside.apk", new byte[]{1});
        }
        Path collision = root.resolve("collision.apkm");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(collision))) {
            entry(zip, "base.apk", new byte[]{1});
            entry(zip, "BASE.apk", new byte[]{2});
        }
        try {
            service.validate(collision, DesktopPatchService.Profile.SPOTIFY_91);
            throw new AssertionError("Windows case-insensitive split collision rejected");
        } catch (java.io.IOException expected) {
            check(expected.getMessage().contains("case-colliding"), "Collision preflight runs before profile validation");
        }
        Path device = root.resolve("device-name.apkm");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(device))) {
            entry(zip, "CON.apk", new byte[]{1});
        }
        try {
            service.validate(device, DesktopPatchService.Profile.SPOTIFY_91);
            throw new AssertionError("Windows reserved device name rejected");
        } catch (java.io.IOException expected) {
            check(expected.getMessage().contains("Reserved Windows device"), "Reserved-name preflight runs before extraction");
        }
        byte[] before = Files.readAllBytes(unsafe);
        Path output = Files.createDirectory(root.resolve("outputs"));
        Path sentinel = output.resolve("keep.txt");
        Files.writeString(sentinel, "user data");
        try {
            service.patch(unsafe, output, DesktopPatchService.Profile.ABRP, new DesktopPatchService.Options(), null);
            throw new AssertionError("Windows ZIP traversal rejected");
        } catch (java.io.IOException expected) {
            check(expected.getMessage().contains("Unsafe ZIP entry"), "Traversal preflight runs before profile validation");
        }
        check(Arrays.equals(before, Files.readAllBytes(unsafe)) && Files.readString(sentinel).equals("user data"), "Input and output preserved on rejection");
        try (java.util.stream.Stream<Path> children = Files.list(output)) {
            check(children.count() == 1, "No partial stage published on validation failure");
        }
        for (DesktopPatchService.Profile profile : DesktopPatchService.Profile.values()) {
            Path originalLooking = fakePinnedBundle(root, profile);
            try { service.validate(originalLooking, profile); throw new AssertionError("Fake original must be rejected: " + profile); }
            catch (IllegalArgumentException expected) {
                if (profile != DesktopPatchService.Profile.WAZE) check(expected.getMessage().contains("SHA-256"), "Pinned original hash still enforced for " + profile + ": " + expected.getMessage());
            }
        }
        DesktopPatchService.Options lightMapOptions = new DesktopPatchService.Options();
        check(!lightMapOptions.lightMap, "Light map defaults off independently of Google options");
        lightMapOptions.lightMap = true;
        Path fakeAbrp = fakePinnedBundle(root, DesktopPatchService.Profile.ABRP);
        String abrpBefore = IoUtil.sha256(fakeAbrp.toFile());
        Path lightMapRejected = root.resolve("abrp-light-map-rejected");
        try {
            service.patch(fakeAbrp, lightMapRejected, DesktopPatchService.Profile.ABRP, lightMapOptions, null);
            throw new AssertionError("Light map accepted unverified ABRP source");
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().contains("SHA-256"), "Light map still enforces original source identity");
        }
        check(!Files.exists(lightMapRejected), "ABRP light map rejects before creating output");
        check(abrpBefore.equals(IoUtil.sha256(fakeAbrp.toFile())), "ABRP light map rejection preserves source");
        for (String version : new String[]{"5.24.0.1", "5.25.5.0"}) {
            Path waze = syntheticWazeBundle(root, version);
            String beforeHash = IoUtil.sha256(waze.toFile());
            WazePatchEngine.Validation validation = WazePatchEngine.validateSource(waze.toFile());
            if ("5.24.0.1".equals(version)) {
                check(validation.ok && !validation.tested && !validation.exactPatchProfile,
                        "Synthetic legacy Waze reaches the no-GMS profile guard");
            } else {
                check(!validation.ok && validation.detail.contains("SHA-256"), "Altered latest Waze rejected by exact identity");
            }
            DesktopPatchService.Options options = new DesktopPatchService.Options();
            options.disableGooglePlayServices = true;
            Path rejectedOutput = root.resolve("waze-no-gms-rejected-" + version);
            try {
                service.patch(waze, rejectedOutput, DesktopPatchService.Profile.WAZE, options, null);
                throw new AssertionError("No-GMS accepted unsupported Waze " + version);
            } catch (IllegalArgumentException expected) {
                check(expected.getMessage().contains("5.25.5.0"), "Specific unsupported Waze rejection");
            }
            check(!Files.exists(rejectedOutput), "Waze no-GMS must reject before creating output");
            check(beforeHash.equals(IoUtil.sha256(waze.toFile())), "Waze no-GMS rejection preserves source");
        }
        passed++;
    }

    @SuppressWarnings("unchecked")
    private static Path syntheticWazeBundle(Path root, String version) throws Exception {
        ByteArrayOutputStream base = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(base)) {
            entry(zip, "AndroidManifest.xml", manifest("com.waze", version,
                    "5.25.5.0".equals(version) ? 1030738 : 1030729));
        }
        Field required = WazePatchEngine.class.getDeclaredField("WAZE24_REQUIRED_SPLITS");
        required.setAccessible(true);
        Path bundle = root.resolve("synthetic-waze-" + version + ".apkm");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(bundle))) {
            for (String name : (Set<String>) required.get(null)) {
                entry(zip, name, "base.apk".equals(name) ? base.toByteArray() : new byte[]{1, 2, 3});
            }
        }
        return bundle;
    }

    @SuppressWarnings("unchecked")
    private static Path fakePinnedBundle(Path root, DesktopPatchService.Profile profile) throws Exception {
        Class<?> validator = profile == DesktopPatchService.Profile.ABRP ? AbrpSourceValidator.class
                : profile == DesktopPatchService.Profile.SPOTIFY_91 ? ApkPatchEngine91.class
                : profile == DesktopPatchService.Profile.SPOTIFY_89 ? ApkPatchEngine89.class : WazePatchEngine.class;
        List<String> names;
        if (profile == DesktopPatchService.Profile.ABRP) {
            names = new ArrayList<>(AbrpVersionProfile.VERSION_804.apkNames);
        } else {
            Field requiredField = validator.getDeclaredField(
                    profile == DesktopPatchService.Profile.WAZE ? "WAZE24_REQUIRED_SPLITS" : "REQUIRED_SPLITS");
            requiredField.setAccessible(true);
            names = new ArrayList<>((Set<String>) requiredField.get(null));
            if (profile != DesktopPatchService.Profile.WAZE) {
                Field countField = validator.getDeclaredField("EXPECTED_APKM_APK_COUNT");
                countField.setAccessible(true);
                int count = countField.getInt(null);
                while (names.size() < count) names.add("split_config.fixture" + names.size() + ".apk");
            }
        }
        Path bundle = root.resolve(profile + ".apkm");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(bundle))) {
            for (String name : names) entry(zip, name, new byte[]{1, 2, 3});
            if (profile == DesktopPatchService.Profile.ABRP) entry(zip, "info.json",
                    ("{\"pname\":\"" + BuildConfigData.ABRP_PACKAGE + "\",\"release_version\":\""
                            + BuildConfigData.ABRP_SUPPORTED_VERSION + "\",\"versioncode\":" + BuildConfigData.ABRP_SUPPORTED_VERSION_CODE + "}").getBytes(StandardCharsets.UTF_8));
        }
        return bundle;
    }

    /** Small valid binary Android manifest, with no dependency on any proprietary APK. */
    private static byte[] manifest() throws Exception {
        return manifest("com.example.patchfixture", null, 0);
    }

    private static byte[] manifest(String packageName, String versionName, int versionCode) throws Exception {
        String[] strings = versionName == null ? new String[]{"manifest", "package", packageName, "application"}
                : new String[]{"manifest", "package", packageName, "application", "versionName", versionName, "versionCode"};
        int attributes = versionName == null ? 1 : 3;
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        int[] offsets = new int[strings.length];
        for (int i = 0; i < strings.length; i++) {
            offsets[i] = data.size();
            byte[] bytes = strings[i].getBytes(StandardCharsets.UTF_8);
            data.write(strings[i].length()); data.write(bytes.length); data.write(bytes); data.write(0);
        }
        while ((data.size() & 3) != 0) data.write(0);
        int poolSize = 28 + strings.length * 4 + data.size();
        ByteBuffer pool = ByteBuffer.allocate(poolSize).order(ByteOrder.LITTLE_ENDIAN);
        pool.putShort((short) 1).putShort((short) 28).putInt(poolSize).putInt(strings.length).putInt(0).putInt(256)
                .putInt(28 + strings.length * 4).putInt(0);
        for (int offset : offsets) pool.putInt(offset);
        pool.put(data.toByteArray());
        ByteBuffer xml = ByteBuffer.allocate(8 + poolSize + 36 + attributes * 20 + 36 + 24 + 24).order(ByteOrder.LITTLE_ENDIAN);
        xml.putShort((short) 3).putShort((short) 8).putInt(xml.capacity()).put(pool.array());
        startElement(xml, 0, attributes);
        xml.putInt(-1).putInt(1).putInt(2).putShort((short) 8).put((byte) 0).put((byte) 3).putInt(2);
        if (versionName != null) {
            xml.putInt(-1).putInt(4).putInt(5).putShort((short) 8).put((byte) 0).put((byte) 3).putInt(5);
            xml.putInt(-1).putInt(6).putInt(-1).putShort((short) 8).put((byte) 0).put((byte) 0x10).putInt(versionCode);
        }
        startElement(xml, 3, 0); endElement(xml, 3); endElement(xml, 0);
        return xml.array();
    }

    private static void startElement(ByteBuffer out, int name, int attributes) {
        out.putShort((short) 0x102).putShort((short) 16).putInt(36 + attributes * 20).putInt(1).putInt(-1)
                .putInt(-1).putInt(name).putShort((short) 20).putShort((short) 20).putShort((short) attributes)
                .putShort((short) 0).putShort((short) 0).putShort((short) 0);
    }

    private static void endElement(ByteBuffer out, int name) {
        out.putShort((short) 0x103).putShort((short) 16).putInt(24).putInt(1).putInt(-1).putInt(-1).putInt(name);
    }

    private static void entry(ZipOutputStream zip, String name, byte[] bytes) throws Exception {
        zip.putNextEntry(new ZipEntry(name)); zip.write(bytes); zip.closeEntry();
    }

    private static void check(boolean result, String description) {
        if (!result) throw new AssertionError(description);
    }

    private static void expectFailure(Action action, String description) throws Exception {
        try { action.run(); } catch (Exception expected) { return; }
        throw new AssertionError(description);
    }

    private interface Action { void run() throws Exception; }
}
