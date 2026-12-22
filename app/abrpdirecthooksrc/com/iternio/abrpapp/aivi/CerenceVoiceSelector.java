package com.iternio.abrpapp.aivi;

import java.util.List;
import java.util.Locale;

/** Selects installed voices by Cerence metadata, never by a guessed voice ID. */
final class CerenceVoiceSelector {
    // Vocalizer headers in the supplied BYD OTA pair these language names/codes
    // with an explicit langietf region. Ark returns native metadata verbatim;
    // getLanguage() is not necessarily an ISO/BCP 47 tag.
    private static final String[][] OEM_LANGUAGES = {
            {"fr-FR", "French", "FRF"},
            {"en-US", "American English", "ENU"},
            {"de-DE", "German", "GED"},
            {"es-ES", "Spanish", "SPE"},
            {"it-IT", "Italian", "ITI"},
            {"pt-PT", "Portuguese", "PTP"}
    };

    private CerenceVoiceSelector() {}

    static String chooseVoiceId(List<?> voices, Locale requested) {
        if (voices == null) return null;
        for (Object voice : voices) {
            if (!matches(read(voice, "getLanguage"), requested)) continue;
            Object id = read(voice, "getVoiceId");
            if (id instanceof String && !((String) id).trim().isEmpty()) return (String) id;
        }
        return null;
    }

    /** Maps native Ark metadata such as "French" or "FRF" to its region locale; null when unknown. */
    static Locale oemLocale(String metadata) {
        if (metadata == null) return null;
        String value = metadata.trim();
        for (String[] row : OEM_LANGUAGES) {
            if (row[1].equalsIgnoreCase(value) || row[2].equalsIgnoreCase(value)) return Locale.forLanguageTag(row[0]);
        }
        return null;
    }

    private static boolean matches(Object language, Locale requested) {
        if (requested == null || requested.getLanguage().isEmpty() || requested.getCountry().isEmpty()) return false;
        String[] parts;
        if (language instanceof Locale) {
            Locale locale = (Locale) language;
            parts = new String[]{locale.getLanguage(), locale.getCountry()};
        } else if (language instanceof String) {
            String metadata = ((String) language).trim();
            for (String[] row : OEM_LANGUAGES) {
                if (row[0].equalsIgnoreCase(requested.toLanguageTag())
                        && (row[1].equalsIgnoreCase(metadata) || row[2].equalsIgnoreCase(metadata))) return true;
            }
            parts = metadata.replace('_', '-').split("-", -1);
        } else return false;
        if (parts.length != 2) return false;
        String lang = parts[0].toLowerCase(Locale.ROOT);
        String country = parts[1].toUpperCase(Locale.ROOT);
        String iso3 = requested.getISO3Language();
        boolean languageMatches = lang.equals(requested.getLanguage()) || lang.equals(iso3)
                || ("fra".equals(iso3) && "fre".equals(lang))
                || ("deu".equals(iso3) && "ger".equals(lang));
        return languageMatches && (country.equals(requested.getCountry()) || country.equals(requested.getISO3Country()));
    }

    /** A rejected voice must not leave Ark speaking its previous/default language. */
    static void activateVoiceId(Object framework, String voiceId) throws ReflectiveOperationException {
        Object accepted = framework.getClass().getMethod("setTtsVoiceId", String.class).invoke(framework, voiceId);
        if (!Boolean.TRUE.equals(accepted)) {
            throw new IllegalStateException("Cerence rejected installed voice ID: " + voiceId);
        }
    }

    static String describe(List<?> voices) {
        StringBuilder result = new StringBuilder("[");
        if (voices != null) {
            for (Object voice : voices) {
                if (result.length() > 1) result.append(", ");
                result.append(read(voice, "getVoiceId")).append(" language=").append(read(voice, "getLanguage"));
            }
        }
        return result.append(']').toString();
    }

    private static Object read(Object target, String method) {
        if (target == null) return null;
        try {
            return target.getClass().getMethod(method).invoke(target);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }
}
