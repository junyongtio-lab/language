package com.linguavoice.ai;

import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

final class Language {
    final String label, code, locale, cloudVoice, keywords;

    Language(JSONObject item) throws JSONException {
        label = item.getString("label");
        code = item.getString("code");
        locale = item.getString("locale");
        cloudVoice = item.getString("cloudVoice");
        keywords = item.optString("keywords", "");
    }

    // Hokkien and Teochew share a macrolanguage tag, but require separate phrase indexes.
    static boolean isDialect(String code) {
        return switch (code) {
            case "nan-x-hokkien", "nan-x-teochew", "hak", "hnm" -> true;
            default -> false;
        };
    }

    boolean dialect() { return isDialect(code); }

    String name() {
        return label.split(" \\(", 2)[0];
    }

    String region() {
        if ("ms-MY".equals(locale)) return "Malaysia";
        int start = label.indexOf('(');
        return start < 0 ? locale : label.substring(start + 1, label.length() - 1);
    }

    // TranslateLanguage accepts base language identifiers, not arbitrary BCP-47 tags.
    String modelCode() {
        return switch (code) {
            case "zh-CN", "zh-TW" -> "zh";
            case "fil" -> "tl";
            case "fr-FR", "fr-CA" -> "fr";
            case "pt-PT", "pt-BR" -> "pt";
            default -> code;
        };
    }

    String recognitionFallback() {
        return switch (locale) {
            case "yue-MY" -> "yue-HK";
            case "zh-MY" -> "zh-CN";
            case "en-MY" -> "en-GB";
            case "ta-MY" -> "ta-IN";
            default -> null;
        };
    }

    boolean localSpeech() {
        return switch (locale) {
            case "zh-MY", "yue-MY", "ms-MY", "en-MY" -> true;
            default -> false;
        };
    }

    // Prefer the selected Malaysian locale, then a nearby locale of the same language.
    // Only switch on a recognizer's explicit support report or language error.
    List<String> recognitionLocales(List<String> advertised) {
        String fallback = recognitionFallback();
        List<String> preferred = switch (locale) {
            case "zh-MY" -> Arrays.asList(locale, "zh-SG", fallback);
            case "en-MY" -> Arrays.asList(locale, "en-SG", fallback, "en-US");
            default -> fallback == null ? Arrays.asList(locale) : Arrays.asList(locale, fallback);
        };
        if (!localSpeech() || advertised.isEmpty()) return preferred;
        List<String> detected = new ArrayList<>();
        for (String tag : preferred) {
            Locale target = Locale.forLanguageTag(tag);
            String regionalAlias = null;
            for (String candidate : advertised) {
                if (candidate == null) continue;
                Locale match = Locale.forLanguageTag(candidate.replace('_', '-'));
                if (target.equals(match)) {
                    regionalAlias = tag;
                    break;
                }
                if (regionalAlias == null && VoiceLocale.rank(target, match) >= 4) {
                    regionalAlias = match.toLanguageTag();
                }
            }
            if (regionalAlias != null) detected.add(regionalAlias);
        }
        // Incomplete support data is common. Never turn a missing report into a language switch.
        return detected.isEmpty() ? preferred : detected;
    }

    // Hints only. The recognizer can ignore them and the selected input language stays fixed.
    ArrayList<String> speechHints() {
        ArrayList<String> hints = new ArrayList<>();
        if (!localSpeech()) return hints;
        hints.addAll(Arrays.asList("Kuala Lumpur", "KL Sentral", "Petaling Jaya", "Penang",
                "Bukit Bintang", "Johor Bahru", "Kota Kinabalu", "Kuching", "MRT", "LRT",
                "Touch 'n Go", "DuitNow", "ringgit", "sen", "nasi lemak", "teh tarik",
                "kopi O", "roti canai", "mamak", "tapau", "makan", "kurang manis", "boleh lah"));
        switch (locale) {
            case "zh-MY" -> hints.addAll(Arrays.asList("吉隆坡", "槟城", "新山", "令吉",
                    "仙", "打包", "少甜", "椰浆饭", "嘛嘛档", "巴刹", "轻快铁"));
            case "yue-MY" -> hints.addAll(Arrays.asList("吉隆坡", "檳城", "新山", "令吉",
                    "打包", "少甜", "椰漿飯", "嘛嘛檔", "巴剎", "幾多錢", "喺邊度", "唔該", "食咗飯未"));
            case "en-MY" -> hints.addAll(Arrays.asList("can lah", "can or not", "pay by QR", "no need"));
            case "ms-MY" -> hints.addAll(Arrays.asList("terima kasih", "nak bungkus",
                    "boleh tak", "tak nak", "berapa harga", "bayar guna QR", "kat mana"));
        }
        return hints;
    }

    @Override public String toString() { return dialect() ? label + " · Phrases" : label; }
}
