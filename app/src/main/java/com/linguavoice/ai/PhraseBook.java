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
    private final Map<String,String> audio;
    private final List<JSONObject> personal = new ArrayList<>();
    private final List<JSONObject> rows;
    private final Map<String, Map<String, JSONObject>> index;

    // Assets stay read-only after construction. Each activity owns its private entries.
    PhraseBook(PhraseBook bundled) {
        rows = bundled.rows;
        audio = bundled.audio;
        index = bundled.index;
    }

    PhraseBook(String phrases, String demo) throws JSONException {
        this(phrases, demo, "{}");
    }

    PhraseBook(String phrases, String demo, String aliases) throws JSONException {
        this(phrases, demo, aliases, new JSONArray());
    }

    PhraseBook(String phrases, String demo, String aliases, JSONArray dialects) throws JSONException {
        audio = new HashMap<>();
        index = new HashMap<>();
        rows = new ArrayList<>();
        JSONArray data = new JSONArray(phrases);
        for (int i = 0; i < data.length(); i++) rows.add(data.getJSONObject(i));
        rows.add(new JSONObject(demo));
        for (JSONObject row : rows) {
            for (Iterator<String> it = row.keys(); it.hasNext(); ) {
                String code = it.next();
                add(code, normalize(row.getString(code)), row);
            }
        }

        for (int i = 0; i < dialects.length(); i++) {
            JSONObject dialect = dialects.getJSONObject(i);
            String code = dialect.getString("code");
            if (!Language.isDialect(code) || index.containsKey(code)) throw new JSONException("Bad dialect " + code);
            JSONObject entries = dialect.getJSONObject("phrases");
            for (Iterator<String> it = entries.keys(); it.hasNext();) {
                String en = it.next();
                JSONObject row = find("en", normalize(en));
                if (row == null || !en.equals(row.getString("en"))) throw new JSONException("Unknown phrase " + en);
                JSONObject entry = entries.getJSONObject(en);
                String text = entry.getString("text");
                row.put(code, text);
                if (entry.has("audio")) {
                    String file = entry.getString("audio");
                    if (!"hak".equals(code) || !file.matches("[a-z0-9_-]+[.]mp3")) throw new JSONException("Invalid clip");
                    audio.put(code + ":" + text, file);
                }
                add(code, key(code, text), row);
                JSONArray other = entry.getJSONArray("aliases");
                for (int n = 0; n < other.length(); n++) add(code, key(code, other.getString(n)), row);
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
        boolean ascii = true;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) > 127) { ascii = false; break; }
        }
        String clean = (ascii ? text : Normalizer.normalize(text, Normalizer.Form.NFKC))
                .toLowerCase(Locale.ROOT).replace('’', '\'').trim();
        clean = SPACE.matcher(END.matcher(clean).replaceFirst("")).replaceAll(" ").trim();
        if (ascii || clean.indexOf(' ') < 0) return clean;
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

    String bundledAudio(String code, String text) { return audio.get(code + ":" + text); }

    private static String key(String code, String text) {
        String value = normalize(text);
        if (!Language.isDialect(code) || (value.indexOf('-') < 0 && value.indexOf('‐') < 0)) return value;
        return SPACE.matcher(value.replace('-', ' ').replace('‐', ' ')).replaceAll(" ").trim();
    }

    // A private phrase belongs to exactly one pair, in either direction. It never
    // adds a translation to another pair or shadows a built-in synonym.
    JSONObject personalMatch(String text, String source, String target) {
        String term = key(source, text);
        for (JSONObject pair : personal) {
            if (pair.has(source) && pair.has(target) && key(source, pair.optString(source)).equals(term)) return pair;
        }
        return null;
    }

    boolean addPersonal(String source, String original, String target, String translated) {
        if (source.equals(target) || !(Language.isDialect(source) || Language.isDialect(target))
                || original.length() > 180 || translated.length() > 180
                || key(source, original).isEmpty() || key(target, translated).isEmpty()
                || lookup(original, source, target) != null || lookup(translated, target, source) != null) return false;
        try {
            personal.add(new JSONObject().put(source, original.trim()).put(target, translated.trim()));
            return true;
        } catch (JSONException invalid) { return false; }
    }

    void restorePersonal(String json) {
        personal.clear();
        try {
            JSONArray list = new JSONArray(json);
            for (int i = 0; i < list.length(); i++) {
                JSONObject row = list.getJSONObject(i);
                if (row.length() != 2) continue;
                Iterator<String> keys = row.keys();
                String a = keys.next(), b = keys.next();
                addPersonal(a, row.getString(a), b, row.getString(b));
            }
        } catch (JSONException invalid) {
            // Damaged saved data must never prevent access to the bundled dictionary.
            personal.clear();
        }
    }

    String personalJson() { return new JSONArray(personal).toString(); }
    void removePersonal(JSONObject row) { personal.remove(row); }

    List<String> examples(String source, String target) {
        return search(source, target, "");
    }

    List<String> search(String source, String target, String query) {
        String term = normalize(query);
        Set<JSONObject> matches = new HashSet<>();
        boolean dialect = Language.isDialect(source) || Language.isDialect(target);
        if (!term.isEmpty()) {
            String[] codes = dialect ? new String[]{source, target, "en"} : new String[]{source, target};
            for (String code : codes) {
                String needle = key(code, query);
                if (needle.isEmpty()) continue;
                Map<String, JSONObject> words = index.get(code);
                if (words == null) continue;
                for (Map.Entry<String, JSONObject> entry : words.entrySet()) {
                    if (entry.getKey().contains(needle)) matches.add(entry.getValue());
                }
            }
        }
        List<String> available = new ArrayList<>();
        for (JSONObject pair : personal) {
            if (pair.has(source) && pair.has(target) && (term.isEmpty()
                    || key(source, pair.optString(source)).contains(key(source, query))
                    || key(target, pair.optString(target)).contains(key(target, query)))) {
                available.add(pair.optString(source));
            }
        }
        for (JSONObject row : rows) {
            if (row.has(source) && row.has(target) && (term.isEmpty() || matches.contains(row))) {
                available.add(row.optString(source));
            }
        }
        return available;
    }

    String lookup(String text, String source, String target) {
        JSONObject saved = personalMatch(text, source, target);
        if (saved != null) return saved.optString(target);
        JSONObject row = find(source, key(source, text));
        return row != null && row.has(target) ? row.optString(target) : null;
    }
}
