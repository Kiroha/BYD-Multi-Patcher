package com.bydspotifymanager.app;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.Adler32;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Opt-in tests of a locally supplied original; test keys and APKs are never distributed. */
public final class WazeOriginalIntegrationTest {
    public static void main(String[] args) throws Exception {
        if (args.length < 2 || args.length > 3) throw new IllegalArgumentException(
                "Supply original Waze APKM, test report directory and optional mask 0..7");
        int selected = args.length == 3 ? Integer.parseInt(args[2]) : -1;
        check(selected >= -1 && selected <= 7, "Mask must be 0..7");
        Path input = Path.of(args[0]);
        Path reports = Files.createDirectories(Path.of(args[1])).toAbsolutePath().normalize();
        Path temporary = Files.createTempDirectory(reports, "waze-original-test-");
        System.setProperty("byd.patcher.configDir", temporary.resolve("test-signing-key").toString());
        WazePatchEngine.Validation source = WazePatchEngine.validateSource(input.toFile());
        check(source.ok && source.tested && source.exactPatchProfile, source.detail);
        String inputHash = IoUtil.sha256(input.toFile());
        Set<String> expected = new HashSet<>();
        try (ZipFile original = new ZipFile(input.toFile())) {
            original.stream().filter(e -> e.getName().endsWith(".apk"))
                    .forEach(e -> expected.add(e.getName()));
        }
        check(expected.size() == source.apkCount, "Source APK count");
        List<String> summary = new ArrayList<>();
        for (int mask = 0; mask < 8; mask++) {
            if (selected >= 0 && mask != selected) continue;
            DesktopPatchService.Options options = new DesktopPatchService.Options();
            options.allowForceFallback = false;
            options.enableEvFeatures = (mask & 1) != 0;
            options.removeMicrophoneButton = (mask & 2) != 0;
            options.disableGooglePlayServices = (mask & 4) != 0;
            List<String> messages = new ArrayList<>();
            DesktopPatchService.Result result = new DesktopPatchService().patch(input, temporary,
                    DesktopPatchService.Profile.WAZE, options, message -> {
                        messages.add(message); System.out.println(message);
                    });
            check(messages.stream().noneMatch(m -> m.contains("FORCE MODE")), "Forced bytes written");
            check(messages.stream().anyMatch(m -> m.contains("patch locations recognised")), "No successful layout verification");
            Set<String> actual = new HashSet<>();
            for (Path apk : result.apks) actual.add(apk.getFileName().toString());
            check(actual.equals(expected), "Missing or unexpected signed splits");
            check(Files.isRegularFile(result.archive), "Missing published archive");
            check(Files.readString(result.directory.resolve("README.txt")).contains(
                    "Compatibilite BYD sans Google Play Services : " + options.disableGooglePlayServices), "No-GMS export metadata");
            try (ZipFile archive = new ZipFile(result.archive.toFile())) {
                Set<String> archived = new HashSet<>();
                archive.stream().filter(e -> e.getName().endsWith(".apk")).forEach(e -> archived.add(e.getName()));
                check(archived.equals(expected), "Exported bundle split set");
            }
            try (ZipFile base = new ZipFile(result.directory.resolve("apks/base.apk").toFile())) {
                Spotify89ManifestUtil.VersionInfo version = Spotify89ManifestUtil.versionInfo(
                        IoUtil.readAll(base.getInputStream(base.getEntry("AndroidManifest.xml"))));
                check(source.versionName.equals(version.name) && source.versionCode == version.code,
                        "Patched APK version changed");
                for (ZipEntry dex : base.stream()
                        .filter(e -> e.getName().matches("classes[0-9]*\\.dex")).toList()) {
                    byte[] bytes;
                    try (InputStream stream = base.getInputStream(dex)) { bytes = IoUtil.readAll(stream); }
                    CRC32 crc = new CRC32(); crc.update(bytes);
                    check(crc.getValue() == dex.getCrc(), "Bad ZIP CRC: " + dex.getName());
                    byte[] signature = MessageDigest.getInstance("SHA-1").digest(
                            java.util.Arrays.copyOfRange(bytes, 32, bytes.length));
                    check(java.util.Arrays.equals(signature, java.util.Arrays.copyOfRange(bytes, 12, 32)), "Bad DEX SHA-1");
                    Adler32 adler = new Adler32(); adler.update(bytes, 12, bytes.length - 12);
                    long stored = (bytes[8] & 255L) | ((bytes[9] & 255L) << 8)
                            | ((bytes[10] & 255L) << 16) | ((bytes[11] & 255L) << 24);
                    check(adler.getValue() == stored, "Bad DEX Adler32");
                }
            }
            check(inputHash.equals(IoUtil.sha256(input.toFile())), "Original bundle changed");
            String passed = "PASS Waze " + source.versionName + " mask=" + mask
                    + " signed splits=" + result.apks.size() + " force=false EV=" + options.enableEvFeatures
                    + " removeMic=" + options.removeMicrophoneButton + " noGms=" + options.disableGooglePlayServices;
            summary.add(passed); System.out.println(passed);
            Files.write(reports.resolve("waze-" + source.versionName + "-report.txt"), summary);
            deleteOwned(temporary, result.directory);
        }
        deleteOwned(reports, temporary);
        System.out.println("PASS Waze original integration, option combinations=" + summary.size());
    }

    private static void deleteOwned(Path parent, Path child) throws Exception {
        Path root = parent.toAbsolutePath().normalize(), owned = child.toAbsolutePath().normalize();
        check(owned.startsWith(root) && !owned.equals(root), "Refusing cleanup outside test directory");
        try (Stream<Path> paths = Files.walk(owned)) {
            for (Path path : (Iterable<Path>) paths.sorted(Comparator.reverseOrder())::iterator) Files.delete(path);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
