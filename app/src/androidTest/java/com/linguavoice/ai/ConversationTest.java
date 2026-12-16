package com.linguavoice.ai;

import static org.junit.Assert.*;

import android.Manifest;
import android.widget.EditText;
import android.widget.Switch;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.rule.GrantPermissionRule;
import org.json.JSONArray;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.InputStream;

/** Exercise the real Activity, listeners, assets, routing and buttons with scripted ASR/TTS boundaries. */
@RunWith(AndroidJUnit4.class)
public class ConversationTest {
    @Rule public GrantPermissionRule mic = GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO);

    private static final class Script extends Microphone {
        String locale;
        Listener callback;
        Script(MainActivity app) { super(app); }
        @Override boolean available() { return true; }
        @Override void start(Language language, Listener listener) {
            locale = language.locale;
            callback = listener;
            callback.update("Listening");
        }
    }

    private static final class Speech implements SpeechOutput {
        String spoken, locale;
        @Override public void speak(String text, String tag, Runnable done, Runnable failed) {
            spoken = text;
            locale = tag;
            done.run();
        }
        @Override public void playMp3(byte[] audio, Runnable done, Runnable failed) { fail("Unexpected network voice"); }
        @Override public void stop() {}
        @Override public void close() {}
    }

    private static Speech useSpeech(MainActivity app) {
        app.voice.close();
        Speech speech = new Speech();
        app.voice = speech;
        ((Switch)app.findViewById(R.id.automatic)).setChecked(true);
        return speech;
    }

    private static String text(MainActivity app, int id) {
        return ((TextView)app.findViewById(id)).getText().toString();
    }

    @Test public void speakThenReplyInMalaysianMandarinAndEnglish() {
        try (ActivityScenario<MainActivity> scene = ActivityScenario.launch(MainActivity.class)) {
            scene.onActivity(app -> {
                Speech speech = useSpeech(app);
                Script script = new Script(app);
                app.microphone = script;
                app.findViewById(R.id.speak).performClick();
                assertEquals("zh-MY", script.locale);
                script.callback.heard("你好，请问这个多少钱？");
                assertEquals("Hello, how much is this?", text(app, R.id.result));
                assertEquals(text(app, R.id.result), speech.spoken);
                assertEquals("en-MY", speech.locale);
                app.findViewById(R.id.reply).performClick();
                assertEquals("en-MY", script.locale);
                script.callback.heard("It costs twenty ringgit");
                assertEquals("这个要二十令吉。", text(app, R.id.result));
                assertEquals(text(app, R.id.result), speech.spoken);
                assertEquals("zh-MY", speech.locale);
                app.findViewById(R.id.speak).performClick();
                assertEquals("zh-MY", script.locale);
            });
        }
    }

    @Test public void cantoneseAndMalayHaveSeparateVoices() {
        try (ActivityScenario<MainActivity> scene = ActivityScenario.launch(MainActivity.class)) {
            scene.onActivity(app -> {
                Speech speech = useSpeech(app);
                Script script = new Script(app);
                app.microphone = script;
                try (InputStream data = app.getAssets().open("languages.json")) {
                    JSONArray rows = new JSONArray(Gateway.read(data, 1_000_000));
                    Language yue = new Language(rows.getJSONObject(2));
                    Language ms = new Language(rows.getJSONObject(3));
                    Language zh = new Language(rows.getJSONObject(0));
                    assertTrue(LocalModels.supports(zh, ms));
                    assertFalse(LocalModels.supports(yue, ms));
                    app.selectPair(yue, ms);
                } catch (Exception e) { throw new AssertionError(e); }
                app.findViewById(R.id.speak).performClick();
                assertEquals("yue-MY", script.locale);
                script.callback.heard("請問洗手間喺邊度？");
                assertEquals("Tumpang tanya, di mana tandas?", speech.spoken);
                assertEquals("ms-MY", speech.locale);
                app.findViewById(R.id.reply).performClick();
                script.callback.heard("Dua puluh ringgit");
                assertEquals("二十令吉。", speech.spoken);
                assertEquals("yue-MY", speech.locale);
                ((EditText)app.findViewById(R.id.input)).setText("Lima ratus tujuh belas.");
                app.findViewById(R.id.translate).performClick();
                assertTrue(text(app, R.id.status).contains("cloud gateway"));
                assertEquals("", text(app, R.id.result));
            });
        }
    }

    @Test public void editReplaySwapAndClear() {
        try (ActivityScenario<MainActivity> scene = ActivityScenario.launch(MainActivity.class)) {
            scene.onActivity(app -> {
                Speech speech = useSpeech(app);
                Switch auto = app.findViewById(R.id.automatic);
                auto.setChecked(false);
                app.findViewById(R.id.swap).performClick();
                EditText input = app.findViewById(R.id.input);
                input.setText("Good morning");
                app.findViewById(R.id.translate).performClick();
                assertEquals("早安！", text(app, R.id.result));
                assertNull(speech.spoken);
                app.findViewById(R.id.play).performClick();
                assertEquals("早安！", speech.spoken);
                input.setText("Hello!");
                assertEquals("", text(app, R.id.result));
                assertFalse(app.findViewById(R.id.play).isEnabled());
                app.findViewById(R.id.sample).performClick();
                assertTrue(text(app, R.id.result).contains("火车站"));
                app.findViewById(R.id.clear).performClick();
                assertEquals("", text(app, R.id.result));
                assertEquals("", text(app, R.id.input));
                auto.setChecked(true);
            });
        }
    }

    @Test public void ignoresLateCallbackAndRecoversFromError() {
        try (ActivityScenario<MainActivity> scene = ActivityScenario.launch(MainActivity.class)) {
            scene.onActivity(app -> {
                Script script = new Script(app);
                app.microphone = script;
                app.findViewById(R.id.speak).performClick();
                assertFalse(app.findViewById(R.id.reply).isEnabled());
                Microphone.Listener late = script.callback;
                app.findViewById(R.id.cancel).performClick();
                app.findViewById(R.id.reply).performClick();
                late.heard("你好");
                assertEquals("", text(app, R.id.result));
                script.callback.failed("Busy");
                assertEquals("Busy", text(app, R.id.status));
                assertTrue(app.findViewById(R.id.speak).isEnabled());
            });
        }
    }

    @Test public void typedReplyWithoutSpeechService() {
        try (ActivityScenario<MainActivity> scene = ActivityScenario.launch(MainActivity.class)) {
            scene.onActivity(app -> {
                useSpeech(app);
                app.microphone = new Microphone(app) {
                    @Override boolean available() { return false; }
                };
                app.findViewById(R.id.reply).performClick();
                assertTrue(text(app, R.id.status).contains("Type in English"));
                ((EditText)app.findViewById(R.id.input)).setText("Hello");
                app.findViewById(R.id.translate).performClick();
                assertEquals("你好！", text(app, R.id.result));
            });
        }
    }
}
