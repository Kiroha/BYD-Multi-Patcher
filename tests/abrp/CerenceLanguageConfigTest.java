package com.bydmultipatcher.abrp;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Exercises the shared production contract, including strict asset round trips. */
public final class CerenceLanguageConfigTest {
    public static void main(String[] args) throws Exception {
        for (String tag : CerenceLanguageConfig.tags()) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
                zip.putNextEntry(new ZipEntry(CerenceLanguageConfig.ZIP_ENTRY));
                zip.write(CerenceLanguageConfig.encode(tag));
                zip.closeEntry();
            }
            try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
                if (!CerenceLanguageConfig.ZIP_ENTRY.equals(zip.getNextEntry().getName())) throw new AssertionError();
                if (!tag.equals(CerenceLanguageConfig.read(zip))) throw new AssertionError(tag);
            }
            if (CerenceLanguageConfig.label(tag).isEmpty()) throw new AssertionError(tag);
        }
        for (String invalid : new String[]{"", "fr", "fr-CA", "fr_FR", "FR-fr", "en-AU", "fr-FR\n", "fr-FR-extra", "x".repeat(100)}) {
            try {
                CerenceLanguageConfig.read(new ByteArrayInputStream(invalid.getBytes(StandardCharsets.UTF_8)));
                throw new AssertionError("Accepted invalid config: " + invalid);
            } catch (IllegalArgumentException | IOException expected) {}
        }
        try {
            CerenceLanguageConfig.encode(null);
            throw new AssertionError("Accepted null tag");
        } catch (IllegalArgumentException expected) {}
        if (!"fr-FR".equals(CerenceLanguageConfig.DEFAULT_TAG)) throw new AssertionError();
        String[] tags = CerenceLanguageConfig.tags();
        tags[0] = "bad";
        if (!"fr-FR".equals(CerenceLanguageConfig.tags()[0])) throw new AssertionError("Mutable catalog");
        System.out.println("Cerence configuration and ZIP asset round trips passed");
    }
}
