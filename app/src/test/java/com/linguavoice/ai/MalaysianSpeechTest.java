package com.linguavoice.ai;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import static org.junit.Assert.*;

public class MalaysianSpeechTest {
    private static Language language(String locale) throws Exception {
        return new Language(new JSONObject().put("label", locale).put("locale", locale)
                .put("code", locale.split("-")[0]).put("cloudVoice", ""));
    }

    @Test public void allPriorityLocalesComeFirstWhenUnknownOrAdvertised() throws Exception {
        for (String local : Arrays.asList("en-MY", "ms-MY", "zh-MY", "yue-MY")) {
            Language selected = language(local);
            assertEquals(local, selected.recognitionLocales(Collections.emptyList()).get(0));
            assertEquals(local, selected.recognitionLocales(Arrays.asList(
                    "en-US", "zh-CN", "yue-HK", "en-SG", "zh-SG", local)).get(0));
        }
    }

    @Test public void prefersAvailableRegionalModelsWithoutMixingDialects() throws Exception {
        List<String> supported = Arrays.asList("zh-CN", "en-US", "zh_Hans_SG", "en-SG", "yue-Hant-HK");
        assertEquals(Arrays.asList("zh-Hans-SG", "zh-CN"),
                language("zh-MY").recognitionLocales(supported));
        assertEquals(Collections.singletonList("yue-Hant-HK"),
                language("yue-MY").recognitionLocales(supported));
        assertEquals(Arrays.asList("en-SG", "en-US"),
                language("en-MY").recognitionLocales(supported));
    }

    @Test public void noKnownAlternativeNeverPicksTheWrongLanguage() throws Exception {
        assertEquals(Arrays.asList("yue-MY", "yue-HK"),
                language("yue-MY").recognitionLocales(Arrays.asList("zh-CN", "zh-TW", "cmn-SG")));
        assertEquals(Collections.singletonList("ms-MY"),
                language("ms-MY").recognitionLocales(Arrays.asList("id-ID", "en-MY")));
        assertEquals(Collections.singletonList("fr-FR"),
                language("fr-FR").recognitionLocales(Collections.singletonList("en-MY")));
    }

    @Test public void explicitCantoneseTagWinsOverEngineAlias() throws Exception {
        assertEquals(Collections.singletonList("yue-HK"), language("yue-MY")
                .recognitionLocales(Arrays.asList("zh-HK", "zh-CN", "yue-HK")));
    }

    @Test public void localHintsIncludeCodeSwitchingAndRegionalSpellings() throws Exception {
        assertTrue(language("zh-MY").speechHints().containsAll(Arrays.asList("吉隆坡", "令吉", "tapau")));
        assertTrue(language("yue-MY").speechHints().containsAll(Arrays.asList("幾多錢", "檳城", "mamak")));
        assertTrue(language("en-MY").speechHints().containsAll(Arrays.asList("can lah", "DuitNow")));
        assertTrue(language("ms-MY").speechHints().containsAll(Arrays.asList("nak bungkus", "KL Sentral")));
        assertTrue(language("en-GB").speechHints().isEmpty());
    }

    @Test public void offlineVoiceSelectionRejectsEvenExactNetworkVoices() {
        Locale target = Locale.forLanguageTag("en-MY");
        assertEquals(-1, VoiceLocale.score(target, target, true, true));
        assertEquals(-1, VoiceLocale.score(target, Locale.forLanguageTag("ms-MY"), false, true));
        assertTrue(VoiceLocale.score(target, target, false, true) > 0);
        assertTrue(VoiceLocale.score(target, target, false, false)
                > VoiceLocale.score(target, target, true, false));
        assertTrue(VoiceLocale.score(target, target, true, false)
                > VoiceLocale.score(target, Locale.forLanguageTag("en-SG"), false, false));
    }

    @Test public void legacyMalaysianVoiceWinsOverOtherRegionsOfSameLanguage() {
        Locale target = Locale.forLanguageTag("ms-MY");
        assertTrue(VoiceLocale.rank(target, new Locale("msa", "MYS"))
                > VoiceLocale.rank(target, Locale.forLanguageTag("ms-SG")));
        assertEquals(-1, VoiceLocale.rank(Locale.forLanguageTag("zh-MY"), new Locale("zho", "HKG")));
        assertTrue(VoiceLocale.rank(Locale.forLanguageTag("yue-MY"), new Locale("zho", "HKG")) > 0);
    }
}
