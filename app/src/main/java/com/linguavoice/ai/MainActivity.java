package com.linguavoice.ai;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

public class MainActivity extends Activity {
    private static final int MIC = 10;
    private final List<Language> languages = new ArrayList<>();
    private final LocalModels models = new LocalModels();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable trialTick = this::updateTrial;
    private TrialTimer trial;
    private TextView trialLabel, trialTime;
    private boolean foreground, expired, recordOnResume;
    private final ExecutorService network = Executors.newFixedThreadPool(2);
    private final Runnable deadline = () -> cancel("Translation timed out. Check your network and retry.");
    private Future<?> request;
    private int generation;
    private Dialogs dialogs;
    private PhraseBook phrases;
    private JSONObject demo;
    private Language left, right;
    private Gateway gateway;
    Microphone microphone;
    SpeechOutput voice;
    private TextView status, result;
    private Button speak, reply, play;
    private EditText input;
    private Switch automatic;
    private boolean reverse, pendingReply, listening, translating, playing;
    private String lastMessage = "";

    private String readAsset(String name) throws IOException {
        try (InputStream input = getAssets().open(name)) { return Gateway.read(input, 1_000_000); }
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        try {
            JSONArray data = new JSONArray(readAsset("languages.json"));
            for (int i = 0; i < data.length(); i++) languages.add(new Language(data.getJSONObject(i)));
            String sample = readAsset("demo.json");
            demo = new JSONObject(sample);
            phrases = new PhraseBook(readAsset("phrases.json"), sample);
            left = languages.get(0);
            right = languages.get(1);
        } catch (Exception e) {
            new AlertDialog.Builder(this).setMessage("Could not load language data.")
                    .setCancelable(false).setPositiveButton("Close", (d,w) -> finish()).show();
            return;
        }
        setContentView(R.layout.main);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            findViewById(R.id.screen).setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return insets;
            });
        }
        dialogs = new Dialogs(this);
        SharedPreferences allowance = getSharedPreferences("installation_trial", MODE_PRIVATE);
        trial = new TrialTimer(allowance.getLong("remaining_ms", TrialTimer.LIMIT_MS),
                SystemClock::elapsedRealtime,
                balance -> allowance.edit().putLong("remaining_ms", balance).commit());
        trialLabel = findViewById(R.id.trial_label);
        trialTime = findViewById(R.id.trial_time);
        microphone = new Microphone(this);
        voice = new VoicePlayer(this);
        status = findViewById(R.id.status);
        input = findViewById(R.id.input);
        result = findViewById(R.id.result);
        speak = findViewById(R.id.speak);
        reply = findViewById(R.id.reply);
        play = findViewById(R.id.play);
        automatic = findViewById(R.id.automatic);
        automatic.setChecked(getPreferences(MODE_PRIVATE).getBoolean("automatic", true));
        automatic.setOnCheckedChangeListener((b, enabled) -> {
            getPreferences(MODE_PRIVATE).edit().putBoolean("automatic", enabled).apply();
            if (!enabled && playing) cancel(lastMessage);
        });
        speak.setOnClickListener(v -> record(false));
        reply.setOnClickListener(v -> record(true));
        play.setOnClickListener(v -> {
            if (playing) cancel(lastMessage);
            else playTranslation();
        });
        findViewById(R.id.translate).setOnClickListener(v -> translate());
        findViewById(R.id.cancel).setOnClickListener(v -> cancel("Cancelled"));
        findViewById(R.id.clear).setOnClickListener(v -> reset());
        findViewById(R.id.sample).setOnClickListener(v -> sample());
        findViewById(R.id.phrases).setOnClickListener(v -> showPhrases());
        findViewById(R.id.swap).setOnClickListener(v -> selectPair(right, left));
        findViewById(R.id.from).setOnClickListener(v -> dialogs.choose("Speak in", languages,
                selected -> selectPair(selected, right)));
        findViewById(R.id.to).setOnClickListener(v -> dialogs.choose("Reply in", languages,
                selected -> selectPair(left, selected)));
        findViewById(R.id.settings).setOnClickListener(v -> {
            if (expired) return;
            cancel(lastMessage);
            dialogs.settings(gateway, selected -> {
                if (expired) return;
                gateway = selected;
                render();
                status.setText(gateway == null ? "On-device translation selected." :
                        "Gateway saved for this session. Translate a new sentence to test.");
            });
        });
        Dialogs.onEdit(input, () -> {
            if (result.length() > 0 || playing) {
                result.setText("");
                lastMessage = "Tap Translate to update the translation.";
                cancel(lastMessage);
            }
        });
        selectPair(left, right);
    }

    private void updateTrial() {
        handler.removeCallbacks(trialTick);
        if (!foreground || expired) return;
        long left = trial.remainingMs();
        trialTime.setText(TrialTimer.display(left));
        if (left == 0) {
            expired = true;
            recordOnResume = false;
            dialogs.dismiss();
            hideKeyboard();
            gateway = null;
            trialLabel.setText(trial.storageError() ? R.string.trial_error : R.string.trial_ended);
            cancel(getString(trial.storageError() ? R.string.trial_storage_error : R.string.trial_expired));
            findViewById(R.id.screen).scrollTo(0, 0);
        } else if (trial.running()) {
            trialLabel.setText(R.string.trial_active);
            // Align the next repaint to the remaining fraction of a second.
            handler.postDelayed(trialTick, (left - 1) % 1000 + 1);
        }
    }

    /** Recheck the monotonic clock on actions and callbacks even if the UI tick is delayed. */
    private boolean mayContinue() {
        if (!foreground || expired) return false;
        if (trial.remainingMs() > 0) return true;
        updateTrial();
        return false;
    }

    private boolean beginTurn() {
        if (!mayContinue()) return false;
        if (!trial.running()) {
            trial.start();
            updateTrial();
        }
        return !expired;
    }

    private Language source() { return reverse ? right : left; }
    private Language target() { return reverse ? left : right; }

    void selectPair(Language a, Language b) {
        left = a;
        right = b;
        selector(findViewById(R.id.from), left, "Speak in ");
        selector(findViewById(R.id.to), right, "Reply in ");
        reset();
    }

    private void selector(Button field, Language item, String action) {
        SpannableString label = new SpannableString(item.name() + "\n" + item.region());
        int start = item.name().length() + 1;
        label.setSpan(new RelativeSizeSpan(0.79f), start, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        label.setSpan(new ForegroundColorSpan(getColor(R.color.muted)), start, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        field.setText(label);
        field.setContentDescription(action + item.label);
    }

    private void reset() {
        reverse = false;
        result.setText("");
        input.setText("");
        hideKeyboard();
        lastMessage = "Speak in " + left.name() + " or reply in " + right.name() + ".";
        cancel(lastMessage);
    }

    private void render() {
        if (expired) {
            for (int id : new int[]{R.id.from, R.id.to, R.id.settings, R.id.swap, R.id.input,
                    R.id.translate, R.id.phrases, R.id.sample, R.id.speak, R.id.reply,
                    R.id.play, R.id.automatic, R.id.clear}) {
                enabled(findViewById(id), false);
            }
            findViewById(R.id.cancel).setVisibility(View.GONE);
            ((TextView)findViewById(R.id.mode)).setText(trial.storageError()
                    ? R.string.trial_error : R.string.trial_ended);
            micButton(speak, false, R.string.speak);
            micButton(reply, true, R.string.reply);
            play.setText(R.string.play);
            return;
        }
        boolean idle = !listening && !translating;
        for (int id : new int[]{R.id.from, R.id.to, R.id.settings, R.id.swap, R.id.input,
                R.id.translate, R.id.phrases, R.id.sample}) {
            enabled(findViewById(id), idle);
        }
        findViewById(R.id.cancel).setVisibility(idle ? View.GONE : View.VISIBLE);
        ((TextView)findViewById(R.id.mode)).setText(gateway != null ? "Cloud gateway" :
                LocalModels.supports(source(), target()) ? "On-device translation" : "Cloud needed for free-form text");
        ((TextView)findViewById(R.id.source)).setText(source().name());
        ((TextView)findViewById(R.id.target)).setText(target().name());
        micButton(speak, false, R.string.speak);
        micButton(reply, true, R.string.reply);
        enabled(play, idle && result.length() > 0);
        play.setText(playing ? R.string.stop : R.string.play);
    }

    private void enabled(View view, boolean enabled) {
        view.setEnabled(enabled);
        view.setAlpha(enabled ? 1f : .48f);
    }

    private void micButton(Button button, boolean isReply, int title) {
        boolean active = listening && reverse == isReply;
        enabled(button, !expired && (active || (!listening && !translating)));
        button.setText(active ? R.string.stop : title);
        button.setContentDescription(button.getText() + " · " + (isReply ? right.label : left.label));
        button.setCompoundDrawablesRelativeWithIntrinsicBounds(active ? R.drawable.stop : R.drawable.mic, 0, 0, 0);
        // Centre the icon and label together, even on smaller screens.
        button.post(() -> {
            int free = button.getWidth() - (int)button.getPaint().measureText(button.getText().toString())
                    - button.getCompoundDrawablesRelative()[0].getIntrinsicWidth() - button.getCompoundDrawablePadding();
            int padding = Math.max(0, free / 2 - 2);
            button.setPaddingRelative(padding, button.getPaddingTop(), padding, button.getPaddingBottom());
        });
    }

    private void hideKeyboard() {
        input.clearFocus();
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(), 0);
    }

    private void record(boolean backwards) {
        if (!mayContinue()) return;
        if (listening) { microphone.finish(); return; }
        if (translating) return;
        hideKeyboard();
        cancel("");
        if (!microphone.available()) {
            typeInstead(backwards, "No speech service installed.");
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingReply = backwards;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MIC);
            return;
        }
        if (!beginTurn()) return;
        reverse = backwards;
        result.setText("");
        input.setText("");
        listening = true;
        render();
        status.setText(R.string.mic_start);
        int ticket = generation;
        microphone.start(source(), new Microphone.Listener() {
            @Override public void update(String message) {
                if (ticket == generation && listening) status.setText(message);
            }
            @Override public void failed(String reason) {
                if (ticket == generation && listening) cancel(reason);
            }
            @Override public void heard(String sentence) {
                if (ticket != generation || !listening || !mayContinue()) return;
                listening = false;
                render();
                if (sentence.length() > 2000) {
                    status.setText(R.string.speech_too_long);
                    return;
                }
                input.setText(sentence);
                translate();
            }
        });
    }

    private void typeInstead(boolean backwards, String reason) {
        if (reverse != backwards) {
            reverse = backwards;
            result.setText("");
            input.setText("");
        }
        render();
        status.setText(getString(R.string.type_instead, reason, source().name()));
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        if (code == MIC && !expired) {
            if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) {
                if (foreground) record(pendingReply);
                else recordOnResume = true;
            } else typeInstead(pendingReply, "Microphone permission denied.");
        }
    }

    private void sample() {
        if (!mayContinue()) return;
        String sentence = demo.optString(source().code, "");
        if (sentence.isEmpty() || !demo.has(target().code)) {
            status.setText(R.string.sample_missing);
            return;
        }
        input.setText(sentence);
        translate();
    }

    private void showPhrases() {
        if (!mayContinue()) return;
        List<String> available = phrases.examples(source().code, target().code);
        if (available.isEmpty()) {
            status.setText(R.string.phrases_missing);
            return;
        }
        dialogs.show(new AlertDialog.Builder(this).setTitle(source().name() + " → " + target().name())
                .setItems(available.toArray(new String[0]), (dialog, which) -> {
                    if (!mayContinue()) return;
                    input.setText(available.get(which));
                    translate();
                }).setNegativeButton("Cancel", null).create());
    }

    private void translate() {
        if (listening || translating || !mayContinue()) return;
        String text = input.getText().toString().trim();
        if (text.isEmpty()) { status.setText(R.string.text_missing); return; }
        if (!beginTurn()) return;
        hideKeyboard();
        cancel("");
        result.setText("");
        Language from = source(), to = target();
        if (from.code.equals(to.code)) {
            showResult(text, "Same language · Original text");
            return;
        }
        String phrase = phrases.lookup(text, from.code, to.code);
        if (phrase != null) {
            showResult(phrase, "Offline phrase");
            return;
        }
        Gateway server = gateway;
        if (server != null && text.getBytes(StandardCharsets.UTF_8).length > 4800) {
            cancel("Too long for the gateway. Try a shorter sentence.");
            return;
        }
        if (server == null && !LocalModels.supports(from, to)) {
            cancel("For this pair, use the phrasebook or connect a cloud gateway in settings.");
            return;
        }
        translating = true;
        render();
        if (server != null) {
            status.setText(R.string.cloud_progress);
            cloud(() -> server.translate(text, from, to),
                    translated -> showResult(translated, "Cloud translation"),
                    message -> cancel("Translation failed. " + message));
        } else {
            status.setText(R.string.model_progress);
            handler.postDelayed(deadline, 120_000);
            int ticket = generation;
            models.translate(from, to, text, translated -> {
                if (ticket == generation) showResult(translated, "On-device translation");
            }, () -> {
                if (ticket == generation) cancel("Model unavailable. Check internet and storage, retry or use the phrasebook.");
            });
        }
    }

    private void showResult(String text, String message) {
        if (!mayContinue()) return;
        handler.removeCallbacks(deadline);
        translating = false;
        lastMessage = message;
        result.setText(text);
        status.setText(message);
        render();
        if (automatic.isChecked()) playTranslation();
    }

    private void playTranslation() {
        if (result.length() == 0 || listening || translating || !beginTurn()) return;
        playing = true;
        render();
        Language language = target();
        String text = result.getText().toString();
        int ticket = generation;
        status.setText(getString(R.string.speaking, language.name()));
        voice.speak(text, language.locale, () -> {
            if (ticket == generation && mayContinue()) playbackFinished(lastMessage);
        }, () -> {
            if (ticket != generation || !mayContinue()) return;
            Gateway server = gateway;
            if (server == null || language.cloudVoice.isEmpty()) {
                playbackFinished(lastMessage + " · Install a compatible " + language.name() + " voice for audio.");
                return;
            }
            status.setText(R.string.voice_progress);
            cloud(() -> server.audio(text, language.cloudVoice),
                    bytes -> voice.playMp3(bytes, () -> playbackFinished(lastMessage),
                            () -> playbackFinished("Could not play cloud audio. Your translation is still available.")),
                    message -> playbackFinished("Voice unavailable. " + message));
        });
    }

    private void playbackFinished(String message) {
        playing = false;
        status.setText(message);
        render();
    }

    private <T> void cloud(Callable<T> operation, Consumer<T> success, Consumer<String> failure) {
        if (!mayContinue()) return;
        int ticket = generation;
        handler.postDelayed(deadline, 48_000);
        request = network.submit(() -> {
            Runnable outcome;
            try {
                T value = operation.call();
                outcome = () -> success.accept(value);
            } catch (Exception e) {
                String reason = Gateway.errorMessage(e);
                outcome = () -> failure.accept(reason);
            }
            Runnable deliver = outcome;
            handler.post(() -> {
                if (ticket != generation || !mayContinue()) return;
                handler.removeCallbacks(deadline);
                request = null;
                deliver.run();
            });
        });
    }

    private void cancel(String message) {
        generation++;
        handler.removeCallbacks(deadline);
        if (request != null) request.cancel(true);
        request = null;
        models.cancel();
        microphone.cancel();
        voice.stop();
        playing = translating = listening = false;
        status.setText(message);
        render();
    }

    @Override protected void onResume() {
        super.onResume();
        if (trial == null) return;
        foreground = true;
        trial.resume();
        updateTrial();
        if (recordOnResume) {
            recordOnResume = false;
            record(pendingReply);
        }
    }

    @Override protected void onPause() {
        foreground = false;
        handler.removeCallbacks(trialTick);
        if (trial != null) trial.pause();
        if (voice != null && (listening || translating || playing)) cancel("Stopped");
        super.onPause();
    }

    @Override protected void onDestroy() {
        generation++;
        handler.removeCallbacksAndMessages(null);
        if (dialogs != null) dialogs.dismiss();
        if (voice != null) voice.close();
        if (microphone != null) microphone.cancel();
        models.cancel();
        network.shutdownNow();
        super.onDestroy();
    }
}
