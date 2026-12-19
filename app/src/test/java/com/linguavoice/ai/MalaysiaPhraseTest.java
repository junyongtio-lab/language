package com.linguavoice.ai;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.HashSet;
import java.util.List;

import static org.junit.Assert.*;

public class MalaysiaPhraseTest {
    private static final String[] CODES = {"en", "ms", "zh-CN", "yue"};
    private static PhraseBook book;

    private static String asset(String name) throws IOException {
        return new String(Files.readAllBytes(Paths.get("src/main/assets", name + ".json")), StandardCharsets.UTF_8);
    }

    @BeforeClass public static void prepare() throws Exception {
        book = new PhraseBook(asset("phrases"), asset("demo"), asset("aliases"));
    }

    @Test public void recognizerPunctuationAndScripts() {
        assertEquals("Dah makan?", book.lookup(" 食 咗 饭 未 ？！", "yue", "ms"));
        assertEquals("Have you eaten?", book.lookup("你吃了嗎？", "zh-CN", "en"));
        assertEquals("Boleh bayar dengan kod QR?", book.lookup(" CAN PAY by ＱＲ? ", "en", "ms"));
        assertEquals("Can I pay by QR code?", book.lookup("可唔可以掃QR？", "yue", "en"));
    }

    @Test public void localMixesAndSlang() {
        assertEquals("打包。", book.lookup("tapau, please", "en", "zh-CN"));
        assertEquals("Let's eat!", book.lookup("Jom makan!", "ms", "en"));
        assertEquals("拉茶，唔該少甜。", book.lookup("Teh tarik kurang manis", "en", "yue"));
        assertEquals("拉茶，少甜。", book.lookup("Teh tarik 唔該少甜", "yue", "zh-CN"));
        assertEquals("Sure.", book.lookup("Boleh lah", "ms", "en"));
        assertEquals("That's not possible.", book.lookup("Tak boleh lah", "ms", "en"));
    }

    @Test public void noSubstringMatchesOrCrossLanguageLeakage() {
        assertNull(book.lookup("Don't tapau", "en", "ms"));
        assertNull(book.lookup("Can pay by QR or cash?", "en", "ms"));
        assertNull(book.lookup("tapau 2", "ms", "en"));
        assertNull(book.lookup("Tapau", "fr", "en"));
        assertNull(book.lookup("Tapau", "en", "fr"));
        assertNull(book.lookup("Tapa", "en", "ms"));
    }

    @Test public void partialSearchReturnsCanonicalSourceOnceInDisplayOrder() {
        List<String> all = book.examples("yue", "ms");
        assertTrue(all.size() >= 177);
        assertEquals(all, book.search("yue", "ms", "  "));
        assertTrue(book.search("yue", "ms", "食咗").contains("食咗飯未？"));
        assertTrue(book.search("yue", "ms", "dAh MAK").contains("食咗飯未？"));
        List<String> results = book.search("yue", "ms", "TAPAU");
        assertTrue(results.contains("打包。"));
        assertEquals(new HashSet<>(results).size(), results.size());
        all.retainAll(results);
        assertEquals(all, results);
        assertTrue(book.search("yue", "es", "TAPAU").isEmpty());
    }

    @Test public void everyAliasResolvesToItsIntendedPhrase() throws Exception {
        JSONObject aliases = new JSONObject(asset("aliases"));
        for (Iterator<String> it = aliases.keys(); it.hasNext();) {
            String canonical = it.next();
            JSONObject groups = aliases.getJSONObject(canonical);
            for (Iterator<String> keys = groups.keys(); keys.hasNext();) {
                String group = keys.next();
                JSONArray list = groups.getJSONArray(group);
                String[] sources = group.equals("mixed") ? CODES : new String[]{group};
                for (int i = 0; i < list.length(); i++) {
                    String alias = list.getString(i);
                    for (String source : sources) {
                        for (String target : CODES) {
                            if (source.equals(target)) continue;
                            assertEquals(source + " " + alias + " to " + target,
                                    book.lookup(canonical, "en", target), book.lookup(alias, source, target));
                        }
                    }
                }
            }
        }
    }

    @Test public void brokenOrConflictingAliasReferencesFailAtLoad() {
        assertThrows(JSONException.class, () -> new PhraseBook(asset("phrases"), asset("demo"),
                "{\"Missing phrase\":{\"en\":[\"Hi\"]}}"));
        assertThrows(JSONException.class, () -> new PhraseBook(asset("phrases"), asset("demo"),
                "{\"Hello!\":{\"mixed\":[\"Dah makan\"]}}"));
    }
}
