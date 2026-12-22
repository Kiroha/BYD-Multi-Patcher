package com.iternio.abrpapp.aivi;

import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;

/** Standalone regression: run with the production selector, no Android runtime needed. */
public final class CerenceVoiceSelectorTest {
    public static final class Framework {
        private final boolean accepts;
        private String appliedVoiceId;
        Framework(boolean accepts) { this.accepts = accepts; }
        public boolean setTtsVoiceId(String id) { appliedVoiceId = id; return accepts; }
    }

    public static final class InstalledVoice {
        private final Object language;
        private final String id;
        InstalledVoice(Object language, String id) { this.language = language; this.id = id; }
        public Object getLanguage() { return language; }
        public String getVoiceId() { return id; }
    }

    public static void main(String[] args) throws Exception {
        // Actual OTA voice_config name/language and Vocalizer header metadata:
        // French / FRF / fr-FR, Audrey-Ml, embedded-pro 2.0.0.
        String audrey = "frf_audrey-ml_embedded-pro_2-0-0_female";
        for (String language : new String[]{"French", "FRF", "frf"}) {
            expect(audrey, CerenceVoiceSelector.chooseVoiceId(Arrays.asList(
                    new InstalledVoice("American English", "enu_zoe-ml_embedded-pro_2-2-2_female"),
                    new InstalledVoice("FrenchCanadian", "canadian"),
                    new InstalledVoice(language, audrey)), Locale.FRANCE));
        }
        // These names/codes and explicit regions are paired in the supplied firmware headers.
        String[][] oem = {{"fr-FR", "French", "FRF"}, {"en-US", "American English", "ENU"},
                {"de-DE", "German", "GED"}, {"es-ES", "Spanish", "SPE"},
                {"it-IT", "Italian", "ITI"}, {"pt-PT", "Portuguese", "PTP"}};
        for (String[] row : oem) {
            for (String language : new String[]{row[1], row[2], row[1].toLowerCase(Locale.ROOT)}) {
                expect("installed-id", CerenceVoiceSelector.chooseVoiceId(Collections.singletonList(
                        new InstalledVoice(language, "installed-id")), Locale.forLanguageTag(row[0])));
            }
        }
        for (String language : new String[]{"FrenchCanadian", "French Canadian", "FRC", "fr-CA", "French-France-unknown"}) {
            expect(null, CerenceVoiceSelector.chooseVoiceId(Collections.singletonList(
                    new InstalledVoice(language, audrey)), Locale.FRANCE));
        }
        for (String[] wrongRegion : new String[][]{{"en-GB", "American English"}, {"en-GB", "ENU"},
                {"pt-BR", "Portuguese"}, {"pt-BR", "PTP"}, {"fr-CA", "French"}, {"fr-CA", "FRF"}}) {
            expect(null, CerenceVoiceSelector.chooseVoiceId(Collections.singletonList(
                    new InstalledVoice(wrongRegion[1], "wrong-region")), Locale.forLanguageTag(wrongRegion[0])));
        }
        for (Object language : new Object[]{"fr-FR", "fr_FR", "fra-FRA", "fre-FRA", "FR-fr", Locale.FRANCE}) {
            InstalledVoice french = new InstalledVoice(language, "installed-france-voice");
            String result = CerenceVoiceSelector.chooseVoiceId(Arrays.asList(
                    new InstalledVoice("en-US", "english"),
                    new InstalledVoice("fr-CA", "canadian"), french), Locale.FRANCE);
            expect("installed-france-voice", result);
        }
        for (Object language : new Object[]{"fr", "fra", "fre", "fr-CA", "fra-CAN", "fr-BE", "en-US",
                "fr-FR-extra", "fr-FRAUD", null, Locale.CANADA_FRENCH, Locale.FRENCH}) {
            expect(null, CerenceVoiceSelector.chooseVoiceId(Collections.singletonList(
                    new InstalledVoice(language, "must-not-be-selected")), Locale.FRANCE));
        }
        expect(null, CerenceVoiceSelector.chooseVoiceId(null, Locale.FRANCE));
        expect(null, CerenceVoiceSelector.chooseVoiceId(Collections.emptyList(), Locale.FRANCE));
        expect(null, CerenceVoiceSelector.chooseVoiceId(Arrays.asList(null, new Object(),
                new InstalledVoice("fr-FR", null), new InstalledVoice("fr-FR", " ")), Locale.FRANCE));
        expect("valid", CerenceVoiceSelector.chooseVoiceId(Arrays.asList(new Object(),
                new InstalledVoice("fr-FR", ""), new InstalledVoice("fra-FRA", "valid")), Locale.FRANCE));
        String[][] metadata = {{"fr-FR", "fra-FRA", "fre-FRA"}, {"en-US", "eng-USA"},
                {"en-GB", "eng-GBR"}, {"de-DE", "deu-DEU", "ger-DEU"}, {"es-ES", "spa-ESP"},
                {"it-IT", "ita-ITA"}, {"pt-PT", "por-PRT"}, {"pt-BR", "por-BRA"}};
        for (String[] variants : metadata) {
            Locale requested = Locale.forLanguageTag(variants[0]);
            for (Object language : new Object[]{variants[1], requested, variants[0].replace('-', '_')}) {
                expect("chosen", CerenceVoiceSelector.chooseVoiceId(Arrays.asList(
                        new InstalledVoice("en-AU", "wrong-region"), new InstalledVoice("fr-CA", "wrong-region-fr"),
                        new InstalledVoice(language, "chosen")), requested));
            }
        }
        for (String[] regions : new String[][]{{"pt-PT", "por-BRA"}, {"pt-BR", "por-PRT"}, {"en-GB", "eng-USA"}, {"en-US", "eng-GBR"}}) {
            expect(null, CerenceVoiceSelector.chooseVoiceId(Collections.singletonList(new InstalledVoice(regions[1], "wrong-region")), Locale.forLanguageTag(regions[0])));
        }
        expect(null, CerenceVoiceSelector.chooseVoiceId(Collections.singletonList(new InstalledVoice("de-DE-extra", "bad")), Locale.GERMANY));
        expect(null, CerenceVoiceSelector.chooseVoiceId(Collections.singletonList(new InstalledVoice("fr-FR", "bad")), Locale.FRENCH));
        expect("fr-FR", CerenceVoiceSelector.oemLocale("French").toLanguageTag());
        expect("en-US", CerenceVoiceSelector.oemLocale(" enu ").toLanguageTag());
        if (CerenceVoiceSelector.oemLocale("fra-FRA") != null) throw new AssertionError("ISO metadata is not an OEM name");
        String inventory = CerenceVoiceSelector.describe(Collections.singletonList(
                new InstalledVoice("fra-CAN", "canadian")));
        if (!inventory.contains("canadian language=fra-CAN")) throw new AssertionError(inventory);
        Framework accepted = new Framework(true);
        CerenceVoiceSelector.activateVoiceId(accepted, audrey);
        expect(audrey, accepted.appliedVoiceId);
        Framework rejected = new Framework(false);
        try {
            CerenceVoiceSelector.activateVoiceId(rejected, audrey);
            throw new AssertionError("Rejected voice was reported as active");
        } catch (IllegalStateException expected) {
            if (!expected.getMessage().contains(audrey)) throw expected;
            expect(audrey, rejected.appliedVoiceId);
        }
        System.out.println("Cerence regional voice selection regression passed");
    }

    private static void expect(String expected, String actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("Expected " + expected + ", got " + actual);
        }
    }
}
