package com.linguavoice.ai;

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
        List<String> supported = TranslateLanguage.getAllLanguages();
        return !from.modelCode().equals(to.modelCode()) && supported.contains(from.modelCode())
                && supported.contains(to.modelCode()) && !"zh-TW".equals(to.code);
    }

    void translate(Language from, Language to, String text, Consumer<String> success, Runnable failure) {
        cancel();
        try {
            current = Translation.getClient(new TranslatorOptions.Builder()
                    .setSourceLanguage(from.modelCode()).setTargetLanguage(to.modelCode()).build());
            Translator session = current;
            session.downloadModelIfNeeded().onSuccessTask(unused -> {
                if (session != current) throw new IllegalStateException("Cancelled");
                return session.translate(text);
            }).addOnCompleteListener(task -> {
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
