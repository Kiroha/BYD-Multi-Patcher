package com.bydspotifymanager.app;

import com.android.apksig.ApkVerifier;
import com.bydmultipatcher.abrp.CerenceLanguageConfig;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Desktop orchestration around the production Android app's shared patch engines. */
public final class DesktopPatchService {
    public enum Profile { ABRP, SPOTIFY_91, SPOTIFY_89, WAZE }
    public enum FontPreset { STOCK, MODERATE, LARGE }

    public static final class Options {
        public String targetAbi = "arm64-v8a";
        public int densityDpi = 320;
        public String localeTag = "fr-FR";
        public boolean secondary;
        public String appName = "SpotifyPlus";
        public float scaleFactor = 1.4f;
        public boolean bydLayout = true;
        public boolean playerLeft;
        public boolean autoResume = true;
        public boolean optimise = true;
        public int iconHue;
        public boolean iconBadge;
        public FontPreset fontPreset = FontPreset.MODERATE;
        public boolean rightPanel;
        public boolean preventPortrait = true;
        public boolean directBydBattery = true;
        public boolean autoDayNightDefault = true;
        public boolean nativeBydTts = true;
        public String cerenceLanguageTag = "fr-FR";
        public boolean disableGooglePlayServices;
        public boolean disableGoogleAnalytics;
        public boolean lightMap;
        public boolean allowForceFallback;
        public boolean enableEvFeatures;
        public boolean removeMicrophoneButton = true;
    }

    public static final class Result {
        public final Path directory;
        public final Path archive;
        public final List<Path> apks;
        public final String certificateSha256;

        private Result(Path directory, Path archive, List<Path> apks, String certificateSha256) {
            this.directory = directory;
            this.archive = archive;
            this.apks = Collections.unmodifiableList(new ArrayList<>(apks));
            this.certificateSha256 = certificateSha256;
        }
    }

    public DesktopPatchService() {}

    /** Returns the production validator's detail; an invalid source always throws. */
    public String validate(Path input, Profile profile) throws Exception {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(profile, "profile");
        checkContainer(input);
        switch (profile) {
            case ABRP: {
                AbrpSourceValidator.Validation validation = AbrpSourceValidator.validateSource(input.toFile());
                requireValid(validation.ok, validation.detail);
                return validation.detail;
            }
            case SPOTIFY_91: {
                ApkPatchEngine91.Validation validation = ApkPatchEngine91.validateSource(input.toFile());
                requireValid(validation.ok, validation.detail);
                return validation.detail;
            }
            case SPOTIFY_89: {
                ApkPatchEngine89.Validation validation = ApkPatchEngine89.validateSource(input.toFile());
                requireValid(validation.ok, validation.detail);
                return validation.detail;
            }
            case WAZE: {
                WazePatchEngine.Validation validation = WazePatchEngine.validateSource(input.toFile());
                requireValid(validation.ok, validation.detail);
                return validation.detail;
            }
            default: throw new IllegalArgumentException("Unknown patch profile.");
        }
    }

    /** Publishes one new directory only after patching and checking every output signature. */
    public Result patch(Path input, Path outputDirectory, Profile profile, Options options,
                        Consumer<String> log) throws Exception {
        Objects.requireNonNull(outputDirectory, "outputDirectory");
        Objects.requireNonNull(options, "options");
        Consumer<String> progress = log == null ? message -> {} : log;
        PatchEnvironment environment = environment(options);
        if (profile == Profile.ABRP && options.nativeBydTts) CerenceLanguageConfig.requireTag(options.cerenceLanguageTag);
        if (profile == Profile.WAZE && !"arm64-v8a".equals(options.targetAbi)) {
            throw new IllegalArgumentException("The Waze BYD profile supports only the arm64-v8a vehicle target.");
        }
        progress.accept(validate(input, profile));
        if (profile == Profile.ABRP && (options.disableGooglePlayServices || options.disableGoogleAnalytics || options.lightMap)) {
            AbrpSourceValidator.Validation source = AbrpSourceValidator.validateSource(input.toFile());
            if ((options.disableGooglePlayServices || options.disableGoogleAnalytics)
                    && (!source.ok || !AbrpGoogleHermesPatch.supports(source.profile))) {
                throw new IllegalArgumentException("Les options Google nécessitent le bundle ABRP 7.1.12 ou 8.0.4 vérifié.");
            }
            if (options.lightMap && (!source.ok || !AbrpPerformanceHermesPatch.supports(source.profile))) {
                throw new IllegalArgumentException("La carte allégée nécessite le bundle ABRP 7.1.12 vérifié (ABRP 8.0.4 a sa propre option de carte basse définition).");
            }
        }
        if (profile == Profile.WAZE && options.disableGooglePlayServices) {
            WazePatchEngine.Validation source = WazePatchEngine.validateSource(input.toFile());
            if (!source.ok || !source.tested || !source.exactPatchProfile
                    || !BuildConfigData.WAZE_LATEST_VERSION.equals(source.versionName)
                    || source.versionCode != BuildConfigData.WAZE_LATEST_VERSION_CODE) {
                throw new IllegalArgumentException("La compatibilité sans Google Play Services nécessite Waze 5.25.5.0 vérifié.");
            }
        }
        Path destination = outputDirectory.toAbsolutePath().normalize();
        Files.createDirectories(destination);
        Path pending = Files.createTempDirectory(destination, ".byd-patch-");
        boolean published = false;
        try {
            // Engines may recreate this directory. They never receive the input's parent or the
            // user-selected output directory, so their cleanup cannot remove unrelated files.
            Path apkDirectory = pending.resolve("apks");
            List<File> patched;
            switch (profile) {
                case ABRP:
                    patched = AbrpInstallEngine.prepareInstallBundle(environment, input.toFile(), apkDirectory.toFile(),
                            options.directBydBattery, options.autoDayNightDefault, options.nativeBydTts,
                            options.cerenceLanguageTag, options.disableGooglePlayServices, options.disableGoogleAnalytics, options.lightMap, progress::accept);
                    break;
                case SPOTIFY_91:
                    patched = ApkPatchEngine91.buildSignedBundle(environment, input.toFile(), apkDirectory.toFile(),
                            options.secondary, options.appName, options.scaleFactor, options.bydLayout,
                            options.playerLeft, options.autoResume, false, options.iconHue, options.iconBadge, progress::accept);
                    if (options.optimise) {
                        ProfileMetadataUtil.createMatchingDmFromEmbeddedProfile(apkDirectory.resolve("base.apk").toFile(),
                                apkDirectory.resolve("base.dm").toFile());
                    }
                    break;
                case SPOTIFY_89:
                    patched = ApkPatchEngine89.buildSignedBundle(environment, input.toFile(), apkDirectory.toFile(),
                            options.secondary, options.appName, Spotify89ResourceUtil.FontPreset.valueOf(options.fontPreset.name()),
                            options.rightPanel, options.preventPortrait, options.autoResume, false, options.iconHue,
                            options.iconBadge, progress::accept);
                    break;
                case WAZE:
                    patched = WazePatchEngine.buildSignedBundle(environment, input.toFile(), apkDirectory.toFile(),
                            options.allowForceFallback, false, options.enableEvFeatures, options.removeMicrophoneButton,
                            options.disableGooglePlayServices, false, progress::accept);
                    break;
                default: throw new IllegalArgumentException("Unknown patch profile.");
            }
            String fingerprint = verifySameSignature(patched);
            progress.accept("Signatures vérifiées pour les " + patched.size() + " APK · SHA-256 certificat " + fingerprint);
            String stem = profile.name().toLowerCase(Locale.ROOT) + "-byd-"
                    + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
                    + "-" + java.util.UUID.randomUUID().toString().substring(0, 8);
            String archiveName = stem + ".apks";
            archive(apkDirectory, pending.resolve(archiveName), patched);
            writeInstallFiles(pending, profile, fingerprint, options);
            Path completed = destination.resolve(stem);
            try { Files.move(pending, completed, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException ignored) { Files.move(pending, completed); }
            published = true;
            List<Path> outputs = new ArrayList<>();
            for (File apk : patched) outputs.add(completed.resolve("apks").resolve(apk.getName()));
            progress.accept("Patch terminé : " + completed);
            return new Result(completed, completed.resolve(archiveName), outputs, fingerprint);
        } finally {
            if (!published) deleteTree(pending);
        }
    }

    static PatchEnvironment environment(Options options) {
        if (!Arrays.asList("arm64-v8a", "armeabi-v7a", "x86", "x86_64").contains(options.targetAbi)) {
            throw new IllegalArgumentException("Unknown target ABI: " + options.targetAbi);
        }
        if (options.densityDpi < 72 || options.densityDpi > 1000) throw new IllegalArgumentException("Target DPI must be between 72 and 1000.");
        Locale locale = Locale.forLanguageTag(options.localeTag == null ? "" : options.localeTag);
        if (locale.getLanguage().isEmpty()) throw new IllegalArgumentException("Choose a valid target language tag, such as fr-FR.");
        if (!Float.isFinite(options.scaleFactor) || options.scaleFactor < 0.5f || options.scaleFactor > 3f) {
            throw new IllegalArgumentException("Font scale must be between 0.5 and 3.");
        }
        Objects.requireNonNull(options.fontPreset, "fontPreset");
        final String targetAbi = options.targetAbi;
        final int density = options.densityDpi;
        return new PatchEnvironment() {
            @Override public InputStream openAsset(String path) throws IOException {
                if (path.startsWith("/") || path.contains("..") || path.contains("\\")) throw new IOException("Invalid asset path.");
                InputStream stream = DesktopPatchService.class.getResourceAsStream("/patch-assets/" + path);
                if (stream == null) throw new IOException("Missing packaged patch asset: " + path);
                return stream;
            }
            @Override public String[] targetAbis() { return new String[]{targetAbi}; }
            @Override public int targetDensityDpi() { return density; }
            @Override public Locale targetLocale() { return locale; }
        };
    }

    /** Reject Windows traversal and duplicate entry ambiguities before any engine extracts files. */
    private static void checkContainer(Path input) throws IOException {
        if (!Files.isRegularFile(input)) throw new IOException("Source APKM file not found: " + input);
        try (ZipFile bundle = new ZipFile(input.toFile())) {
            Set<String> names = new HashSet<>();
            for (Enumeration<? extends ZipEntry> entries = bundle.entries(); entries.hasMoreElements();) {
                String name = entries.nextElement().getName();
                if (!names.add(name.toLowerCase(Locale.ROOT))) throw new IOException("Duplicate or case-colliding ZIP entry: " + name);
                if (name.indexOf('\\') >= 0 || name.indexOf(':') >= 0 || name.startsWith("/")
                        || Arrays.asList(name.split("/")).contains("..")) {
                    throw new IOException("Unsafe ZIP entry: " + name);
                }
                if (name.toLowerCase(Locale.ROOT).endsWith(".apk") && !name.contains("/")
                        && !name.matches("[A-Za-z0-9_][A-Za-z0-9_.-]*\\.apk")) {
                    throw new IOException("Invalid APK split name: " + name);
                }
                if (name.toLowerCase(Locale.ROOT).endsWith(".apk") && !name.contains("/")
                        && name.matches("(?i)(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(?:\\..*)?")) {
                    throw new IOException("Reserved Windows device name in APK split: " + name);
                }
            }
        }
    }

    static String verifySameSignature(List<File> apks) throws Exception {
        if (apks.isEmpty()) throw new IOException("No signed APK was generated.");
        String expected = fingerprint(SigningKeyStore.getOrCreate().certificate);
        for (File apk : apks) {
            ApkVerifier.Result verification = new ApkVerifier.Builder(apk).setMinCheckedPlatformVersion(24).build().verify();
            if (!verification.isVerified()) throw new IOException("APK signature verification failed for " + apk.getName() + ": " + verification.getErrors());
            List<X509Certificate> certificates = verification.getSignerCertificates();
            if (certificates.size() != 1 || !expected.equals(fingerprint(certificates.get(0)))) {
                throw new IOException("Inconsistent signing certificate for " + apk.getName());
            }
        }
        return expected;
    }

    private static String fingerprint(X509Certificate certificate) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded());
        StringBuilder result = new StringBuilder();
        for (byte value : digest) result.append(String.format(Locale.ROOT, "%02x", value & 255));
        return result.toString();
    }

    private static void archive(Path directory, Path archive, List<File> apks) throws IOException {
        List<Path> files = new ArrayList<>();
        for (File apk : apks) files.add(apk.toPath());
        if (Files.isRegularFile(directory.resolve("base.dm"))) files.add(directory.resolve("base.dm"));
        try (OutputStream out = Files.newOutputStream(archive); ZipOutputStream zip = new ZipOutputStream(out)) {
            for (Path file : files) {
                zip.putNextEntry(new ZipEntry(file.getFileName().toString()));
                Files.copy(file, zip);
                zip.closeEntry();
            }
        }
    }

    private static void writeInstallFiles(Path directory, Profile profile, String fingerprint, Options options) throws IOException {
        String readme = "BYD Multi Patcher Windows - " + profile + "\r\n\r\n"
                + "Cible : " + options.targetAbi + " / " + options.densityDpi + " DPI / " + options.localeTag + "\r\n"
                + "Installez TOUS les APK du dossier apks ensemble ; base.apk seul est incomplet.\r\n"
                + "Avec Android Platform Tools dans PATH : connectez la voiture en ADB, puis lancez install.cmd.\r\n"
                + "Le fichier .apks est une archive ZIP des APK signes, pour un installateur de split APK.\r\n"
                + "L'optimisation base.dm facultative est conservee dans l'archive ; install.cmd installe les APK.\r\n"
                + "Certificat SHA-256 : " + fingerprint + "\r\n\r\n"
                + "Signature locale : " + SigningKeyStore.configDirectory() + "\r\n"
                + "Sauvegardez signing.p12 ET signing.properties pour conserver les mises a jour.\r\n"
                + "La signature PC differe de celle generee sur Android. Une installation existante avec\r\n"
                + "une autre signature ne peut pas etre mise a jour directement ; sauvegardez ses donnees.\r\n";
        if (profile == Profile.ABRP) {
            readme += "\r\nCarte ABRP standard sans batiments 3D : " + options.lightMap + "\r\n"
                    + "Si activee : styles ABRP standard jour/nuit uniquement ; perspective et guidage conserves.\r\n"
                    + "Styles satellite/personnalises inchanges. Gain de fluidite a mesurer sur la voiture.\r\n";
        }
        if (profile == Profile.WAZE) {
            readme += "\r\nCompatibilite BYD sans Google Play Services : " + options.disableGooglePlayServices + "\r\n"
                    + "Si activee : connexion Google native, push Firebase et identifiant publicitaire Google desactives.\r\n"
                    + "Localisation Android native automatique sur Waze 5.25.5.0.\r\n"
                    + "SDK Firebase partages et controles d'integrite serveur conserves.\r\n";
        }
        Files.write(directory.resolve("README.txt"), readme.getBytes(StandardCharsets.UTF_8));
        String command = "@echo off\r\nsetlocal DisableDelayedExpansion\r\ncd /d \"%~dp0apks\"\r\n"
                + "where adb >nul 2>nul\r\nif errorlevel 1 (echo ADB introuvable. Installez Android Platform Tools et ajoutez-le au PATH. & pause & exit /b 1)\r\n"
                + "adb install-multiple -r *.apk\r\nif errorlevel 1 (echo Installation en echec. Consultez le message ADB ci-dessus. & pause & exit /b 1)\r\n"
                + "echo Installation terminee.\r\npause\r\n";
        // cmd.exe does not expand *.apk for external programs; enumerate explicitly in a
        // PowerShell argument array while retaining paths containing spaces.
        command = command.replace("adb install-multiple -r *.apk", "powershell -NoProfile -Command \"$files = @(Get-ChildItem -LiteralPath . -Filter '*.apk' | ForEach-Object { $_.FullName }); & adb install-multiple -r @files; exit $LASTEXITCODE\"");
        Files.write(directory.resolve("install.cmd"), command.getBytes(StandardCharsets.UTF_8));
    }

    private static void requireValid(boolean valid, String detail) {
        if (!valid) throw new IllegalArgumentException(detail);
    }

    private static void deleteTree(Path root) throws IOException {
        Files.walkFileTree(root, new SimpleFileVisitor<Path>() {
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.delete(file); return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path dir, IOException error) throws IOException {
                if (error != null) throw error;
                Files.delete(dir); return FileVisitResult.CONTINUE;
            }
        });
    }
}
