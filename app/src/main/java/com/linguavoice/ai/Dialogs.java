package com.linguavoice.ai;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.Editable;
import android.text.InputType;
import android.text.InputFilter;
import android.view.inputmethod.EditorInfo;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.BiFunction;
import java.util.function.Function;

final class Dialogs {
    private final Activity owner;
    private AlertDialog current;

    Dialogs(Activity owner) { this.owner = owner; }

    void show(AlertDialog dialog) {
        dismiss();
        current = dialog;
        dialog.setOnDismissListener(d -> {
            if (current == dialog) current = null;
        });
        dialog.show();
    }

    void dismiss() {
        if (current != null) current.dismiss();
        current = null;
    }

    private LinearLayout form() {
        LinearLayout body = new LinearLayout(owner);
        body.setOrientation(LinearLayout.VERTICAL);
        int px = (int) (20 * owner.getResources().getDisplayMetrics().density);
        body.setPadding(px, px/2, px, 0);
        return body;
    }

    static void onEdit(EditText field, Runnable action) {
        field.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(Editable text) { action.run(); }
        });
    }

    void choose(String title, List<Language> languages, boolean large, Consumer<Language> selected) {
        picker(title, "Search languages or locales", R.string.search_empty, large, query -> {
            List<Language> matches = new ArrayList<>();
            for (Language language : languages) {
                String keys = language.label + " " + language.code + " " + language.locale + " " + language.keywords;
                if (language.code.startsWith("zh-")) keys += " Chinese 中文 华语 華語 普通话 普通話";
                if (language.code.equals("yue")) keys += " 廣東話 广东话 粤语 粵語 廣府話 广府话";
                if (language.code.equals("ms")) keys += " Bahasa Melayu BM 马来语 馬來語";
                if (language.code.equals("en")) keys += " Bahasa Inggeris 英语 英語 英文";
                if (keys.toLowerCase(Locale.ROOT).contains(query)) matches.add(language);
            }
            return matches;
        }, selected);
    }

    void phrases(PhraseBook book, Language source, Language target, boolean large, Consumer<String> picked) {
        String hint = source.dialect() || target.dialect()
                ? "Search either language or English" : owner.getString(R.string.search_phrase);
        picker(source.name() + " → " + target.name(), hint,
                R.string.no_phrase, large, query -> book.search(source.code, target.code, query), picked);
    }

    private <T> void picker(String title, String hint, int emptyMessage, boolean large,
                            Function<String, List<T>> matches, Consumer<T> selected) {
        LinearLayout body = form();
        EditText search = new EditText(owner);
        search.setHint(hint);
        search.setSingleLine();
        search.setTextSize(large ? 20 : 16);
        search.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        body.addView(search);
        ListView list = new ListView(owner);
        body.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView empty = new TextView(owner);
        empty.setText(emptyMessage);
        body.addView(empty);
        list.setEmptyView(empty);
        ArrayAdapter<T> adapter = new ArrayAdapter<T>(owner, android.R.layout.simple_list_item_1,
                matches.apply("")) {
            @Override public View getView(int pos, View recycled, ViewGroup parent) {
                TextView row = (TextView) super.getView(pos, recycled, parent);
                row.setTextSize(large ? 22 : 18);
                row.setSingleLine(false);
                row.setPadding(0, 12, 0, 12);
                return row;
            }
        };
        list.setAdapter(adapter);
        AlertDialog dialog = new AlertDialog.Builder(owner).setTitle(title)
                .setView(body).setNegativeButton("Cancel", null).create();
        list.setOnItemClickListener((parent, view, position, id) -> {
            selected.accept(adapter.getItem(position));
            dialog.dismiss();
        });
        onEdit(search, () -> {
            String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);
            adapter.setNotifyOnChange(false);
            adapter.clear();
            adapter.addAll(matches.apply(query));
            adapter.notifyDataSetChanged();
            list.setSelection(0);
        });
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        show(dialog);
    }

    private EditText phraseField(LinearLayout body, String label) {
        TextView title = new TextView(owner);
        title.setText(label);
        body.addView(title);
        EditText field = new EditText(owner);
        field.setHint(label);
        field.setSingleLine();
        field.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        field.setSaveEnabled(false);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(180)});
        body.addView(field);
        return field;
    }

    void addPhrase(Language source, Language target, String initial, BiFunction<String,String,String> save) {
        LinearLayout body = form();
        EditText from = phraseField(body, source.name());
        EditText to = phraseField(body, target.name());
        if (initial.length() <= 180) from.setText(initial);
        TextView note = new TextView(owner);
        note.setText(R.string.dialect_privacy);
        body.addView(note);
        ScrollView scroll = new ScrollView(owner);
        scroll.addView(body);
        AlertDialog dialog = new AlertDialog.Builder(owner).setTitle(R.string.dialect_add)
                .setView(scroll).setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.clip_save, null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        show(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String error = save.apply(from.getText().toString().trim(), to.getText().toString().trim());
            if (error == null) dialog.dismiss();
            else to.setError(error);
        });
    }

    void confirm(int message, Runnable action) {
        show(new AlertDialog.Builder(owner).setMessage(message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.clip_confirm, (d, w) -> action.run()).create());
    }

    void settings(Gateway current, Consumer<Gateway> change) {
        LinearLayout body = form();
        TextView info = new TextView(owner);
        info.setText(R.string.gateway_info);
        body.addView(info);
        EditText url = new EditText(owner);
        url.setHint("https://your-server.example");
        url.setSingleLine();
        url.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        if (current != null) url.setText(current.address());
        body.addView(url);
        EditText token = new EditText(owner);
        token.setHint("Private tester token");
        token.setSingleLine();
        token.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        token.setSaveEnabled(false);
        token.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        body.addView(token);
        ScrollView scroll = new ScrollView(owner);
        scroll.addView(body);
        AlertDialog dialog = new AlertDialog.Builder(owner).setTitle("Translation settings")
                .setView(scroll).setNegativeButton("Cancel", null)
                .setNeutralButton("On device", (d, w) -> change.accept(null))
                .setPositiveButton("Connect", null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        show(dialog);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                Gateway gateway = new Gateway(url.getText().toString().trim(), token.getText().toString());
                change.accept(gateway);
                dialog.dismiss();
            } catch (IllegalArgumentException e) {
                url.setError("Use HTTPS and a 24–512 character ASCII token without spaces.");
            }
        });
    }
}
