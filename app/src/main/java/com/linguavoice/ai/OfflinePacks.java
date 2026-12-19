package com.linguavoice.ai;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.common.model.RemoteModelManager;
import com.google.mlkit.nl.translate.TranslateRemoteModel;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** Pair-specific model preparation. Only an explicit tap can start network downloads here. */
final class OfflinePacks {
    private final AlertDialog dialog;
    private final Language from, to;
    private final TextView status, detail;
    private final ProgressBar progress;
    private final Button action;
    private final List<Language> missing = new ArrayList<>();

    static AlertDialog create(Activity owner, Language from, Language to) {
        return new OfflinePacks(owner, from, to).dialog;
    }

    private OfflinePacks(Activity owner, Language from, Language to) {
        this.from = from;
        this.to = to;
        View view = owner.getLayoutInflater().inflate(R.layout.offline_packs, null);
        dialog = new AlertDialog.Builder(owner)
                .setTitle(R.string.pack_title)
                .setView(view)
                .setNegativeButton(R.string.pack_done, null)
                .create();
        status = view.findViewById(R.id.pack_status);
        detail = view.findViewById(R.id.pack_detail);
        progress = view.findViewById(R.id.pack_progress);
        action = view.findViewById(R.id.pack_action);
        boolean supported = LocalModels.supports(from, to);
        boolean both = supported && LocalModels.supports(to, from);
        TextView pair = view.findViewById(R.id.pack_pair);
        pair.setText(owner.getString(both ? R.string.pack_pair_both : R.string.pack_pair_one,
                from.name(), to.name()));
        if (!supported) {
            int reason = from.modelCode().equals(to.modelCode()) ? R.string.pack_same
                    : "yue".equals(from.code) || "yue".equals(to.code)
                    ? R.string.pack_cantonese : R.string.pack_unsupported;
            show(R.string.pack_unavailable, reason, false, 0);
            return;
        }
        action.setOnClickListener(v -> {
            if (missing.isEmpty()) check(false);
            else download();
        });
        dialog.setOnShowListener(d -> check(false));
    }

    private void show(int title, int info, boolean busy, int button, Object... args) {
        status.setText(title);
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        detail.setVisibility(info == 0 ? View.GONE : View.VISIBLE);
        if (info != 0) detail.setText(detail.getResources().getString(info, args));
        action.setVisibility(button == 0 ? View.GONE : View.VISIBLE);
        if (button != 0) action.setText(button);
    }

    private void check(boolean afterDownload) {
        show(R.string.pack_checking, 0, true, 0);
        missing.clear();
        // The SDK may outlive the dialog, including when the trial ends during a download.
        WeakReference<OfflinePacks> ref = new WeakReference<>(this);
        try {
            Task<Set<TranslateRemoteModel>> list = RemoteModelManager.getInstance()
                    .getDownloadedModels(TranslateRemoteModel.class);
            Tasks.withTimeout(list, 20, TimeUnit.SECONDS).addOnCompleteListener(task -> {
                OfflinePacks ui = ref.get();
                if (ui == null || !ui.dialog.isShowing()) return;
                if (task.isSuccessful()) ui.checked(task.getResult(), afterDownload);
                else ui.checkFailed();
            });
        } catch (RuntimeException | LinkageError e) {
            checkFailed();
        }
    }

    private void checkFailed() {
        show(R.string.pack_check_failed, R.string.pack_check_failed_summary, false, R.string.pack_retry);
    }

    private void checked(Set<TranslateRemoteModel> models, boolean afterDownload) {
        Set<String> installed = new HashSet<>();
        for (TranslateRemoteModel model : models) installed.add(model.getLanguage());
        missing.addAll(needed(from, to, installed));
        if (missing.isEmpty()) {
            show(R.string.pack_ready, R.string.pack_ready_summary, false, 0);
            return;
        }
        List<String> names = new ArrayList<>();
        for (Language language : missing) names.add(language.name());
        show(afterDownload ? R.string.pack_download_failed : R.string.pack_needed,
                afterDownload ? R.string.pack_failed_summary : R.string.pack_needed_summary,
                false, afterDownload ? R.string.pack_retry : R.string.pack_download,
                String.join(", ", names));
    }

    static List<Language> needed(Language from, Language to, Set<String> installed) {
        List<Language> missing = new ArrayList<>();
        // ML Kit translates via English. It has no standalone English pack.
        for (Language language : new Language[]{from, to}) {
            String code = language.modelCode();
            if (!"en".equals(code) && !installed.contains(code)) missing.add(language);
        }
        return missing;
    }

    private void download() {
        show(R.string.pack_loading, R.string.pack_loading_summary, true, 0);
        WeakReference<OfflinePacks> ref = new WeakReference<>(this);
        try {
            RemoteModelManager manager = RemoteModelManager.getInstance();
            DownloadConditions conditions = new DownloadConditions.Builder().build();
            List<Task<Void>> downloads = new ArrayList<>();
            for (Language language : missing) {
                TranslateRemoteModel model = new TranslateRemoteModel.Builder(language.modelCode()).build();
                downloads.add(manager.download(model, conditions));
            }
            Tasks.withTimeout(Tasks.whenAll(downloads), 2, TimeUnit.MINUTES)
                    .addOnCompleteListener(done -> {
                        OfflinePacks ui = ref.get();
                        // Recheck on success and on partial failure. Retry only missing packs.
                        if (ui != null && ui.dialog.isShowing()) ui.check(true);
                    });
        } catch (RuntimeException | LinkageError e) {
            check(true);
        }
    }
}
