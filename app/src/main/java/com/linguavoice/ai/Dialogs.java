package com.linguavoice.ai;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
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

    void choose(String title, List<Language> languages, Consumer<Language> selected) {
        LinearLayout body = form();
        EditText search = new EditText(owner);
        search.setHint("Search languages or locales");
        search.setSingleLine();
        search.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        body.addView(search);
        ListView list = new ListView(owner);
        body.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView empty = new TextView(owner);
        empty.setText(R.string.search_empty);
        body.addView(empty);
        list.setEmptyView(empty);
        ArrayAdapter<Language> adapter = new ArrayAdapter<>(owner,
                android.R.layout.simple_list_item_1, new ArrayList<>(languages));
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
            for (Language language : languages) {
                String keys = language.label + " " + language.code + " " + language.locale;
                if (language.code.startsWith("zh-")) keys += " Chinese";
                if (language.code.equals("ms")) keys += " Bahasa Melayu";
                if (keys.toLowerCase(Locale.ROOT).contains(query)) adapter.add(language);
            }
            adapter.notifyDataSetChanged();
            list.setSelection(0);
        });
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        show(dialog);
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
