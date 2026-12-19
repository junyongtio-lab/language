package com.linguavoice.ai;

/** Speech transport for the active turn. Stopping invalidates pending callbacks. */
interface SpeechOutput {
    default void setOffline(boolean offline) {}
    default void setSlow(boolean slow) {}
    void speak(String text, String localeTag, Runnable onDone, Runnable onUnavailable);
    void playMp3(byte[] audio, Runnable onDone, Runnable onUnavailable);
    void stop();
    void close();
}
