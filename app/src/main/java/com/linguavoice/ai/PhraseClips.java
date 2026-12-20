package com.linguavoice.ai;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/** User-supplied pronunciation for an exact phrase. Audio never goes to a speech service. */
final class PhraseClips {
    private final Activity owner;
    private final Store store;
    private Editor active;

    PhraseClips(Activity owner) {
        this.owner = owner;
        store = new Store(new File(owner.getNoBackupFilesDir(), "pronunciations"));
    }

    boolean has(String code, String text) { return Store.valid(store.file(code, text)); }

    byte[] read(String code, String text) { return store.read(code, text); }

    AlertDialog editor(String code, String dialectName, String text) {
        return editor(code, dialectName, text, () -> {});
    }

    AlertDialog editor(String code, String dialectName, String text, Runnable changed) {
        stop();
        active = new Editor(store.file(code, text), dialectName, text, changed);
        return active;
    }

    void stop() {
        if (active != null) active.dismiss();
    }

    /** The caller asks for confirmation. Deletion remains available after trial expiry. */
    boolean eraseAll() {
        stop();
        return store.eraseAll();
    }

    static final class Store {
        private static final int LIMIT = 256 * 1024;
        final File draft;
        private final File directory;

        Store(File directory) {
            this.directory = directory;
            draft = new File(directory, ".draft.m4a");
            // Recover an interrupted session without exposing its draft as a saved clip.
            discard();
        }

        File file(String code, String text) {
            try {
                byte[] key = (code + "\0" + text).getBytes(StandardCharsets.UTF_8);
                byte[] hash = MessageDigest.getInstance("SHA-256").digest(key);
                String name = Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
                return new File(directory, name + ".m4a");
            } catch (NoSuchAlgorithmException impossible) {
                throw new AssertionError(impossible);
            }
        }

        static boolean valid(File file) {
            long size = file.length();
            return file.isFile() && size > 0 && size <= LIMIT;
        }

        void prepare() throws IOException {
            Files.createDirectories(directory.toPath());
            Files.deleteIfExists(draft.toPath());
        }

        void discard() {
            try { Files.deleteIfExists(draft.toPath()); }
            catch (IOException ignored) { /* Retry on the next use. */ }
        }

        void save(File target) throws IOException {
            if (!valid(draft)) throw new IOException("Invalid draft");
            // Same directory on private storage. Leave the last saved pronunciation
            // intact if the recording failed or the user left before pressing Save.
            Files.move(draft.toPath(), target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        }

        boolean eraseAll() {
            if (!directory.exists()) return true;
            File[] files = directory.listFiles();
            if (files == null) return false;
            boolean deleted = true;
            for (File file : files) {
                if (file.getName().endsWith(".m4a") && !file.delete()) deleted = false;
            }
            return deleted;
        }

        byte[] read(String code, String text) {
            File saved = file(code, text);
            try { return valid(saved) ? Files.readAllBytes(saved.toPath()) : null; }
            catch (IOException unavailable) { return null; }
        }
    }

    private final class Editor extends AlertDialog {
        private final File saved;
        private final Runnable changed;
        private final Handler timer = new Handler(Looper.getMainLooper());
        private final TextView status;
        private final Button record, preview, save, delete;
        private final View controls, confirmation;
        private MediaRecorder recorder;
        private MediaPlayer player;
        private long end;
        private boolean pending;

        Editor(File saved, String dialect, String text, Runnable changed) {
            super(owner);
            this.saved = saved;
            this.changed = changed;
            setTitle(owner.getString(R.string.clip_title, dialect));
            View view = owner.getLayoutInflater().inflate(R.layout.phrase_clip, new android.widget.FrameLayout(owner), false);
            setView(view);
            setButton(DialogInterface.BUTTON_NEGATIVE, owner.getString(android.R.string.cancel),
                    (DialogInterface.OnClickListener) null);
            ((TextView) view.findViewById(R.id.clip_text)).setText(text);
            status = view.findViewById(R.id.clip_status);
            controls = view.findViewById(R.id.clip_controls);
            confirmation = view.findViewById(R.id.clip_confirmation);
            record = view.findViewById(R.id.clip_record);
            preview = view.findViewById(R.id.clip_preview);
            save = view.findViewById(R.id.clip_save);
            delete = view.findViewById(R.id.clip_delete);
            record.setOnClickListener(v -> {
                if (recorder == null) startRecording();
                else finishRecording();
            });
            preview.setOnClickListener(v -> {
                if (player == null) listen();
                else endPreview(false);
            });
            save.setOnClickListener(v -> {
                try {
                    store.save(saved);
                    complete(R.string.clip_saved);
                } catch (IOException e) { status.setText(R.string.clip_save_error); }
            });
            delete.setOnClickListener(v -> {
                controls.setVisibility(View.GONE);
                confirmation.setVisibility(View.VISIBLE);
                status.setText(R.string.clip_ask_delete);
            });
            view.findViewById(R.id.clip_keep).setOnClickListener(v -> render());
            view.findViewById(R.id.clip_confirm).setOnClickListener(v -> {
                try {
                    Files.deleteIfExists(saved.toPath());
                    complete(R.string.clip_deleted);
                } catch (IOException e) { status.setText(R.string.clip_delete_error); }
            });
            render();
        }

        private void complete(int message) {
            dismiss();
            Toast.makeText(owner, message, Toast.LENGTH_SHORT).show();
            changed.run();
        }

        private void render() {
            boolean existing = Store.valid(saved);
            boolean listening = player != null;
            controls.setVisibility(View.VISIBLE);
            confirmation.setVisibility(View.GONE);
            record.setText(recorder != null ? R.string.clip_stop
                    : pending ? R.string.clip_retake : R.string.clip_record);
            record.setEnabled(!listening);
            preview.setVisibility(recorder == null && (pending || existing) ? View.VISIBLE : View.GONE);
            preview.setText(listening ? R.string.clip_stop_preview : R.string.clip_preview);
            save.setVisibility(pending ? View.VISIBLE : View.GONE);
            save.setEnabled(!listening);
            save.setText(existing ? R.string.clip_replace : R.string.clip_save);
            delete.setVisibility(existing && !pending && recorder == null ? View.VISIBLE : View.GONE);
            delete.setEnabled(!listening);
            status.setText(pending ? R.string.clip_draft
                    : existing ? R.string.clip_existing : R.string.clip_ready);
        }

        @SuppressWarnings("deprecation") // Android 8–11 use the no-argument constructor.
        private void startRecording() {
            if (owner.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED) {
                status.setText(R.string.clip_error);
                return;
            }
            pending = false;
            try {
                store.prepare();
                recorder = Build.VERSION.SDK_INT >= 31 ? new MediaRecorder(owner) : new MediaRecorder();
                recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
                recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                recorder.setAudioSamplingRate(16000);
                recorder.setAudioEncodingBitRate(64000);
                recorder.setOutputFile(store.draft);
                // The hardware limit also protects against a blocked UI thread.
                recorder.setMaxDuration(10_500);
                recorder.setOnErrorListener((r, what, extra) -> {
                    if (r == recorder) recordingFailed();
                });
                recorder.prepare();
                recorder.start();
                end = SystemClock.elapsedRealtime() + 10_000;
                render();
                tick();
            } catch (IOException | RuntimeException e) { recordingFailed(); }
        }

        private void tick() {
            if (recorder == null) return;
            long left = end - SystemClock.elapsedRealtime();
            if (left <= 0) { finishRecording(); return; }
            status.setText(owner.getString(R.string.clip_recording, (left + 999) / 1000));
            timer.postDelayed(this::tick, Math.min(1000, left));
        }

        private void finishRecording() {
            try {
                recorder.stop();
                releaseRecorder();
                if (!Store.valid(store.draft)) { recordingFailed(); return; }
                pending = true;
                render();
            } catch (RuntimeException shortRecording) { recordingFailed(); }
        }

        private void recordingFailed() {
            releaseRecorder();
            store.discard();
            pending = false;
            render();
            status.setText(R.string.clip_error);
        }

        private void releaseRecorder() {
            timer.removeCallbacksAndMessages(null);
            MediaRecorder old = recorder;
            recorder = null;
            if (old != null) old.release();
        }

        private void listen() {
            try {
                player = new MediaPlayer();
                player.setOnErrorListener((p, what, extra) -> {
                    if (p == player) endPreview(true);
                    return true;
                });
                player.setOnCompletionListener(p -> { if (p == player) endPreview(false); });
                player.setOnPreparedListener(p -> {
                    if (p != player) return;
                    try { p.start(); }
                    catch (RuntimeException e) { endPreview(true); }
                });
                player.setDataSource((pending ? store.draft : saved).getAbsolutePath());
                render();
                player.prepareAsync();
            } catch (IOException | RuntimeException e) { endPreview(true); }
        }

        private void releasePlayer() {
            MediaPlayer old = player;
            player = null;
            if (old != null) old.release();
        }

        private void endPreview(boolean failed) {
            releasePlayer();
            render();
            if (failed) status.setText(R.string.clip_play_error);
        }

        @Override protected void onStop() {
            releaseRecorder();
            releasePlayer();
            store.discard();
            if (active == this) active = null;
            super.onStop();
        }
    }
}
