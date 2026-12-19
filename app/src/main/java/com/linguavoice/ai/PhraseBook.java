package com.linguavoice.ai;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Only full utterances translate. Partial matches are for browsing the phrasebook. */
final class PhraseBook {
    private static final String[] LOCAL_CODES = {"zh-CN", "en", "yue", "ms"};
    private static final Pattern END = Pattern.compile("[。.!?]+$");
    private static final Pattern SPACE = Pattern.compile("[,、\\s]+");
    private final List<JSONObject> rows = new ArrayList<>();
    private final Map<String, Map<String, JSONObject>> index = new HashMap<>();

    PhraseBook(String phrases, String demo) throws JSONException {
        this(phrases, demo, "{}");
    }

    PhraseBook(String phrases, String demo, String aliases) throws JSONException {
        JSONArray data = new JSONArray(phrases);
        for (int i = 0; i < data.length(); i++) rows.add(data.getJSONObject(i));
        rows.add(new JSONObject(demo));
        for (JSONObject row : rows) {
            for (Iterator<String> it = row.keys(); it.hasNext(); ) {
                String code = it.next();
                add(code, normalize(row.getString(code)), row);
            }
        }

        // English strings link reviewed variants to rows, independent of display order.
        JSONObject forms = new JSONObject(aliases);
        for (Iterator<String> it = forms.keys(); it.hasNext(); ) {
            String key = it.next();
            JSONObject row = find("en", normalize(key));
            if (row == null || !row.getString("en").equals(key)) {
                throw new JSONException("Unknown canonical phrase: " + key);
            }
            JSONObject variants = forms.getJSONObject(key);
            for (Iterator<String> tags = variants.keys(); tags.hasNext(); ) {
                String code = tags.next();
                JSONArray list = variants.getJSONArray(code);
                for (int i = 0; i < list.length(); i++) {
                    String alias = normalize(list.getString(i));
                    if (code.equals("mixed")) {
                        // Malaysian code-switching may be transcribed under any of these inputs.
                        for (String local : LOCAL_CODES) add(local, alias, row);
                    } else add(code, alias, row);
                }
            }
        }
    }

    private void add(String code, String key, JSONObject row) throws JSONException {
        if (!row.has(code) || key.isEmpty()) throw new JSONException("Invalid phrase in " + code);
        JSONObject prior = index.computeIfAbsent(code, ignored -> new HashMap<>()).put(key, row);
        if (prior != null && prior != row) throw new JSONException("Ambiguous phrase: " + code + " " + key);
    }

    private JSONObject find(String code, String key) {
        Map<String, JSONObject> words = index.get(code);
        return words == null ? null : words.get(key);
    }

    private static String normalize(String text) {
        // Keep digits, negations, decimals and word boundaries intact. Recognizers
        // sometimes insert spaces between Chinese characters or next to Latin text.
        String clean = Normalizer.normalize(text, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT).replace('’', '\'').trim();
        clean = SPACE.matcher(END.matcher(clean).replaceFirst("")).replaceAll(" ").trim();
        if (clean.indexOf(' ') < 0) return clean;
        StringBuilder key = new StringBuilder();
        for (int i = 0; i < clean.length(); i++) {
            char c = clean.charAt(i);
            if (c == ' ' && i > 0 && i + 1 < clean.length()
                    && (Character.isIdeographic(clean.codePointBefore(i))
                    || Character.isIdeographic(clean.codePointAt(i + 1)))) continue;
            key.append(c);
        }
        return key.toString();
    }

    List<String> examples(String source, String target) {
        return search(source, target, "");
    }

    List<String> search(String source, String target, String query) {
        String term = normalize(query);
        Set<JSONObject> matches = new HashSet<>();
        if (!term.isEmpty()) {
            for (String code : new String[]{source, target}) {
                Map<String, JSONObject> words = index.get(code);
                if (words == null) continue;
                for (Map.Entry<String, JSONObject> entry : words.entrySet()) {
                    if (entry.getKey().contains(term)) matches.add(entry.getValue());
                }
            }
        }
        List<String> available = new ArrayList<>();
        for (JSONObject row : rows) {
            if (row.has(source) && row.has(target) && (term.isEmpty() || matches.contains(row))) {
                available.add(row.optString(source));
            }
        }
        return available;
    }

    String lookup(String text, String source, String target) {
        JSONObject row = find(source, normalize(text));
        return row != null && row.has(target) ? row.optString(target) : null;
    }
}
