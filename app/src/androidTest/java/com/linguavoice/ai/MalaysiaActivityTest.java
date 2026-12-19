package com.linguavoice.ai;

import static org.junit.Assert.*;

import android.Manifest;
import android.view.View;
import android.widget.EditText;
import android.widget.Switch;
import android.widget.TextView;

import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.rule.GrantPermissionRule;

import org.json.JSONArray;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.InputStream;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Real activity and phrase data, with speech boundaries controlled by the test. */
@RunWith(AndroidJUnit4.class)
public class MalaysiaActivityTest {
    @Rule public GrantPermissionRule mic = GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO);

    private static final class Script extends Microphone implements SpeechOutput {
        final BlockingQueue<String> starts;
        Listener listener;
        Runnable completed;
        String spoken, voiceLocale;
        boolean slow, offline;

        Script(MainActivity app, BlockingQueue<String> starts) {
            super(app);
            this.starts = starts;
            app.voice.close();
            app.voice = this;
            app.microphone = this;
        }

        @Override boolean available() { return true; }
        @Override void start(Language language, Listener next) {
            listener = next;
            starts.add(language.locale);
        }
        @Override public void speak(String text, String locale, Runnable done, Runnable failed) {
            spoken = text;
            voiceLocale = locale;
            completed = done;
        }
        @Override public void setSlow(boolean slow) { this.slow = slow; }
        @Override public void setOffline(boolean offline) { this.offline = offline; }
        @Override public void playMp3(byte[] audio, Runnable done, Runnable failed) {
            fail("Bundled phrases with working local speech must not request a cloud voice");
        }
        @Override public void stop() {}
        @Override public void close() {}
    }

    private static void select(MainActivity app, int left, int right) {
        try (InputStream data = app.getAssets().open("languages.json")) {
            JSONArray rows = new JSONArray(Gateway.read(data, 1_000_000));
            app.selectPair(new Language(rows.getJSONObject(left)), new Language(rows.getJSONObject(right)));
        } catch (Exception error) {
            throw new AssertionError(error);
        }
    }

    @Test public void handsFreeWaitsForSpeechAlternatesAndStopsDuringHandoff() throws Exception {
        BlockingQueue<String> starts = new LinkedBlockingQueue<>();
        try (ActivityScenario<MainActivity> scene = ActivityScenario.launch(MainActivity.class)) {
            scene.onActivity(app -> {
                select(app, 2, 3);
                Script script = new Script(app, starts);
                app.findViewById(R.id.hands_free).performClick();
                assertEquals("yue-MY", starts.poll());
                script.listener.heard("食咗飯未？");
                assertEquals("Dah makan?", script.spoken);
                assertEquals("ms-MY", script.voiceLocale);
            });
            // Leave playback unfinished longer than the normal microphone handoff delay.
            assertNull("Microphone restarted during playback", starts.poll(1500, TimeUnit.MILLISECONDS));
            scene.onActivity(app -> ((Script) app.voice).completed.run());
            assertEquals("ms-MY", starts.poll(30, TimeUnit.SECONDS));
            scene.onActivity(app -> {
                Script script = (Script) app.voice;
                script.listener.heard("Dua puluh ringgit");
                assertEquals("二十令吉。", script.spoken);
                assertEquals("yue-MY", script.voiceLocale);
                script.completed.run();
            });
            assertEquals("yue-MY", starts.poll(30, TimeUnit.SECONDS));
            scene.onActivity(app -> {
                Script script = (Script) app.voice;
                script.listener.heard("你好！");
                Runnable late = script.completed;
                late.run();
                View stop = app.findViewById(R.id.hands_free);
                assertTrue(stop.isEnabled());
                stop.performClick();
                late.run();
                assertTrue(app.findViewById(R.id.speak).isEnabled());
                assertTrue(app.findViewById(R.id.reply).isEnabled());
            });
            assertNull("Microphone restarted after stop", starts.poll(1800, TimeUnit.MILLISECONDS));
        }
    }

    @Test public void backgroundingStopsHandsFreeAndPreservesLastTranslation() throws Exception {
        BlockingQueue<String> starts = new LinkedBlockingQueue<>();
        try (ActivityScenario<MainActivity> scene = ActivityScenario.launch(MainActivity.class)) {
            scene.onActivity(app -> {
                select(app, 2, 3);
                Script script = new Script(app, starts);
                assertEquals("Bahasa\nMalaysia",
                        ((TextView) app.findViewById(R.id.to)).getText().toString());
                app.findViewById(R.id.hands_free).performClick();
                assertEquals("yue-MY", starts.poll());
                script.listener.heard("食咗飯未？");
                script.completed.run();
            });
            assertEquals("ms-MY", starts.poll(30, TimeUnit.SECONDS));
            scene.moveToState(Lifecycle.State.CREATED);
            scene.moveToState(Lifecycle.State.RESUMED);
            scene.onActivity(app -> {
                Script script = (Script) app.voice;
                script.listener.heard("Dua puluh ringgit");
                assertEquals("Dah makan?", ((TextView) app.findViewById(R.id.result)).getText().toString());
                assertEquals("Bahasa Malaysia", ((TextView) app.findViewById(R.id.target)).getText().toString());
                assertTrue(app.findViewById(R.id.speak).isEnabled());
                assertFalse(app.findViewById(R.id.screen).getKeepScreenOn());
            });
            assertTrue(starts.isEmpty());
        }
    }

    @Test public void offlineMalaysianPhraseWithLargerTextAndSlowerPlayback() {
        try (ActivityScenario<MainActivity> scene = ActivityScenario.launch(MainActivity.class)) {
            scene.onActivity(app -> {
                select(app, 1, 3);
                Script script = new Script(app, new LinkedBlockingQueue<>());
                Switch offline = app.findViewById(R.id.offline);
                Switch slow = app.findViewById(R.id.slow);
                Switch auto = app.findViewById(R.id.automatic);
                View easy = app.findViewById(R.id.easy_mode);
                TextView result = app.findViewById(R.id.result);
                boolean wasOffline = offline.isChecked(), wasSlow = slow.isChecked();
                boolean wasAuto = auto.isChecked();
                float originalSize = result.getTextSize();
                try {
                    easy.performClick();
                    float changedSize = result.getTextSize();
                    assertNotEquals(originalSize, changedSize, 0.01f);
                    if (changedSize < originalSize) easy.performClick();
                    offline.setChecked(false);
                    offline.setChecked(true);
                    slow.setChecked(false);
                    slow.setChecked(true);
                    auto.setChecked(true);
                    ((EditText) app.findViewById(R.id.input)).setText("Can pay by QR?");
                    app.findViewById(R.id.translate).performClick();
                    assertEquals("Boleh bayar dengan kod QR?", result.getText().toString());
                    assertEquals(result.getText().toString(), script.spoken);
                    assertEquals("ms-MY", script.voiceLocale);
                    assertTrue(script.slow);
                    assertTrue(script.offline);
                    script.completed.run();
                } finally {
                    auto.setChecked(wasAuto);
                    slow.setChecked(wasSlow);
                    offline.setChecked(wasOffline);
                    if (result.getTextSize() != originalSize) easy.performClick();
                }
            });
        }
    }
}
