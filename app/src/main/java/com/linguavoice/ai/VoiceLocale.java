package com.linguavoice.ai;

import java.util.Locale;

/** Compare voice locales without ever falling back to the phone's default language. */
final class VoiceLocale {
    private VoiceLocale() {}

    // Some engines advertise their Cantonese voices as zh-HK or zh-MO.
    private static String language(Locale locale) {
        switch (locale.getLanguage()) {
            case "zh":
            case "zho":
            case "chi":
                String region = locale.getCountry();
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

        String region = voice.getCountry();
        if (target.equals(voice)) return 5;
        if (region.equals(target.getCountry())) return 4;
        if (target.getCountry().equals("MY")) {
            if (region.equals("SG")) return 3;
            if (language.equals("cmn") && region.equals("CN")) return 2;
            if (language.equals("en") && region.equals("GB")) return 2;
            if (language.equals("yue") && region.equals("HK")) return 2;
        }
        return 1;
    }
}
