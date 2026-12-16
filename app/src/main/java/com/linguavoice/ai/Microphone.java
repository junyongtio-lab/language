package com.linguavoice.ai;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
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
    private final Runnable timeout = () -> fail("Microphone timed out. Tap to retry or type instead.");

    Microphone(Context context) { this.context = context; }

    boolean available() { return SpeechRecognizer.isRecognitionAvailable(context); }

    void start(Language language, Listener callback) {
        cancel();
        listener = callback;
        listen(language.locale, language.recognitionFallback());
    }

    private void listen(String tag, String fallback) {
        try {
            SpeechRecognizer session = SpeechRecognizer.createSpeechRecognizer(context);
            active = session;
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
                    if (fallback != null && (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                            error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)) {
                        release();
                        listener.update("Trying " + fallback + " speech recognition…");
                        listen(fallback, null);
                    } else fail(explain(error));
                }
                @Override public void onPartialResults(Bundle partial) {}
                @Override public void onEvent(int type, Bundle params) {}
            });
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
            handler.postDelayed(timeout, 45_000);
            session.startListening(intent);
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
