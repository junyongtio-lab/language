package com.linguavoice.ai;

import static org.junit.Assert.*;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.widget.TextView;

import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.GrantPermissionRule;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.atomic.AtomicInteger;

/** Uses the real Android clock, lifecycle and private storage on a test installation. */
@RunWith(AndroidJUnit4.class)
public class TrialActivityTest {
    @Rule public GrantPermissionRule mic = GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO);

    private final SharedPreferences trial = InstrumentationRegistry.getInstrumentation()
            .getTargetContext().getSharedPreferences("installation_trial", Context.MODE_PRIVATE);

    @Before @After public void resetTrial() {
        assertTrue(trial.edit().clear().commit());
    }

    private static final class PendingMic extends Microphone {
        Listener callback;
        boolean cancelled;

        PendingMic(MainActivity app) { super(app); }
        @Override boolean available() { return true; }
        @Override void start(Language language, Listener listener) { callback = listener; }
        @Override void cancel() { if (callback != null) cancelled = true; }
    }

    private static String text(MainActivity app, int id) {
        return ((TextView) app.findViewById(id)).getText().toString();
    }

    private static int seconds(MainActivity app) {
        String[] parts = text(app, R.id.trial_time).split(":");
        assertEquals(2, parts.length);
        return Integer.parseInt(parts[0]) * 60 + Integer.parseInt(parts[1]);
    }

    private static void waitForAtMost(ActivityScenario<MainActivity> scene, int limit) {
        long timeout = SystemClock.elapsedRealtime() + 30_000;
        AtomicInteger remaining = new AtomicInteger();
        do {
            scene.onActivity(app -> remaining.set(seconds(app)));
            if (remaining.get() <= limit) return;
            SystemClock.sleep(150);
        } while (SystemClock.elapsedRealtime() < timeout);
        fail("Timer stayed at " + remaining.get() + " seconds, expected at most " + limit);
    }

    private static void assertExpired(MainActivity app) {
        assertEquals(0, seconds(app));
        assertEquals("Trial ended", text(app, R.id.trial_label));
        for (int id : new int[]{R.id.speak, R.id.reply, R.id.translate, R.id.play,
                R.id.sample, R.id.phrases, R.id.hands_free, R.id.packs}) {
            assertFalse(app.getResources().getResourceEntryName(id), app.findViewById(id).isEnabled());
        }
    }

    @Test public void setupIsFreeAndBackgroundingPreservesTheBalance() {
        try (ActivityScenario<MainActivity> scene = ActivityScenario.launch(MainActivity.class)) {
            scene.onActivity(app -> app.findViewById(R.id.swap).performClick());
            SystemClock.sleep(1_200);
            scene.onActivity(app -> {
                assertEquals(480, seconds(app));
                app.microphone = new PendingMic(app);
                app.findViewById(R.id.speak).performClick();
            });
            waitForAtMost(scene, 479);
            scene.moveToState(Lifecycle.State.CREATED);
            long paused = trial.getLong("remaining_ms", -1);
            assertTrue(paused > 0 && paused < 480_000);
            SystemClock.sleep(1_200);
            assertEquals(paused, trial.getLong("remaining_ms", -1));
            scene.moveToState(Lifecycle.State.RESUMED);
            scene.recreate();
            scene.onActivity(app -> {
                assertTrue(seconds(app) > 0);
                assertTrue(seconds(app) <= (paused + 999) / 1000);
            });
        }
        try (ActivityScenario<MainActivity> reopened = ActivityScenario.launch(MainActivity.class)) {
            reopened.onActivity(app -> assertTrue(seconds(app) > 0 && seconds(app) < 480));
        }
    }

    @Test public void expiryCancelsListeningIgnoresLateSpeechAndSurvivesRelaunch() {
        assertTrue(trial.edit().putLong("remaining_ms", 10_000).commit());
        try (ActivityScenario<MainActivity> scene = ActivityScenario.launch(MainActivity.class)) {
            scene.onActivity(app -> {
                PendingMic pending = new PendingMic(app);
                app.microphone = pending;
                app.findViewById(R.id.reply).performClick();
                assertNotNull(pending.callback);
            });
            waitForAtMost(scene, 0);
            scene.onActivity(app -> {
                assertExpired(app);
                PendingMic pending = (PendingMic) app.microphone;
                assertTrue(pending.cancelled);
                pending.callback.heard("Hello");
                assertEquals("", text(app, R.id.input));
                assertEquals("", text(app, R.id.result));
                assertExpired(app);
            });
        }
        assertEquals(0L, trial.getLong("remaining_ms", -1));
        try (ActivityScenario<MainActivity> reopened = ActivityScenario.launch(MainActivity.class)) {
            reopened.onActivity(TrialActivityTest::assertExpired);
        }
    }
}
