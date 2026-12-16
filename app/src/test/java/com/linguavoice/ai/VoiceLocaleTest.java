package com.linguavoice.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Locale;

import org.junit.Test;

public class VoiceLocaleTest {
    private static int rank(String wanted, String voice) {
        return VoiceLocale.rank(Locale.forLanguageTag(wanted), Locale.forLanguageTag(voice));
    }

    @Test public void preferMalaysianEnglishThenNeighbouringAccent() {
        assertTrue(rank("en-MY", "en-MY") > rank("en-MY", "en-SG"));
        assertTrue(rank("en-MY", "en-SG") > rank("en-MY", "en-US"));
        assertTrue(rank("en-MY", "en-US") > 0);
    }

    @Test public void malayAndIndonesianAreDistinct() {
        assertTrue(rank("ms-MY", "ms-MY") > rank("ms-MY", "ms-SG"));
        assertTrue(rank("ms-MY", "msa-MY") > 0);
        assertEquals(-1, rank("ms-MY", "id-ID"));
    }

    @Test public void malaysianMandarinAllowsSimplifiedMandarinAliases() {
        assertTrue(rank("zh-MY", "zh-MY") > rank("zh-MY", "zh-CN"));
        assertTrue(rank("zh-MY", "cmn-CN") > rank("zh-MY", "zh-TW"));
        assertTrue(rank("zh-MY", "zh-Hans-SG") > 0);
    }

    @Test public void mandarinDoesNotPlayCantonese() {
        assertEquals(-1, rank("zh-MY", "yue-MY"));
        assertEquals(-1, rank("zh-TW", "zh-Hant-HK"));
        assertEquals(-1, rank("cmn-CN", "zh-MO"));
    }

    @Test public void cantoneseDoesNotPlayMandarin() {
        assertEquals(-1, rank("yue-MY", "zh-MY"));
        assertEquals(-1, rank("yue-HK", "zh-TW"));
        assertEquals(-1, rank("zh-HK", "cmn-HK"));
        assertEquals(-1, rank("yue-HK", "zh"));
    }

    @Test public void cantoneseAllowsEngineAliases() {
        assertTrue(rank("yue-HK", "yue-HK") > rank("yue-HK", "zh-HK"));
        assertTrue(rank("yue-MY", "zh-HK") > 0);
        assertTrue(rank("zh-HK", "yue-HK") > 0);
    }

    @Test public void rejectUnknownLanguageAndConflictingScripts() {
        assertEquals(-1, VoiceLocale.rank(Locale.ENGLISH, null));
        assertEquals(-1, VoiceLocale.rank(Locale.ROOT, Locale.ROOT));
        assertEquals(-1, rank("sr-Latn-RS", "sr-Cyrl-RS"));
    }
}
