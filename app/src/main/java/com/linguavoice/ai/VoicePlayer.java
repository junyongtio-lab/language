package com.linguavoice.ai;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaDataSource;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Locale;
import java.util.Set;

/** One active utterance. Calls and completion callbacks run on the main thread. */
final class VoicePlayer implements SpeechOutput {
    private static final AudioAttributes SPEECH = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build();

    private final Handler main = new Handler(Looper.getMainLooper());
    private TextToSpeech tts;
    private boolean initializing = true, ready, closed;
    private boolean offline, slow;
    private static final float SLOW_RATE = 0.8f;
    private Runnable pending;
    private MediaPlayer media;
    private long sequence;
    private String currentId;
    private Runnable done, unavailable, timeout;
    private long speechTimeoutMs;

    VoicePlayer(Context context) {
        try {
            // Some engines can signal failure before the constructor returns.
            tts = new TextToSpeech(context.getApplicationContext(),
                    status -> main.post(() -> initialized(status)));
        } catch (RuntimeException noEngine) {
            initializing = false;
        }
    }

    @Override public void setOffline(boolean offline) {
        if (this.offline != offline) stop();
        this.offline = offline;
    }

    @Override public void setSlow(boolean slow) {
        this.slow = slow;
    }

    private void initialized(int status) {
        if (closed) return;
        initializing = false;
        if (status == TextToSpeech.SUCCESS && tts != null) {
            try {
                tts.setAudioAttributes(SPEECH);
                ready = tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) {
                        main.post(() -> {
                            if (id != null && id.equals(currentId)) armTimeout(id, speechTimeoutMs);
                        });
                    }
                    @Override public void onDone(String id) {
                        main.post(() -> finish(id, true));
                    }
                    @SuppressWarnings("deprecation") // Required by UtteranceProgressListener.
                    @Override public void onError(String id) {
                        onError(id, TextToSpeech.ERROR);
                    }
                    @Override public void onError(String id, int errorCode) {
                        main.post(() -> finish(id, false));
                    }
                    @Override public void onStop(String id, boolean interrupted) {
                        main.post(() -> finish(id, false));
                    }
                }) == TextToSpeech.SUCCESS;
            } catch (RuntimeException engineError) {
                ready = false;
            }
        }
        Runnable next = pending;
        pending = null;
        if (next != null) next.run();
    }

    @Override public void speak(String text, String localeTag, Runnable onDone, Runnable onUnavailable) {
        if (closed) return;
        String id = begin(onDone, onUnavailable);
        if (initializing) {
            pending = () -> speakNow(id, text, localeTag);
        } else {
            speakNow(id, text, localeTag);
        }
    }

    private void speakNow(String id, String text, String localeTag) {
        try {
            if (ready && !text.isEmpty() && text.length() <= TextToSpeech.getMaxSpeechInputLength()
                    && selectVoice(Locale.forLanguageTag(localeTag))) {
                tts.setSpeechRate(slow ? SLOW_RATE : 1f);
                speechTimeoutMs = 20_000L + (slow ? 625L : 500L) * text.length();
                armTimeout(id, 15_000L);
                if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.SUCCESS) {
                    return;
                }
            }
        } catch (RuntimeException engineError) {
            // A missing or broken device engine must leave the translation usable.
        }
        main.post(() -> finish(id, false));
    }

    private static boolean installed(Voice voice) {
        return voice != null && (voice.getFeatures() == null
                || !voice.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED));
    }

    private int score(Locale target, Voice voice) {
        return installed(voice)
                ? VoiceLocale.score(target, voice.getLocale(), voice.isNetworkConnectionRequired(), offline)
                : -1;
    }

    private boolean selectVoice(Locale target) {
        Set<Voice> voices = tts.getVoices();
        if (voices != null) {
            ArrayList<Voice> candidates = new ArrayList<>();
            for (Voice voice : voices) {
                if (score(target, voice) >= 0) candidates.add(voice);
            }
            candidates.sort(Comparator.<Voice>comparingInt(v -> score(target, v))
                    .thenComparingInt(Voice::getQuality).reversed());
            for (Voice voice : candidates) {
                // Some engines report success but substitute a different dialect or network voice.
                if (tts.setVoice(voice) == TextToSpeech.SUCCESS && score(target, tts.getVoice()) >= 0) {
                    return true;
                }
            }
        }
        // Do not let setLanguage pick an unverified online engine in offline mode.
        return !offline && tts.setLanguage(target) >= TextToSpeech.LANG_AVAILABLE
                && score(target, tts.getVoice()) >= 0;
    }

    @Override public void playMp3(byte[] audio, Runnable onDone, Runnable onUnavailable) {
        if (closed) return;
        String id = begin(onDone, onUnavailable);
        if (audio == null || audio.length == 0) {
            main.post(() -> finish(id, false));
            return;
        }
        try {
            media = new MediaPlayer();
            media.setAudioAttributes(SPEECH);
            media.setOnErrorListener((player, what, extra) -> {
                finish(id, false);
                return true;
            });
            media.setOnCompletionListener(player -> finish(id, true));
            media.setOnPreparedListener(player -> {
                if (!id.equals(currentId)) return;
                try {
                    if (slow) {
                        try {
                            player.setPlaybackParams(new PlaybackParams().setSpeed(SLOW_RATE).setPitch(1f));
                        } catch (IllegalArgumentException | IllegalStateException unsupported) {
                            // Some device decoders support normal speed only.
                        }
                    }
                    long duration = (long)(player.getDuration() / (slow ? SLOW_RATE : 1f));
                    armTimeout(id, 15_000L + Math.max(60_000L, duration));
                    player.start();
                } catch (RuntimeException playbackError) {
                    finish(id, false);
                }
            });
            // Decode directly from memory. A stop or crash cannot leave a cache file.
            media.setDataSource(new MediaDataSource() {
                @Override public long getSize() { return audio.length; }
                @Override public int readAt(long position, byte[] buffer, int offset, int size) {
                    if (size == 0) return 0;
                    if (position < 0 || position >= audio.length) return -1;
                    int count = Math.min(size, audio.length - (int) position);
                    System.arraycopy(audio, (int) position, buffer, offset, count);
                    return count;
                }
                @Override public void close() {}
            });
            media.prepareAsync();
        } catch (RuntimeException invalidMedia) {
            main.post(() -> finish(id, false));
        }
    }

    private String begin(Runnable onDone, Runnable onUnavailable) {
        stop();
        done = onDone;
        unavailable = onUnavailable;
        currentId = Long.toString(++sequence);
        armTimeout(currentId, 10_000L);
        return currentId;
    }

    private void armTimeout(String id, long ms) {
        if (timeout != null) main.removeCallbacks(timeout);
        timeout = () -> finish(id, false);
        main.postDelayed(timeout, ms);
    }

    private void finish(String id, boolean success) {
        if (id == null || !id.equals(currentId)) return;
        // If binding timed out, fall back promptly on later turns until init succeeds.
        if (pending != null) initializing = false;
        Runnable callback = success ? done : unavailable;
        stop();
        callback.run();
    }

    @Override public void stop() {
        if (currentId == null) return;
        // Invalidate first. Engine callbacks for a cancelled turn may arrive much later.
        currentId = null;
        pending = done = unavailable = null;
        main.removeCallbacks(timeout);
        timeout = null;
        if (media != null) {
            media.release();
            media = null;
        } else if (ready) {
            try {
                tts.stop();
            } catch (RuntimeException disconnected) {
                ready = false;
            }
        }
    }

    @Override public void close() {
        closed = true;
        stop();
        if (tts != null) {
            try {
                tts.shutdown();
            } catch (RuntimeException disconnected) {
                // No remaining work if the engine service has already disappeared.
            }
            tts = null;
        }
    }
}
