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

import java.io.ByteArrayOutputStream;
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
    private static final int MIC = 10, CLIP_MIC = 11;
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
    private static PhraseBook bundled;
    private PhraseBook phrases;
    private PhraseClips clips;
    private boolean clipOnResume;
    private SharedPreferences savedPhrases;
    private JSONObject personalResult;
    private JSONObject demo;
    private Language left, right;
    private Gateway gateway;
    Microphone microphone;
    SpeechOutput voice;
    private TextView status, result;
    private Button speak, reply, play, handsButton, easyButton;
    private Switch slow, offline;
    private boolean large, handsFree, pendingHandsFree, reverse;
    private final Runnable nextTurn = () -> {
        if (handsFree && mayContinue()) record(!reverse);
    };
    private EditText input;
    private Switch automatic;
    private boolean pendingReply, listening, translating, playing;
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
            // Keep local-only options separate from the deployed gateway's language allowlist.
            JSONArray dialects = new JSONArray(readAsset("dialects.json"));
            for (int i = 0; i < dialects.length(); i++) {
                languages.add(4 + i, new Language(dialects.getJSONObject(i)));
            }
            if (bundled == null) {
                bundled = new PhraseBook(readAsset("phrases.json"), sample, readAsset("aliases.json"), dialects);
            }
            phrases = new PhraseBook(bundled);
            savedPhrases = getSharedPreferences("dialect_pairs", MODE_PRIVATE);
            phrases.restorePersonal(savedPhrases.getString("pairs", "[]"));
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
        clips = new PhraseClips(this);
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
        handsButton = findViewById(R.id.hands_free);
        easyButton = findViewById(R.id.easy_mode);
        automatic = findViewById(R.id.automatic);
        slow = findViewById(R.id.slow);
        offline = findViewById(R.id.offline);
        SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        large = preferences.getBoolean("easy", false);
        applyTextSize();
        easyButton.setOnClickListener(v -> {
            large = !large;
            preferences.edit().putBoolean("easy", large).apply();
            applyTextSize();
            render();
        });
        findViewById(R.id.browse).setOnClickListener(v -> showPhrases());
        findViewById(R.id.add_phrase).setOnClickListener(v -> addPhrase());
        findViewById(R.id.remove_phrase).setOnClickListener(v -> removePhrase());
        findViewById(R.id.pronunciation).setOnClickListener(v -> pronunciation());
        findViewById(R.id.erase_personal).setOnClickListener(v -> erasePersonal());
        handsButton.setOnClickListener(v -> {
            if (dialectPair()) return;
            if (handsFree) {
                cancel("Hands-free stopped.");
            } else if (mayContinue() && !listening && !translating) {
                reset();
                handsFree = true;
                findViewById(R.id.screen).scrollTo(0, 0);
                record(false);
            }
        });
        slow.setChecked(preferences.getBoolean("slow", false));
        offline.setChecked(preferences.getBoolean("offline", false));
        voice.setSlow(slow.isChecked());
        voice.setOffline(offline.isChecked());
        microphone.setOffline(offline.isChecked());
        slow.setOnCheckedChangeListener((button, checked) -> {
            preferences.edit().putBoolean("slow", checked).apply();
            voice.setSlow(checked);
        });
        offline.setOnCheckedChangeListener((button, checked) -> {
            cancel(checked ? "Offline only. Use saved languages or the phrasebook."
                    : gateway == null ? "On-device translation selected." : "Cloud gateway enabled.");
            microphone.setOffline(checked);
            voice.setOffline(checked);
            preferences.edit().putBoolean("offline", checked).apply();
        });
        findViewById(R.id.packs).setOnClickListener(v -> {
            if (!mayContinue()) return;
            cancel(lastMessage);
            dialogs.show(OfflinePacks.create(this, source(), target()));
        });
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
        findViewById(R.id.from).setOnClickListener(v -> dialogs.choose("Speak in", languages, large,
                selected -> selectPair(selected, right)));
        findViewById(R.id.to).setOnClickListener(v -> dialogs.choose("Reply in", languages, large,
                selected -> selectPair(left, selected)));
        findViewById(R.id.settings).setOnClickListener(v -> {
            if (expired) return;
            cancel(lastMessage);
            dialogs.settings(gateway, selected -> {
                if (expired) return;
                gateway = selected;
                render();
                status.setText(offline.isChecked() ? "Offline only is on. Turn it off to use the gateway." :
                        gateway == null ? "On-device translation selected." :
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

    private void applyTextSize() {
        easyButton.setTextColor(getColor(large ? android.R.color.white : R.color.blue));
        easyButton.setBackgroundResource(large ? R.drawable.primary : R.drawable.panel);
        easyButton.setContentDescription(getString(large ? R.string.regular_text : R.string.large_text));
        easyButton.setSelected(large);
        for (int id : new int[]{R.id.from, R.id.to, R.id.hands_free, R.id.speak, R.id.reply}) {
            Button button = findViewById(id);
            button.setTextSize(large ? 21 : (id == R.id.speak || id == R.id.reply) ? 17 : 16);
        }
        int height = Math.round((large ? 74 : 56) * getResources().getDisplayMetrics().density);
        speak.setMinHeight(height);
        reply.setMinHeight(height);
        handsButton.setMinHeight(large ? height : Math.round(48 * getResources().getDisplayMetrics().density));
        for (int id : new int[]{R.id.source, R.id.target, R.id.translate, R.id.clear,
                R.id.play, R.id.phrases, R.id.sample, R.id.packs, R.id.cancel, R.id.browse,
                R.id.add_phrase, R.id.remove_phrase, R.id.pronunciation}) {
            ((TextView)findViewById(id)).setTextSize(large ? 18 : 15);
        }
        for (Switch option : new Switch[]{automatic, slow, offline}) option.setTextSize(large ? 20 : 16);
        status.setTextSize(large ? 18 : 14);
        input.setTextSize(large ? 26 : 20);
        result.setTextSize(large ? 32 : 22);
    }

    private void updateTrial() {
        handler.removeCallbacks(trialTick);
        if (!foreground || expired) return;
        long left = trial.remainingMs();
        trialTime.setText(TrialTimer.display(left));
        if (left == 0) {
            expired = true;
            recordOnResume = clipOnResume = false;
            clips.stop();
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

    private boolean dialectPair() { return left.dialect() || right.dialect(); }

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
        String name = "ms-MY".equals(item.locale) ? "Bahasa" : item.name();
        SpannableString label = new SpannableString(name + "\n" + item.region());
        int start = name.length() + 1;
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
        lastMessage = dialectPair() ? getString(phrases.examples(left.code, right.code).isEmpty()
                ? R.string.dialect_empty : R.string.dialect_help)
                : "Speak in " + left.name() + " or reply in " + right.name() + ".";
        cancel(lastMessage);
    }

    private void render() {
        boolean idle = !listening && !translating;
        boolean manual = !expired && idle && !handsFree;
        for (int id : new int[]{R.id.from, R.id.to, R.id.settings, R.id.swap, R.id.input,
                R.id.translate, R.id.phrases, R.id.sample, R.id.packs, R.id.offline}) {
            enabled(findViewById(id), manual);
        }
        for (int id : new int[]{R.id.automatic, R.id.slow, R.id.clear}) {
            enabled(findViewById(id), !expired && !handsFree);
        }
        findViewById(R.id.cancel).setVisibility(!idle && !handsFree ? View.VISIBLE : View.GONE);
        findViewById(R.id.screen).setKeepScreenOn(handsFree);
        for (int id : new int[]{R.id.options, R.id.manual, R.id.translate, R.id.clear, R.id.play}) {
            findViewById(id).setVisibility(handsFree ? View.GONE : View.VISIBLE);
        }
        boolean dialect = dialectPair();
        boolean hasResult = result.length() > 0;
        handsButton.setVisibility(dialect ? View.GONE : View.VISIBLE);
        enabled(handsButton, !expired && !dialect && (handsFree || idle));
        findViewById(R.id.dialect_controls).setVisibility(dialect ? View.VISIBLE : View.GONE);
        findViewById(R.id.shortcuts).setVisibility(dialect ? View.GONE : View.VISIBLE);
        findViewById(R.id.packs).setVisibility(dialect ? View.GONE : View.VISIBLE);
        input.setHint(source().dialect() ? R.string.dialect_hint : R.string.hint);
        Button browse = findViewById(R.id.browse);
        if (dialect) {
            browse.setText(getString(R.string.dialect_browse, phrases.examples(source().code, target().code).size()));
        }
        enabled(browse, manual && dialect);
        enabled(findViewById(R.id.add_phrase), manual && dialect && !left.code.equals(right.code));
        Button pronunciation = findViewById(R.id.pronunciation);
        boolean dialectOutput = target().dialect() && hasResult && !source().code.equals(target().code);
        pronunciation.setVisibility(dialectOutput ? View.VISIBLE : View.GONE);
        enabled(pronunciation, manual && dialectOutput);
        boolean recorded = dialectOutput && clips.has(target().code, result.getText().toString());
        pronunciation.setText(recorded ? R.string.dialect_voice : R.string.dialect_record);
        findViewById(R.id.remove_phrase).setVisibility(hasResult && personalResult != null ? View.VISIBLE : View.GONE);
        enabled(findViewById(R.id.remove_phrase), manual && hasResult && personalResult != null);
        // Let people delete their private data even after the trial expires.
        findViewById(R.id.erase_personal).setVisibility(dialect || expired ? View.VISIBLE : View.GONE);
        enabled(findViewById(R.id.erase_personal), idle && !handsFree);
        handsButton.setText(handsFree ? R.string.stop_auto : R.string.start_auto);
        handsButton.setBackgroundResource(handsFree ? R.drawable.primary : R.drawable.conversation);
        handsButton.setTextColor(getColor(handsFree ? android.R.color.white : R.color.ink));
        buttonIcon(handsButton, handsFree ? R.drawable.stop : R.drawable.auto_symbol);
        TextView mode = findViewById(R.id.mode);
        if (expired) mode.setText(trial.storageError() ? R.string.trial_error : R.string.trial_ended);
        else if (dialect) mode.setText(R.string.dialect_mode);
        else if (offline.isChecked()) mode.setText(LocalModels.supports(source(), target())
                ? R.string.on_device_only : R.string.offline_phrases);
        else mode.setText(gateway != null ? "Cloud gateway" :
                LocalModels.supports(source(), target()) ? "On-device translation" : "Built-in phrases");
        ((TextView)findViewById(R.id.notice)).setText(dialect ? R.string.dialect_notice
                : offline.isChecked() ? R.string.offline_notice : R.string.notice);
        // Keep the completed turn visible with its original labels while the other person speaks.
        if (!(handsFree && listening && result.length() > 0)) {
            ((TextView)findViewById(R.id.source)).setText(source().name());
            ((TextView)findViewById(R.id.target)).setText(target().name());
        }
        micButton(speak, false, R.string.speak);
        micButton(reply, true, R.string.reply);
        boolean playable = !target().dialect() || recorded || (dialectOutput
                && phrases.bundledAudio(target().code, result.getText().toString()) != null);
        enabled(play, manual && hasResult && playable);
        if (target().dialect() && !playable) play.setVisibility(View.GONE);
        play.setText(playing ? R.string.stop : R.string.play);
    }

    private void enabled(View view, boolean enabled) {
        view.setEnabled(enabled);
        view.setAlpha(enabled ? 1f : .48f);
    }

    private void micButton(Button button, boolean isReply, int title) {
        boolean active = listening && reverse == isReply;
        enabled(button, !expired && !handsFree && (active || (!listening && !translating)));
        boolean typeOnly = (isReply ? right : left).dialect();
        button.setText(active ? R.string.stop : typeOnly ? R.string.dialect_type : title);
        button.setContentDescription(button.getText() + " · " + (isReply ? right.label : left.label));
        buttonIcon(button, active ? R.drawable.stop : typeOnly ? R.drawable.type : R.drawable.mic);
    }

    private void buttonIcon(Button button, int icon) {
        button.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0);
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
        cancelWork("");
        if ((backwards ? right : left).dialect()) {
            typeInstead(backwards, "Use the phrasebook or keyboard.");
            input.requestFocus();
            getSystemService(InputMethodManager.class).showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
            return;
        }
        if (!microphone.available()) {
            typeInstead(backwards, offline.isChecked() ?
                    "Offline speech needs Android 12+ and a speech pack." : "No speech service installed.");
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingReply = backwards;
            pendingHandsFree = handsFree;
            handsFree = false;
            render();
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MIC);
            return;
        }
        if (!beginTurn()) return;
        reverse = backwards;
        if (!handsFree || result.length() == 0) {
            result.setText("");
            input.setText("");
        }
        listening = true;
        render();
        status.setText(R.string.mic_start);
        int ticket = generation;
        microphone.start(source(), new Microphone.Listener() {
            @Override public void update(String message) {
                if (ticket == generation && listening) {
                    status.setText(handsFree && message.startsWith("Listening")
                            ? getString(R.string.listening_for, source().name()) : message);
                }
            }
            @Override public void failed(String reason) {
                if (ticket == generation && listening) cancel(reason);
            }
            @Override public void heard(String sentence) {
                if (ticket != generation || !listening || !mayContinue()) return;
                listening = false;
                result.setText("");
                if (sentence.trim().isEmpty() || sentence.length() > 2000) {
                    cancel(getString(sentence.length() > 2000 ? R.string.speech_too_long : R.string.text_missing));
                    return;
                }
                input.setText(sentence);
                translate();
            }
        });
    }

    private void typeInstead(boolean backwards, String reason) {
        handsFree = pendingHandsFree = false;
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
        if (code == CLIP_MIC && !expired) {
            if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) {
                if (foreground) pronunciation();
                else clipOnResume = true;
            } else status.setText(R.string.dialect_record_denied);
        }
        if (code == MIC && !expired) {
            if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) {
                if (foreground) resumeGrantedMicrophone();
                else recordOnResume = true;
            } else typeInstead(pendingReply, "Microphone permission denied.");
        }
    }

    private void resumeGrantedMicrophone() {
        handsFree = pendingHandsFree;
        pendingHandsFree = false;
        record(pendingReply);
    }

    private void pronunciation() {
        if (!mayContinue() || !target().dialect() || result.length() == 0) return;
        cancel(lastMessage);
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, CLIP_MIC);
            return;
        }
        String text = result.getText().toString();
        dialogs.show(clips.editor(target().code, target().name(), text, () -> {
            if (mayContinue()) {
                lastMessage = pronunciationLabel(text);
                status.setText(lastMessage);
                render();
            }
        }));
    }

    private String pronunciationLabel(String text) {
        return getString(clips.has(target().code, text) ? R.string.dialect_recorded
                : phrases.bundledAudio(target().code, text) != null
                ? R.string.dialect_hakka_voice : R.string.dialect_no_clip);
    }

    private boolean persistPersonal() {
        String previous = savedPhrases.getString("pairs", "[]");
        if (savedPhrases.edit().putString("pairs", phrases.personalJson()).commit()) return true;
        phrases.restorePersonal(previous);
        return false;
    }

    private void addPhrase() {
        if (!mayContinue() || !dialectPair() || source().code.equals(target().code)) return;
        cancel(lastMessage);
        String initial = result.length() > 0 ? "" : input.getText().toString().trim();
        dialogs.addPhrase(source(), target(), initial, (original, meaning) -> {
            if (!mayContinue()) return getString(R.string.trial_expired);
            if (!phrases.addPersonal(source().code, original, target().code, meaning)) {
                return getString(R.string.dialect_duplicate);
            }
            if (!persistPersonal()) return getString(R.string.dialect_save_error);
            input.setText(original);
            translate();
            return null;
        });
    }

    private void removePhrase() {
        if (personalResult == null || !mayContinue()) return;
        cancel(lastMessage);
        dialogs.confirm(R.string.dialect_remove_confirm, () -> {
            if (!mayContinue()) return;
            phrases.removePersonal(personalResult);
            boolean saved = persistPersonal();
            reset();
            if (!saved) status.setText(R.string.dialect_save_error);
        });
    }

    private void erasePersonal() {
        if (!foreground) return;
        cancel(lastMessage);
        dialogs.confirm(R.string.dialect_clear_confirm, () -> {
            phrases.restorePersonal("[]");
            boolean cleared = persistPersonal() & clips.eraseAll();
            reset();
            status.setText(cleared ? R.string.dialect_erased : R.string.dialect_erase_error);
        });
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
            status.setText(dialectPair() ? R.string.dialect_empty : R.string.phrases_missing);
            return;
        }
        cancel(lastMessage);
        dialogs.phrases(phrases, source(), target(), large, selected -> {
            if (!mayContinue()) return;
            input.setText(selected);
            translate();
        });
    }

    private void translate() {
        if (listening || translating || !mayContinue()) return;
        String text = input.getText().toString().trim();
        if (text.isEmpty()) { status.setText(R.string.text_missing); return; }
        if (!beginTurn()) return;
        hideKeyboard();
        cancelWork("");
        result.setText("");
        personalResult = null;
        Language from = source(), to = target();
        if (from.code.equals(to.code)) {
            showResult(text, "Same language · Original text");
            return;
        }
        String phrase = phrases.lookup(text, from.code, to.code);
        if (phrase != null) {
            personalResult = phrases.personalMatch(text, from.code, to.code);
            String message = to.dialect() ? pronunciationLabel(phrase)
                    : personalResult != null ? getString(R.string.dialect_saved) : "Offline phrase";
            showResult(phrase, message);
            return;
        }
        if (dialectPair()) {
            cancel(getString(phrases.examples(from.code, to.code).isEmpty()
                    ? R.string.dialect_empty : R.string.dialect_unknown));
            return;
        }
        String money = from.locale.endsWith("-MY") ? Ringgit.translate(text, from.code, to.code) : null;
        if (money != null) {
            showResult(money, "Offline · Malaysian ringgit");
            return;
        }
        Gateway server = offline.isChecked() ? null : gateway;
        if (server != null && text.getBytes(StandardCharsets.UTF_8).length > 4800) {
            cancel("Too long for the gateway. Try a shorter sentence.");
            return;
        }
        if (server == null && !LocalModels.supports(from, to)) {
            cancel(offline.isChecked() ? "Use Phrasebook for this pair. Free-form translation needs a cloud gateway."
                    : "For this pair, use the phrasebook or connect a cloud gateway in settings.");
            return;
        }
        translating = true;
        render();
        if (server != null) {
            status.setText(R.string.cloud_progress);
            cloud(() -> server.translate(text, from, to),
                    translated -> showResult(translated, "Cloud translation"),
                    message -> {
                        if (LocalModels.supports(from, to)) {
                            useModel(from, to, text, true, message);
                        } else cancel("Translation failed. " + message);
                    });
        } else {
            useModel(from, to, text, offline.isChecked(), null);
        }
    }

    private void useModel(Language from, Language to, String text, boolean savedOnly, String cloudError) {
        if (!mayContinue()) return;
        if (savedOnly) status.setText(R.string.model_check);
        else status.setText(R.string.model_progress);
        handler.postDelayed(deadline, savedOnly ? 20_000 : 120_000);
        int ticket = generation;
        Consumer<String> success = translated -> {
            if (ticket == generation) showResult(translated,
                    cloudError != null ? "Cloud unavailable · Used saved model" : "On-device translation");
        };
        Runnable failure = () -> {
            if (ticket != generation) return;
            if (cloudError != null) cancel(cloudError + " No saved translation available.");
            else cancel("Open Offline languages to download this pair, or use Phrasebook.");
        };
        if (savedOnly) models.translateOffline(from, to, text, success, failure);
        else models.translate(from, to, text, success, failure);
    }

    private void showResult(String text, String message) {
        if (!mayContinue()) return;
        handler.removeCallbacks(deadline);
        translating = false;
        lastMessage = message;
        result.setText(text);
        status.setText(message);
        render();
        if (handsFree || (automatic.isChecked() && play.isEnabled())) playTranslation();
    }

    private void playTranslation() {
        if (result.length() == 0 || listening || translating || !beginTurn()) return;
        playing = true;
        render();
        Language language = target();
        String text = result.getText().toString();
        int ticket = generation;
        status.setText(getString(R.string.speaking, language.name()));
        Runnable done = () -> {
            if (ticket != generation || !playing || !mayContinue()) return;
            playing = false;
            render();
            if (!handsFree) {
                status.setText(lastMessage);
                return;
            }
            // Do not reopen the microphone during playback or its trailing audio.
            status.setText(getString(R.string.next_language, target().name()));
            handler.postDelayed(nextTurn, 800);
        };
        if (language.dialect()) {
            // Never send a Roman spelling to a Mandarin, Cantonese or generic Min Nan voice.
            byte[] audio = clips.read(language.code, text);
            String filename = phrases.bundledAudio(language.code, text);
            if (audio == null && filename != null) audio = bundledClip(filename);
            if (audio == null) {
                cancel(getString(R.string.dialect_no_clip));
                return;
            }
            voice.playMp3(audio, done, () -> {
                if (ticket == generation) cancel(getString(R.string.clip_play_error));
            });
            return;
        }
        voice.setOffline(offline.isChecked() || personalResult != null);
        voice.speak(text, language.locale, done, () -> {
            if (ticket != generation || !playing || !mayContinue()) return;
            Gateway server = offline.isChecked() ? null : gateway;
            if (dialectPair() || server == null || language.cloudVoice.isEmpty()) {
                cancel(lastMessage + " · Install a compatible " + language.name() + " voice for audio.");
                return;
            }
            status.setText(R.string.voice_progress);
            cloud(() -> server.audio(text, language.cloudVoice),
                    bytes -> voice.playMp3(bytes, done, () -> {
                        if (ticket == generation) cancel("Could not play cloud audio. Your translation is still available.");
                    }),
                    message -> cancel("Voice unavailable. " + message));
        });
    }

    private byte[] bundledClip(String name) {
        try (InputStream stream = getAssets().open("dialect_audio/" + name);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            for (int n; (n = stream.read(buffer)) != -1;) out.write(buffer, 0, n);
            return out.toByteArray();
        } catch (IOException unavailable) { return null; }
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
        if (handsFree && listening && result.length() > 0) reverse = !reverse;
        handsFree = false;
        cancelWork(message);
    }

    private void cancelWork(String message) {
        generation++;
        handler.removeCallbacks(nextTurn);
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
        if (clipOnResume) {
            clipOnResume = false;
            pronunciation();
        }
        if (recordOnResume) {
            recordOnResume = false;
            resumeGrantedMicrophone();
        }
    }

    @Override protected void onPause() {
        foreground = false;
        handler.removeCallbacks(trialTick);
        if (trial != null) trial.pause();
        if (clips != null) clips.stop();
        if (voice != null && (handsFree || listening || translating || playing)) cancel("Stopped");
        super.onPause();
    }

    @Override protected void onDestroy() {
        generation++;
        handler.removeCallbacksAndMessages(null);
        if (clips != null) clips.stop();
        if (dialogs != null) dialogs.dismiss();
        if (voice != null) voice.close();
        if (microphone != null) microphone.cancel();
        models.cancel();
        network.shutdownNow();
        super.onDestroy();
    }
}
