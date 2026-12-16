package com.linguavoice.ai;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;

import static org.junit.Assert.*;

public class TranslationTest {
    private static String asset(String filename) throws IOException {
        return new String(Files.readAllBytes(java.nio.file.Paths.get("src/main/assets", filename + ".json")), java.nio.charset.StandardCharsets.UTF_8);
    }

    private static PhraseBook book() throws Exception {
        return new PhraseBook(asset("phrases"), asset("demo"));
    }

    @Test public void everyPhraseTranslatesInEveryDirection() throws Exception {
        PhraseBook book = book();
        JSONArray rows = new JSONArray(asset("phrases"));
        String[] codes = {"zh-CN", "en", "yue", "ms"};
        for (int row = 0; row < rows.length(); row++) {
            JSONObject phrase = rows.getJSONObject(row);
            for (String source : codes) {
                for (String target : codes) {
                    if (!source.equals(target)) assertEquals(phrase.getString(target),
                            book.lookup(phrase.getString(source), source, target));
                }
            }
        }
    }

    @Test public void chinesePunctuationAndRecognitionSpacesAreOptional() throws Exception {
        assertEquals("Hello, how much is this?", book().lookup("你好请问 这个多少钱", "zh-CN", "en"));
        assertEquals("Tumpang tanya, di mana tandas?", book().lookup("請問洗手間喺邊度?", "yue", "ms"));
    }

    @Test public void spokenCaseAndWhitespace() throws Exception {
        assertEquals("这个要二十令吉。", book().lookup(" it  costs twenty RINGGIT ", "en", "zh-CN"));
    }

    @Test public void unknownSentencesNeverReturnCannedAnswers() throws Exception {
        PhraseBook book = book();
        assertNull(book.lookup("hello again", "en", "ms"));
        assertNull(book.lookup("Hello", "en", "it"));
        assertNull(book.lookup("...", "en", "ms"));
    }

    @Test public void demoTranslationsAreRetained() throws Exception {
        JSONObject sample = new JSONObject(asset("demo"));
        assertEquals(sample.getString("ja"), book().lookup(sample.getString("th"), "th", "ja"));
    }

    @Test public void languageAndRecognitionMapping() throws Exception {
        JSONArray langs = new JSONArray(asset("languages"));
        Language mandarin = new Language(langs.getJSONObject(0));
        Language cantonese = new Language(langs.getJSONObject(2));
        assertEquals("zh", mandarin.modelCode());
        assertEquals("zh-CN", mandarin.recognitionFallback());
        assertEquals("yue", cantonese.modelCode());
        assertEquals("yue-HK", cantonese.recognitionFallback());
        assertNull(new Language(langs.getJSONObject(3)).recognitionFallback());
    }

    @Test public void ignoresEmptyRecognizerAlternatives() {
        assertNull(Microphone.bestResult(null));
        assertNull(Microphone.bestResult(Arrays.asList(null, "  ")));
        assertEquals("Hi", Microphone.bestResult(Arrays.asList("", " Hi ", "Bye")));
    }

    @Test public void cloudAccessRequiresAnHttpsOriginAndPrintableToken() {
        String token = "x".repeat(32);
        for (String url : Arrays.asList("", "http://test.example", "https://user@example.com",
                "https://example.com/#bad", "https://example.com?bad", "https://a:70000",
                "https://example.com\\@bad")) {
            assertThrows(IllegalArgumentException.class, () -> new Gateway(url, token));
        }
        for (String bad : Arrays.asList("x", token + " ", token + "\n", token + "ã")) {
            assertThrows(IllegalArgumentException.class, () -> new Gateway("https://test.example", bad));
        }
        assertEquals("https://test.example", new Gateway("https://test.example/", token).address());
    }

    @Test public void serverResponsesAreBounded() throws Exception {
        byte[] bytes = new byte[42];
        assertEquals(42, Gateway.read(new ByteArrayInputStream(bytes), 42).length());
        assertThrows(IOException.class, () -> Gateway.read(new ByteArrayInputStream(bytes), 41));
    }

    @Test public void networkErrorsNeverExposeCredentialsOrTranscripts() {
        assertFalse(Gateway.errorMessage(new IOException("Private sentence")).contains("Private"));
        assertTrue(Gateway.errorMessage(new Gateway.HttpError(401)).contains("token"));
        assertTrue(Gateway.errorMessage(new Gateway.HttpError(429)).contains("limit"));
    }
}
