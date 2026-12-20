package com.linguavoice.ai;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;

import static org.junit.Assert.*;

public class DialectTest {
    private static final String HOK = "nan-x-hokkien", TEO = "nan-x-teochew";
    private static String asset(String name) throws Exception {
        return new String(Files.readAllBytes(Paths.get("src/main/assets", name + ".json")), StandardCharsets.UTF_8);
    }
    private static PhraseBook book() throws Exception {
        return new PhraseBook(asset("phrases"), asset("demo"), asset("aliases"), new JSONArray(asset("dialects")));
    }

    @Test public void eachPhraseAndAlternateSpellingWorksInBothDirections() throws Exception {
        PhraseBook b = book();
        JSONArray dialects = new JSONArray(asset("dialects"));
        assertEquals(4, dialects.length());
        for (int i = 0; i < dialects.length(); i++) {
            JSONObject d = dialects.getJSONObject(i);
            String code = d.getString("code");
            JSONObject entries = d.getJSONObject("phrases");
            assertTrue(entries.length() >= 40);
            for (Iterator<String> keys = entries.keys(); keys.hasNext();) {
                String en = keys.next();
                JSONObject row = entries.getJSONObject(en);
                String text = row.getString("text");
                JSONArray aliases = row.getJSONArray("aliases");
                for (String other : new String[]{"en", "zh-CN", "ms", "yue"}) {
                    String expected = b.lookup(en, "en", other);
                    assertNotNull(expected);
                    assertEquals(expected, b.lookup(text, code, other));
                    assertEquals(text, b.lookup(expected, other, code));
                    for (int n = 0; n < aliases.length(); n++) {
                        assertEquals(en, expected, b.lookup(aliases.getString(n), code, other));
                    }
                }
            }
        }
    }

    @Test public void codesAreNeverPassedToCloudOrToMandarinModels() throws Exception {
        Language en = new Language(new JSONArray(asset("languages")).getJSONObject(1));
        Gateway gateway = new Gateway("https://example.invalid", "T".repeat(32));
        JSONArray dialects = new JSONArray(asset("dialects"));
        for (int i = 0; i < dialects.length(); i++) {
            Language d = new Language(dialects.getJSONObject(i));
            assertTrue(d.dialect());
            assertEquals("", d.cloudVoice);
            assertNull(d.recognitionFallback());
            assertFalse(LocalModels.supports(d, en));
            assertFalse(LocalModels.supports(en, d));
            assertThrows(IllegalArgumentException.class, () -> gateway.translate("test", d, en));
            assertThrows(IllegalArgumentException.class, () -> gateway.translate("test", en, d));
        }
    }

    @Test public void dialectsShareMeaningsWithoutSharingTheirInputIndexes() throws Exception {
        PhraseBook b = book();
        assertEquals("Le ho!", b.lookup("LU-HO!", HOK, TEO));
        assertEquals("Lu ho!", b.lookup("Le ho!", TEO, HOK));
        assertEquals("Dhu hho!", b.lookup("Ngi hau!", "hak", "hnm"));
        assertEquals("Kam sia.", b.lookup("Dia dia.", "hnm", HOK));
        assertEquals("How much is this?", b.lookup("Chit le kui lui?", HOK, "en"));
        assertNull(b.lookup("Chit le kui lui?", TEO, "en"));
        assertTrue(b.search("hnm", "hak", "eaten").contains("Dhu zia bui la vo?"));
        assertNull(b.lookup("Dhu zia bui", "hnm", "hak"));
        assertNull(b.lookup("A longer sentence that happens to say Hello", "en", "hnm"));
        assertTrue(b.examples("fr", "hak").isEmpty());
    }

    @Test public void clipsAreScopedToTheExactDialectAndText() throws Exception {
        PhraseBook b = book();
        assertEquals("hak_do1_cia4.mp3", b.bundledAudio("hak", "Do cia."));
        assertNull(b.bundledAudio(HOK, "Do cia."));
        assertNull(b.bundledAudio("hak", "Do cia"));
    }

    @Test public void sharedDictionaryDoesNotRetainPersonalText() throws Exception {
        PhraseBook bundled = book();
        PhraseBook first = new PhraseBook(bundled);
        assertTrue(first.addPersonal(TEO, "Test expression", "en", "Test meaning"));
        PhraseBook other = new PhraseBook(bundled);
        assertNull(bundled.lookup("Test expression", TEO, "en"));
        assertNull(other.lookup("Test expression", TEO, "en"));
        assertEquals("Hello!", other.lookup("Le ho!", TEO, "en"));
    }

    @Test public void personalEntriesStayInTheirPairAndCannotReplaceAliases() throws Exception {
        PhraseBook b = book();
        assertFalse(b.addPersonal(HOK, "Lu ho", "en", "Override"));
        assertFalse(b.addPersonal("en", "Hello", "ms", "Test"));
        assertFalse(b.addPersonal("en", "Empty", "hnm", "?"));
        assertTrue(b.addPersonal(HOK, "Custom A", "en", "Custom B"));
        assertFalse(b.addPersonal("en", "custom b.", HOK, "Another"));
        assertNull(b.lookup("Custom B", "en", TEO));
        assertNull(b.lookup("Custom A", HOK, "ms"));
        PhraseBook restored = book();
        restored.restorePersonal(b.personalJson());
        assertEquals("Custom B", restored.lookup("custom-a!", HOK, "en"));
        assertEquals("Custom A", restored.lookup("Custom B", "en", HOK));
        assertTrue(restored.search(HOK, "en", "CUSTOM B").contains("Custom A"));
        restored.removePersonal(restored.personalMatch("custom b", "en", HOK));
        assertNull(restored.lookup("Custom A", HOK, "en"));
        restored.restorePersonal("malformed");
        assertEquals("Lu ho!", restored.lookup("Hello", "en", HOK));
    }
}
