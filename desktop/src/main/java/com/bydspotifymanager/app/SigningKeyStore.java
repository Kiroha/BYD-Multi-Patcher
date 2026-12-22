package com.bydspotifymanager.app;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

/** A per-user desktop key, kept outside the application and never shipped in a release. */
final class SigningKeyStore {
    static final class KeyMaterial {
        final PrivateKey privateKey;
        final X509Certificate certificate;
        KeyMaterial(PrivateKey key, X509Certificate cert) { privateKey = key; certificate = cert; }
    }

    private SigningKeyStore() {}

    static Path configDirectory() {
        String override = System.getProperty("byd.patcher.configDir");
        if (override != null && !override.trim().isEmpty()) return Paths.get(override).toAbsolutePath();
        String appData = System.getenv("LOCALAPPDATA");
        if (isWindows() && appData != null && !appData.trim().isEmpty()) {
            return Paths.get(appData, "BYD Multi Patcher");
        }
        return Paths.get(System.getProperty("user.home"), ".byd-multi-patcher");
    }

    static synchronized KeyMaterial getOrCreate() throws Exception {
        Path directory = configDirectory();
        Files.createDirectories(directory);
        restrict(directory, true);
        Path lockPath = directory.resolve("signing.lock");
        try (FileChannel channel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             FileLock ignored = channel.lock()) {
            restrict(lockPath, false);
            Path credentials = directory.resolve("signing.properties");
            Path storeFile = directory.resolve("signing.p12");
            Properties settings = new Properties();
            if (Files.exists(credentials)) {
                try (InputStream in = Files.newInputStream(credentials)) { settings.load(in); }
            } else {
                if (Files.exists(storeFile)) throw new IllegalStateException(
                        "Signing password file is missing. Restore signing.properties alongside signing.p12; the existing key was preserved.");
                byte[] random = new byte[32];
                new SecureRandom().nextBytes(random);
                settings.setProperty("password", Base64.getUrlEncoder().withoutPadding().encodeToString(random));
                Path pending = Files.createTempFile(directory, "credentials-", ".tmp");
                try {
                    restrict(pending, false);
                    try (OutputStream out = Files.newOutputStream(pending)) {
                        settings.store(out, "Private local APK signing credentials. Keep with signing.p12 for future updates.");
                    }
                    Files.move(pending, credentials, StandardCopyOption.ATOMIC_MOVE);
                } finally { Files.deleteIfExists(pending); }
            }
            restrict(credentials, false);
            String password = settings.getProperty("password");
            if (password == null || password.length() < 16) throw new IllegalStateException("Invalid local signing credentials.");
            if (!Files.exists(storeFile)) generate(directory, storeFile, password);
            restrict(storeFile, false);
            KeyStore store = KeyStore.getInstance("PKCS12");
            char[] secret = password.toCharArray();
            try (InputStream in = Files.newInputStream(storeFile)) { store.load(in, secret); }
            PrivateKey key = (PrivateKey) store.getKey(BuildConfigData.KEY_ALIAS, secret);
            X509Certificate certificate = (X509Certificate) store.getCertificate(BuildConfigData.KEY_ALIAS);
            java.util.Arrays.fill(secret, '\0');
            if (key == null || certificate == null) throw new IllegalStateException("Local signing key unavailable.");
            return new KeyMaterial(key, certificate);
        }
    }

    private static void generate(Path directory, Path storeFile, String password) throws Exception {
        Path keytool = Paths.get(System.getProperty("java.home"), "bin", isWindows() ? "keytool.exe" : "keytool");
        if (!Files.isRegularFile(keytool)) throw new IllegalStateException("The bundled Java runtime is missing keytool.");
        Path pending = directory.resolve("signing-new-" + java.util.UUID.randomUUID() + ".p12");
        Path output = Files.createTempFile(directory, "keytool-", ".log");
        restrict(output, false);
        try {
            ProcessBuilder builder = new ProcessBuilder(keytool.toString(), "-genkeypair", "-noprompt",
                    "-storetype", "PKCS12", "-keystore", pending.toString(),
                    "-storepass:env", "BYD_PATCH_LOCAL_KEY_PASSWORD", "-alias", BuildConfigData.KEY_ALIAS,
                    "-keyalg", "RSA", "-keysize", "2048", "-validity", "9125",
                    "-dname", "CN=BYD Multi Patcher Desktop Local Key");
            builder.environment().put("BYD_PATCH_LOCAL_KEY_PASSWORD", password);
            Process process = builder.redirectErrorStream(true).redirectOutput(output.toFile()).start();
            if (!process.waitFor(60, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                process.waitFor(5, TimeUnit.SECONDS);
                throw new IllegalStateException("Timed out generating the local APK signing key.");
            }
            if (process.exitValue() != 0) throw new IllegalStateException("Could not generate local signing key: "
                    + new String(Files.readAllBytes(output), java.nio.charset.StandardCharsets.UTF_8));
            restrict(pending, false);
            Files.move(pending, storeFile, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(output);
            Files.deleteIfExists(pending);
        }
    }

    private static boolean isWindows() { return System.getProperty("os.name", "").startsWith("Windows"); }

    private static void restrict(Path path, boolean directory) throws Exception {
        if (Files.getFileStore(path).supportsFileAttributeView("posix")) {
            EnumSet<PosixFilePermission> permissions = EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE);
            if (directory) permissions.add(PosixFilePermission.OWNER_EXECUTE);
            Files.setPosixFilePermissions(path, permissions);
        } else {
            AclFileAttributeView acl = Files.getFileAttributeView(path, AclFileAttributeView.class);
            if (acl != null) {
                acl.setAcl(Collections.singletonList(AclEntry.newBuilder().setType(AclEntryType.ALLOW)
                        .setPrincipal(acl.getOwner()).setPermissions(EnumSet.allOf(AclEntryPermission.class)).build()));
            }
        }
    }
}
