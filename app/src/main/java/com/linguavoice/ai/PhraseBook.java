package com.linguavoice.ai;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Locale;

final class PhraseBook {
    private final List<JSONObject> rows = new ArrayList<>();

    private final Map<String, JSONObject> byText = new HashMap<>();

    PhraseBook(String phrases, String demo) throws JSONException {
        JSONArray data = new JSONArray(phrases);
        for (int i = 0; i < data.length(); i++) rows.add(data.getJSONObject(i));
        rows.add(new JSONObject(demo));
        for (JSONObject row : rows) {
            for (java.util.Iterator<String> it = row.keys(); it.hasNext(); ) {
                String code = it.next();
                byText.put(code + ":" + normalize(row.getString(code)), row);
            }
        }
    }

    private static String normalize(String text) {
        // Ignore common recognition punctuation but preserve numbers and internal word boundaries.
        String clean = Normalizer.normalize(text, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT).replace('’', '\'')
                .replaceAll("[,、]", " ").replaceAll("[。.!?]+$", "")
                .replaceAll("\\s+", " ").trim();
        StringBuilder key = new StringBuilder();
        for (int i = 0; i < clean.length(); i++) {
            char c = clean.charAt(i);
            if (c == ' ' && i > 0 && i + 1 < clean.length()
                    && Character.isIdeographic(clean.codePointBefore(i))
                    && Character.isIdeographic(clean.codePointAt(i + 1))) continue;
            key.append(c);
        }
        return key.toString();
    }

    List<String> examples(String source, String target) {
        List<String> available = new ArrayList<>();
        for (JSONObject row : rows) {
            if (row.has(source) && row.has(target)) available.add(row.optString(source));
        }
        return available;
    }

    String lookup(String text, String source, String target) {
        String query = normalize(text.trim());
        if (query.isEmpty()) return null;
        JSONObject row = byText.get(source + ":" + query);
        return row != null && row.has(target) ? row.optString(target) : null;
    }
}
