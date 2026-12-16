package com.linguavoice.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import android.os.Looper;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Checks actual Android media callbacks without contacting the translation gateway. */
@RunWith(AndroidJUnit4.class)
public class VoicePlayerAndroidTest {
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private final BlockingQueue<String> outcomes = new LinkedBlockingQueue<>();
    private VoicePlayer player;

    @Before public void setUp() {
        instrumentation.runOnMainSync(() -> player = new VoicePlayer(instrumentation.getTargetContext()));
    }

    @After public void tearDown() {
        instrumentation.runOnMainSync(() -> player.close());
    }

    // Test APK only. A synthetic 440 Hz sine wave lasting 0.5 s, encoded as mono MP3.
    private byte[] tone() throws IOException {
        try (InputStream input = instrumentation.getContext().getAssets().open("tone.mp3")) {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[1024];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            return output.toByteArray();
        }
    }

    private Runnable outcome(String event) {
        return () -> outcomes.add(Looper.myLooper() == Looper.getMainLooper()
                ? event : "callback off main thread");
    }

    private void expectOnly(String expected) throws InterruptedException {
        assertEquals(expected, outcomes.poll(30, TimeUnit.SECONDS));
        instrumentation.waitForIdleSync();
        assertTrue("Unexpected extra callbacks " + outcomes, outcomes.isEmpty());
    }

    @Test public void playsInMemoryMp3ToCompletion() throws Exception {
        byte[] audio = tone();
        instrumentation.runOnMainSync(() ->
                player.playMp3(audio, outcome("done"), outcome("unavailable")));
        expectOnly("done");
    }

    @Test public void malformedMp3ReportsFailure() throws Exception {
        instrumentation.runOnMainSync(() ->
                player.playMp3(new byte[512], outcome("done"), outcome("unavailable")));
        expectOnly("unavailable");
    }

    @Test public void cancellingAndReplacingTurnsSuppressesStaleCallbacks() throws Exception {
        byte[] audio = tone();
        instrumentation.runOnMainSync(() -> {
            player.playMp3(audio, outcome("cancelled"), outcome("cancelled"));
            player.stop();
            // Queue an error, then replace that turn before the main looper dispatches it.
            player.playMp3(new byte[0], outcome("replaced"), outcome("replaced"));
            player.playMp3(audio, outcome("done"), outcome("unavailable"));
        });
        expectOnly("done");
    }

    /** Run this suite with an English voice installed (for example, AOSP Pico en-GB). */
    @Test public void englishVoiceCompletesSpeechForMalaysianEnglish() throws Exception {
        instrumentation.runOnMainSync(() ->
                player.speak("Good morning.", "en-MY", outcome("done"), outcome("unavailable")));
        expectOnly("done");
    }

    @Test public void unknownLocaleDoesNotSpeakInDefaultVoice() throws Exception {
        instrumentation.runOnMainSync(() ->
                player.speak("Hello", "und", outcome("done"), outcome("unavailable")));
        expectOnly("unavailable");
    }
}
