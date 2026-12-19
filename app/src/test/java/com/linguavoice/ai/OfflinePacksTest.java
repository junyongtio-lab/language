package com.linguavoice.ai;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public class OfflinePacksTest {
    private static Language language(String code) throws Exception {
        return new Language(new JSONObject().put("code", code).put("label", code)
                .put("locale", code).put("cloudVoice", ""));
    }

    @Test public void englishUsesOnlyItsPartnersPackInBothDirections() throws Exception {
        Language english = language("en"), mandarin = language("zh-CN");
        Set<String> empty = Collections.emptySet();
        assertEquals(Collections.singletonList(mandarin), OfflinePacks.needed(english, mandarin, empty));
        assertEquals(Collections.singletonList(mandarin), OfflinePacks.needed(mandarin, english, empty));
        assertTrue(OfflinePacks.needed(english, mandarin, Collections.singleton("zh")).isEmpty());
    }

    @Test public void partiallyPreparedPairRequestsOnlyTheMissingPack() throws Exception {
        Language mandarin = language("zh-CN"), malay = language("ms");
        Set<String> installed = new HashSet<>();
        assertEquals(Arrays.asList(mandarin, malay), OfflinePacks.needed(mandarin, malay, installed));
        installed.add("ms");
        assertEquals(Collections.singletonList(mandarin), OfflinePacks.needed(mandarin, malay, installed));
        installed.add("zh");
        assertTrue(OfflinePacks.needed(malay, mandarin, installed).isEmpty());
    }

    @Test public void noMandarinModelIsSubstitutedForCantonese() throws Exception {
        Language malay = language("ms");
        assertTrue(LocalModels.supports(language("zh-CN"), malay));
        assertFalse(LocalModels.supports(language("yue"), malay));
        assertFalse(LocalModels.supports(malay, language("yue")));
        assertFalse(LocalModels.supports(malay, language("zh-TW")));
    }
}
