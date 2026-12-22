package com.bydspotifymanager.app;

import com.bydmultipatcher.abrp.CerenceLanguageConfig;
import java.io.File;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.Comparator;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Opt-in real-original regression; proprietary bundles are supplied locally, never committed. */
public final class AbrpOriginalIntegrationTest {
    public static void main(String[] args) throws Exception {
        if (args.length < 2 || args.length > 4) throw new IllegalArgumentException(
                "Supply original ABRP APKM and test output directory [all|mask 0..63] [--keep]");
        int selectedMask = args.length >= 3 && !"all".equals(args[2]) ? Integer.parseInt(args[2]) : -1;
        if (selectedMask < -1 || selectedMask > 63) throw new IllegalArgumentException("Mask must be 0..63 or all");
        boolean keep = args.length == 4 && "--keep".equals(args[3]);
        if (args.length == 4 && !keep) throw new IllegalArgumentException("Unknown option: " + args[3]);
        Path input = Path.of(args[0]);
        Path reports = Files.createDirectories(Path.of(args[1])).toAbsolutePath().normalize();
        // Only descendants of this newly created directory may be removed by this harness.
        Path output = Files.createTempDirectory(reports, "abrp-original-test-");
        // Isolated signing key: never replace the user's desktop signing identity.
        System.setProperty("byd.patcher.configDir", output.resolve("test-signing-key").toString());
        AbrpSourceValidator.Validation source = AbrpSourceValidator.validateSource(input.toFile());
        check(source.ok && source.profile != null, source.detail);
        check(AbrpVersionProfile.find("7.1.8", 5980) == null, "Mixed metadata accepted");
        check(AbrpVersionProfile.find("7.1.9", 6013) == null, "Unknown version accepted");
        rejectSyntheticMetadata(output, "7.1.8", 5980, AbrpVersionProfile.VERSION_718, false, "Expected original ABRP");
        rejectSyntheticMetadata(output, "7.1.9", 6013, AbrpVersionProfile.VERSION_718, false, "Expected original ABRP");
        for (AbrpVersionProfile profile : new AbrpVersionProfile[]{AbrpVersionProfile.VERSION_717,
                AbrpVersionProfile.VERSION_718, AbrpVersionProfile.VERSION_7112, AbrpVersionProfile.VERSION_804}) {
            rejectSyntheticMetadata(output, profile.versionName, profile.versionCode, profile, false, "SHA-256");
            rejectSyntheticMetadata(output, profile.versionName, profile.versionCode, profile, true, "variant mismatch");
        }
        check(source.apkCount == source.profile.apkNames.size(), "Source APK count/profile mismatch");
        // Google options: 7.1.12 and 8.0.4 only; light map: 7.1.12 only.
        boolean googleSupported = AbrpGoogleHermesPatch.supports(source.profile);
        boolean lightMapSupported = AbrpPerformanceHermesPatch.supports(source.profile);
        check(googleSupported == (source.profile == AbrpVersionProfile.VERSION_7112 || source.profile == AbrpVersionProfile.VERSION_804),
                "Google option support gate");
        check(lightMapSupported == (source.profile == AbrpVersionProfile.VERSION_7112), "Light map support gate");
        {
            for (int flags : new int[]{8, 16, 24, 32, 40, 48, 56}) {
                if (((flags & 24) == 0 || googleSupported) && ((flags & 32) == 0 || lightMapSupported)) continue;
                DesktopPatchService.Options unsupported = new DesktopPatchService.Options();
                unsupported.disableGooglePlayServices = (flags & 8) != 0;
                unsupported.disableGoogleAnalytics = (flags & 16) != 0;
                unsupported.lightMap = (flags & 32) != 0;
                Path rejected = output.resolve("unsupported-google-" + flags);
                try {
                    new DesktopPatchService().patch(input, rejected, DesktopPatchService.Profile.ABRP,
                            unsupported, message -> {});
                    throw new AssertionError("Unsupported Google options accepted by desktop service");
                } catch (IllegalArgumentException expected) {
                    check(expected.getMessage().contains("7.1.12"), "Wrong rejection: " + expected);
                }
                check(!Files.exists(rejected), "Desktop rejection created output");
                try {
                    AbrpInstallEngine.prepareInstallBundle(DesktopPatchService.environment(unsupported),
                            input.toFile(), rejected.toFile(), false, false, false, "fr-FR",
                            unsupported.disableGooglePlayServices, unsupported.disableGoogleAnalytics, unsupported.lightMap, null);
                    throw new AssertionError("Unsupported Google options accepted by shared engine");
                } catch (IllegalArgumentException expected) {
                    check(expected.getMessage().contains("7.1.12"), "Wrong engine rejection: " + expected);
                }
                check(!Files.exists(rejected), "Shared engine rejection created output");
            }
        }
        Method verify = AbrpInstallEngine.class.getDeclaredMethod("verifyPatchedBase", File.class,
                boolean.class, boolean.class, boolean.class, String.class, boolean.class, boolean.class, boolean.class);
        verify.setAccessible(true);
        String inputHash = IoUtil.sha256(input.toFile());
        int completed = 0;
        StringBuilder report = new StringBuilder("Original " + source.profile.versionName + " · " + source.detail + "\n");
        int combinations = source.profile == AbrpVersionProfile.VERSION_7112 ? 64
                : source.profile == AbrpVersionProfile.VERSION_804 ? 32 : 8;
        check(selectedMask < combinations, "Option combination is unsupported for " + source.profile.versionName);
        for (int mask = 0; mask < combinations; mask++) {
            if (selectedMask != -1 && selectedMask != mask) continue;
            DesktopPatchService.Options options = new DesktopPatchService.Options();
            options.directBydBattery = (mask & 1) != 0;
            options.autoDayNightDefault = (mask & 2) != 0;
            options.nativeBydTts = (mask & 4) != 0;
            options.cerenceLanguageTag = "fr-FR";
            options.disableGooglePlayServices = (mask & 8) != 0;
            options.disableGoogleAnalytics = (mask & 16) != 0;
            options.lightMap = (mask & 32) != 0;
            DesktopPatchService.Result result = new DesktopPatchService().patch(input, output,
                    DesktopPatchService.Profile.ABRP, options, System.out::println);
            Set<String> expected = new HashSet<>(Arrays.asList("base.apk", "split_config.arm64_v8a.apk",
                    source.profile == AbrpVersionProfile.VERSION_804 ? "split_config.xxhdpi.apk" : "split_config.xhdpi.apk",
                    "split_config.fr.apk", "split_config.en.apk"));
            Set<String> actual = new HashSet<>();
            for (Path apk : result.apks) actual.add(apk.getFileName().toString());
            check(actual.equals(expected), "Unexpected splits: " + actual);
            check(Files.isRegularFile(result.archive), "Missing published archive");
            String installReadme = Files.readString(result.directory.resolve("README.txt"));
            check(installReadme.contains("Carte ABRP standard sans batiments 3D : " + options.lightMap), "Missing light map option metadata");
            check(installReadme.contains("Styles satellite/personnalises inchanges"), "Missing light map scope limitation");
            Path base = result.directory.resolve("apks/base.apk");
            verify.invoke(null, base.toFile(), options.directBydBattery, options.autoDayNightDefault,
                    options.nativeBydTts, "fr-FR", options.disableGooglePlayServices, options.disableGoogleAnalytics, options.lightMap);
            try (ZipFile zip = new ZipFile(base.toFile())) {
                Spotify89ManifestUtil.VersionInfo version = Spotify89ManifestUtil.versionInfo(
                        IoUtil.readAll(zip.getInputStream(zip.getEntry("AndroidManifest.xml"))));
                check(source.profile.versionName.equals(version.name) && source.profile.versionCode == version.code,
                        "Patched APK version changed");
                boolean hookNeeded = options.directBydBattery || options.nativeBydTts;
                ZipEntry hook = zip.getEntry(source.profile.hookDexEntry);
                check((hook != null) == hookNeeded, "Incorrect hook slot presence");
                if (hookNeeded) {
                    try (java.io.InputStream asset = DesktopPatchService.class.getResourceAsStream(
                            "/patch-assets/" + source.profile.hookAsset)) {
                        check(asset != null, "Missing packaged hook asset");
                        check(Arrays.equals(IoUtil.readAll(asset), IoUtil.readAll(zip.getInputStream(hook))),
                                "Wrong runtime hook variant injected");
                    }
                }
                Set<String> expectedDex = new HashSet<>();
                expectedDex.add("classes.dex");
                int originalDexCount = source.profile == AbrpVersionProfile.VERSION_7112 ? 2
                        : source.profile == AbrpVersionProfile.VERSION_804 ? 3 : 7;
                for (int dex = 2; dex <= originalDexCount; dex++) expectedDex.add("classes" + dex + ".dex");
                if (hookNeeded) expectedDex.add(source.profile.hookDexEntry);
                Set<String> actualDex = new HashSet<>();
                for (java.util.Enumeration<? extends ZipEntry> entries = zip.entries(); entries.hasMoreElements();) {
                    String name = entries.nextElement().getName();
                    if (name.matches("classes(?:[2-9][0-9]*)?\\.dex")) actualDex.add(name);
                }
                check(actualDex.equals(expectedDex), "Unexpected DEX topology: " + actualDex);
                ZipEntry locale = zip.getEntry(CerenceLanguageConfig.ZIP_ENTRY);
                check((locale != null) == options.nativeBydTts, "Locale asset presence");
                if (locale != null) check("fr-FR".equals(CerenceLanguageConfig.read(zip.getInputStream(locale))), "Wrong TTS locale");
            }
            String passed = "PASS ABRP " + source.profile.versionName + " options mask=" + mask;
            System.out.println(passed);
            report.append(passed).append('\n');
            Files.writeString(reports.resolve("abrp-" + source.profile.versionName + "-report.txt"), report);
            completed++;
            if (!keep) deleteOwnedResult(output, result.directory);
        }
        check(inputHash.equals(IoUtil.sha256(input.toFile())), "Original bundle changed");
        System.out.println("PASS " + completed + " option combination(s), metadata/split rejection, signatures, splits, DEX, HBC, manifest and locale asset");
        if (!keep) deleteOwnedResult(reports, output);
    }

    private static void rejectSyntheticMetadata(Path output, String version, long code,
            AbrpVersionProfile profile, boolean wrongSplit, String message) throws Exception {
        Path fake = output.resolve("metadata-test.apkm");
        try {
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(fake))) {
                for (String name : profile.apkNames) {
                    // Keep the count unchanged: a wrong language must still be rejected.
                    String entry = wrongSplit && "split_config.fr.apk".equals(name) ? "split_config.zz.apk" : name;
                    zip.putNextEntry(new ZipEntry(entry));
                    zip.write(1); zip.closeEntry();
                }
                zip.putNextEntry(new ZipEntry("info.json"));
                zip.write(("{\"pname\":\"com.iternio.abrpapp\",\"release_version\":\"" + version
                        + "\",\"versioncode\":" + code + "}").getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
            AbrpSourceValidator.Validation validation = AbrpSourceValidator.validateSource(fake.toFile());
            check(!validation.ok && validation.profile == null && validation.detail.contains(message), validation.detail);
        } finally { Files.deleteIfExists(fake); }
    }

    private static void deleteOwnedResult(Path parent, Path owned) throws Exception {
        Path root = parent.toAbsolutePath().normalize();
        Path target = owned.toAbsolutePath().normalize();
        check(target.startsWith(root) && !target.equals(root), "Refusing cleanup outside test directory");
        try (Stream<Path> paths = Files.walk(target)) {
            for (Path path : (Iterable<Path>) paths.sorted(Comparator.reverseOrder())::iterator) Files.delete(path);
        }
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
