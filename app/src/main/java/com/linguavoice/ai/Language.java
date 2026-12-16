package com.linguavoice.ai;

import org.json.JSONException;
import org.json.JSONObject;

final class Language {
    final String label, code, locale, cloudVoice;

    Language(JSONObject item) throws JSONException {
        label = item.getString("label");
        code = item.getString("code");
        locale = item.getString("locale");
        cloudVoice = item.getString("cloudVoice");
    }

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

    @Override public String toString() { return label; }
}
