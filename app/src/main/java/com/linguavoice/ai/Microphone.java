package com.linguavoice.ai;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognitionSupport;
import android.speech.RecognitionSupportCallback;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Only the active recognizer may complete a turn. All operations run on the UI thread. */
class Microphone {
    interface Listener {
        void update(String message);
        void heard(String sentence);
        void failed(String reason);
    }

    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private SpeechRecognizer active;
    private Listener listener;
    private boolean offline;
    private Runnable pendingStart;
    private final Runnable timeout = () -> fail("Microphone timed out. Tap to retry or type instead.");

    Microphone(Context context) { this.context = context; }

    void setOffline(boolean offline) {
        if (this.offline != offline) cancel();
        this.offline = offline;
    }

    boolean available() {
        try {
            return offline ? Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
                    : SpeechRecognizer.isRecognitionAvailable(context);
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    void start(Language language, Listener callback) {
        cancel();
        if (language.dialect()) {
            callback.failed("Choose a dialect phrase or type it.");
            return;
        }
        listener = callback;
        listen(language, language.recognitionLocales(Collections.emptyList()), 0);
    }

    private void listen(Language language, List<String> tags, int index) {
        try {
            SpeechRecognizer session;
            if (offline) {
                // EXTRA_PREFER_OFFLINE alone is advisory. Never create a network-capable
                // recognizer when the user has selected offline mode.
                if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
                    fail("Offline speech needs an on-device recognizer. Type instead.");
                    return;
                }
                session = SpeechRecognizer.createOnDeviceSpeechRecognizer(context);
            } else {
                session = SpeechRecognizer.createSpeechRecognizer(context);
            }
            active = session;
            if (Build.VERSION.SDK_INT >= 33 && index == 0 && language.localSpeech()) {
                checkSupport(session, language, tags);
            } else {
                begin(session, language, tags, index);
            }
        } catch (RuntimeException e) {
            fail("Could not start speech recognition. Check your device settings.");
        }
    }

    private Intent request(Language language, String tag) {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
        if (offline) intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true);
        if (Build.VERSION.SDK_INT >= 33 && language.localSpeech()) {
            intent.putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, language.speechHints());
        }
        return intent;
    }

    @androidx.annotation.RequiresApi(33)
    private void checkSupport(SpeechRecognizer session, Language language, List<String> defaults) {
        // Some recognizers do not implement support discovery. Bound the wait on each turn.
        pendingStart = () -> begin(session, language, defaults, 0);
        handler.postDelayed(pendingStart, 750);
        try {
            session.checkRecognitionSupport(request(language, language.locale), handler::post,
                    new RecognitionSupportCallback() {
                        @Override public void onSupportResult(RecognitionSupport support) {
                            if (session != active || pendingStart == null) return;
                            List<String> available = new ArrayList<>(support.getInstalledOnDeviceLanguages());
                            if (!offline) available.addAll(support.getOnlineLanguages());
                            begin(session, language, language.recognitionLocales(available), 0);
                        }
                        @Override public void onError(int error) {
                            if (session == active && pendingStart != null) pendingStart.run();
                        }
                    });
        } catch (RuntimeException unsupported) {
            if (session == active && pendingStart != null) pendingStart.run();
        }
    }

    private void clearPendingStart() {
        if (pendingStart != null) handler.removeCallbacks(pendingStart);
        pendingStart = null;
    }

    private void begin(SpeechRecognizer session, Language language, List<String> tags, int index) {
        if (session != active) return;
        clearPendingStart();
        String tag = tags.get(index);
        try {
            session.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) {
                    if (session == active) listener.update("Listening · " + tag);
                }
                @Override public void onBeginningOfSpeech() {}
                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onRmsChanged(float volume) {}
                @Override public void onEndOfSpeech() {
                    if (session == active) finishing();
                }
                @Override public void onResults(Bundle results) {
                    if (session != active) return;
                    String text = bestResult(results == null ? null :
                            results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION));
                    Listener target = listener;
                    cancel();
                    if (text == null) target.failed("No words recognised. Try again or type.");
                    else target.heard(text);
                }
                @Override public void onError(int error) {
                    if (session != active) return;
                    boolean languageError = Build.VERSION.SDK_INT >= 31
                            && (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED
                            || error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE);
                    if (languageError && index + 1 < tags.size()) {
                        release();
                        listener.update("Trying " + tags.get(index + 1) + " speech recognition…");
                        listen(language, tags, index + 1);
                    } else if (languageError && offline) {
                        fail("Download an offline speech pack for " + language.name() + " or type instead.");
                    } else fail(explain(error));
                }
                @Override public void onPartialResults(Bundle partial) {}
                @Override public void onEvent(int type, Bundle params) {}
            });
            handler.postDelayed(timeout, 45_000);
            session.startListening(request(language, tag));
        } catch (RuntimeException e) {
            fail("Could not start speech recognition. Check your device settings.");
        }
    }

    static String bestResult(List<String> choices) {
        if (choices != null) {
            for (String item : choices) if (item != null && !item.trim().isEmpty()) return item.trim();
        }
        return null;
    }

    static String explain(int error) {
        return switch (error) {
            case SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                    "No words recognised. Try again or type.";
            case SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                    "Speech service is offline. Check your connection or type.";
            case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                    "Speech unavailable for this language. Try a different region or type.";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                    "Enable microphone access in Android settings or type.";
            case SpeechRecognizer.ERROR_AUDIO, SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                    "Microphone busy. Close other recording apps and retry.";
            default -> "Speech service unavailable. Try again or type.";
        };
    }

    private void finishing() {
        handler.removeCallbacks(timeout);
        handler.postDelayed(timeout, 12_000);
        listener.update("Recognising speech…");
    }

    void finish() {
        if (active == null) return;
        if (pendingStart != null) {
            fail("Microphone stopped before recording began.");
            return;
        }
        try {
            finishing();
            active.stopListening();
        } catch (RuntimeException e) {
            fail("Could not finish recording. Please try again.");
        }
    }

    private void fail(String message) {
        Listener target = listener;
        cancel();
        if (target != null) target.failed(message);
    }

    private void release() {
        clearPendingStart();
        handler.removeCallbacks(timeout);
        SpeechRecognizer session = active;
        active = null;
        if (session != null) {
            try { session.cancel(); } catch (RuntimeException ignored) {}
            try { session.destroy(); } catch (RuntimeException ignored) {}
        }
    }

    void cancel() {
        listener = null;
        release();
    }
}
