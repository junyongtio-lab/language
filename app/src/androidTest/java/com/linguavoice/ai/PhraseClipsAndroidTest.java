package com.linguavoice.ai;

import android.app.AlertDialog;
import android.view.View;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

/** Exercise real private storage and dialog lifecycle without activating the microphone. */
@RunWith(AndroidJUnit4.class)
public class PhraseClipsAndroidTest {
    @Test public void editingAndRemovingAPrivatePronunciationRequiresConfirmation() {
        try (ActivityScenario<MainActivity> scene = ActivityScenario.launch(MainActivity.class)) {
            scene.onActivity(app -> {
                String code = "instrumentation-only", text = "Hi";
                PhraseClips clips = new PhraseClips(app);
                PhraseClips.Store store = new PhraseClips.Store(
                        new File(app.getNoBackupFilesDir(), "pronunciations"));
                File testFile = store.file(code, text);
                AtomicInteger changes = new AtomicInteger();
                try (InputStream tone = InstrumentationRegistry.getInstrumentation()
                        .getContext().getAssets().open("tone.mp3")) {
                    store.prepare();
                    Files.copy(tone, store.draft.toPath());
                    store.save(testFile);
                    assertTrue(clips.has(code, text));
                    assertNotNull(clips.read(code, text));
                    assertFalse(clips.has(code + "-different", text));
                    Dialogs dialogs = new Dialogs(app);
                    AlertDialog first = clips.editor(code, "Test", text, changes::incrementAndGet);
                    dialogs.show(first);
                    assertEquals(View.VISIBLE, first.findViewById(R.id.clip_preview).getVisibility());
                    first.findViewById(R.id.clip_delete).performClick();
                    first.findViewById(R.id.clip_keep).performClick();
                    clips.stop();
                    assertFalse(first.isShowing());
                    assertTrue(clips.has(code, text));
                    assertEquals(0, changes.get());

                    AlertDialog second = clips.editor(code, "Test", text, changes::incrementAndGet);
                    dialogs.show(second);
                    second.findViewById(R.id.clip_delete).performClick();
                    assertTrue(clips.has(code, text));
                    second.findViewById(R.id.clip_confirm).performClick();
                    assertFalse(second.isShowing());
                    assertNull(clips.read(code, text));
                    assertEquals(1, changes.get());
                } catch (IOException failure) {
                    throw new AssertionError(failure);
                } finally {
                    clips.stop();
                    if (testFile.exists()) assertTrue(testFile.delete());
                }
            });
        }
    }
}
