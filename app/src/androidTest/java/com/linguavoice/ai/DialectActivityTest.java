package com.linguavoice.ai;

import android.os.SystemClock;
import android.view.View;
import android.widget.EditText;
import android.widget.Switch;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.json.JSONArray;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.InputStream;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class DialectActivityTest {
    private static Language option(MainActivity app, String asset, int index) {
        try (InputStream input = app.getAssets().open(asset + ".json")) {
            return new Language(new JSONArray(Gateway.read(input, 1_000_000)).getJSONObject(index));
        } catch (Exception error) { throw new AssertionError(error); }
    }

    private static String text(MainActivity app, int id) {
        return ((TextView)app.findViewById(id)).getText().toString();
    }

    private static void submit(MainActivity app, String text) {
        ((EditText)app.findViewById(R.id.input)).setText(text);
        app.findViewById(R.id.translate).performClick();
    }

    @Test public void allFourDialectDirectionsShowTextAndNoUnsupportedMic() {
        try (ActivityScenario<MainActivity> scene = ActivityScenario.launch(MainActivity.class)) {
            scene.onActivity(app -> {
                Language english = option(app, "languages", 1);
                Switch auto = app.findViewById(R.id.automatic);
                boolean before = auto.isChecked();
                try {
                    auto.setChecked(false);
                    String[] greetings = {"Lu ho!", "Le ho!", "Ngi hau!", "Dhu hho!"};
                    for (int i = 0; i < greetings.length; i++) {
                        Language dialect = option(app, "dialects", i);
                        app.selectPair(english, dialect);
                        assertEquals(View.GONE, app.findViewById(R.id.hands_free).getVisibility());
                        assertEquals(View.GONE, app.findViewById(R.id.packs).getVisibility());
                        assertEquals("Type", text(app, R.id.reply));
                        assertEquals("Speak", text(app, R.id.speak));
                        submit(app, "Hello");
                        assertEquals(greetings[i], text(app, R.id.result));
                        assertEquals(View.VISIBLE, app.findViewById(R.id.pronunciation).getVisibility());
                        assertEquals(View.GONE, app.findViewById(R.id.play).getVisibility());
                        app.findViewById(R.id.swap).performClick();
                        assertEquals("Type", text(app, R.id.speak));
                        submit(app, greetings[i]);
                        assertEquals("Hello!", text(app, R.id.result));
                        submit(app, "an unmapped phrase");
                        assertEquals("", text(app, R.id.result));
                        assertEquals(app.getString(R.string.dialect_unknown), text(app, R.id.status));
                    }
                    app.selectPair(english, option(app, "languages", 2));
                    assertEquals(View.VISIBLE, app.findViewById(R.id.hands_free).getVisibility());
                    assertEquals("Reply", text(app, R.id.reply));
                } finally { auto.setChecked(before); }
            });
        }
    }

    @Test public void hakkaTranslationPlaysBundledAudioThroughAndroidDecoder() throws Exception {
        try (ActivityScenario<MainActivity> scene = ActivityScenario.launch(MainActivity.class)) {
            scene.onActivity(app -> {
                app.selectPair(option(app, "languages", 1), option(app, "dialects", 2));
                submit(app, "Have you eaten?");
                assertEquals("Sit bau vui?", text(app, R.id.result));
                if (!((Switch)app.findViewById(R.id.automatic)).isChecked()) {
                    app.findViewById(R.id.play).performClick();
                }
                assertEquals("Stop", text(app, R.id.play));
            });
            AtomicReference<String> status = new AtomicReference<>();
            long end = SystemClock.elapsedRealtime() + 30000;
            do {
                Thread.sleep(200);
                scene.onActivity(app -> {
                    if ("Play".equals(text(app, R.id.play))) status.set(text(app, R.id.status));
                });
            } while (status.get() == null && SystemClock.elapsedRealtime() < end);
            assertEquals("Hakka · Hong Kong reference voice", status.get());
        }
    }
}
