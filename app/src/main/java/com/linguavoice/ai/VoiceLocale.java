package com.linguavoice.ai;

import java.util.Locale;

/** Compare voice locales without ever falling back to the phone's default language. */
final class VoiceLocale {
    private VoiceLocale() {}

    // Some older Android speech engines still expose ISO 3166 three-letter regions.
    private static String region(Locale locale) {
        return switch (locale.getCountry()) {
            case "MYS" -> "MY";
            case "SGP" -> "SG";
            case "HKG" -> "HK";
            case "MAC" -> "MO";
            case "CHN" -> "CN";
            case "TWN" -> "TW";
            case "GBR" -> "GB";
            default -> locale.getCountry();
        };
    }

    // Some engines advertise their Cantonese voices as zh-HK or zh-MO.
    private static String language(Locale locale) {
        switch (locale.getLanguage()) {
            case "zh":
            case "zho":
            case "chi":
                String region = region(locale);
                return region.equals("HK") || region.equals("MO") ? "yue" : "cmn";
            case "eng": return "en";
            case "msa":
            case "may": return "ms";
            case "tl": return "fil";
            case "no": return "nb";
            default: return locale.getLanguage();
        }
    }

    /** Negative means incompatible. Larger scores indicate better regional matches. */
    static int rank(Locale target, Locale voice) {
        if (target == null || voice == null) return -1;
        String language = language(target);
        if (language.isEmpty() || !language.equals(language(voice))) return -1;
        if (!target.getScript().isEmpty() && !voice.getScript().isEmpty()
                && !target.getScript().equals(voice.getScript())) return -1;

        String region = region(voice);
        if (target.equals(voice)) return 5;
        if (region.equals(region(target))) return 4;
        if (region(target).equals("MY")) {
            if (region.equals("SG")) return 3;
            if (language.equals("cmn") && region.equals("CN")) return 2;
            if (language.equals("en") && region.equals("GB")) return 2;
            if (language.equals("yue") && region.equals("HK")) return 2;
        }
        return 1;
    }

    static int score(Locale target, Locale voice, boolean networkRequired, boolean offline) {
        if (networkRequired && offline) return -1;
        int rank = rank(target, voice);
        if (rank < 0) return -1;
        // Regional match takes priority. At the same rank prefer a local voice.
        return rank * 2 + (networkRequired ? 0 : 1);
    }
}
