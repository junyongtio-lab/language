package com.linguavoice.ai;

import com.google.android.gms.tasks.Task;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;
import java.util.List;
import java.util.function.Consumer;

/** Downloads are controlled by ML Kit. Cancellation detaches the UI and closes the translator. */
final class LocalModels {
    private Translator current;

    static boolean supports(Language from, Language to) {
        if (from.dialect() || to.dialect()) return false;
        List<String> supported = TranslateLanguage.getAllLanguages();
        return !from.modelCode().equals(to.modelCode()) && supported.contains(from.modelCode())
                && supported.contains(to.modelCode()) && !"zh-TW".equals(to.code);
    }

    void translate(Language from, Language to, String text, Consumer<String> success, Runnable failure) {
        translate(from, to, text, true, success, failure);
    }

    /** Uses only models already on this phone. Missing models surface through failure. */
    void translateOffline(Language from, Language to, String text, Consumer<String> success, Runnable failure) {
        translate(from, to, text, false, success, failure);
    }

    private void translate(Language from, Language to, String text, boolean allowDownload,
                           Consumer<String> success, Runnable failure) {
        cancel();
        if (!supports(from, to)) {
            failure.run();
            return;
        }
        try {
            current = Translation.getClient(new TranslatorOptions.Builder()
                    .setSourceLanguage(from.modelCode()).setTargetLanguage(to.modelCode()).build());
            Translator session = current;
            Task<String> result;
            if (allowDownload) {
                result = session.downloadModelIfNeeded().onSuccessTask(unused -> {
                    if (session != current) throw new IllegalStateException("Cancelled");
                    return session.translate(text);
                });
            } else {
                result = session.translate(text);
            }
            result.addOnCompleteListener(task -> {
                if (session != current) return;
                cancel();
                if (task.isSuccessful() && task.getResult() != null && !task.getResult().trim().isEmpty()) {
                    success.accept(task.getResult());
                } else failure.run();
            });
        } catch (RuntimeException | LinkageError e) {
            cancel();
            failure.run();
        }
    }

    void cancel() {
        if (current != null) {
            Translator old = current;
            current = null;
            old.close();
        }
    }
}
