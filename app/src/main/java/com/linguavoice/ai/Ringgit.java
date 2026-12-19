package com.linguavoice.ai;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Exact, whole-utterance prices for Malaysian source locales only. No currency conversion. */
final class Ringgit {
    private Ringgit() {}

    private static final Pattern PREFIX = Pattern.compile("(?:rm|myr|马币|馬幣) ?(.+)");
    private static final Pattern UNITS = Pattern.compile(
            "(.+?)(?:ringgit malaysia|ringgit|myr|rm|令吉|零吉|马币|馬幣|块钱|塊錢|块|塊|蚊)(.*)");
    private static final Pattern SEN = Pattern.compile("(.+?)(?:sen|仙)");
    private static final Pattern NUMBER = Pattern.compile("(0|[1-9][0-9]{0,5})(?:[.]([0-9]{1,2}))?");
    private static final Map<String, Integer> WORDS = numberWords();

    // @ marks one amount. The first form in each language is also the output.
    private enum Phrase {
        PRICE("It costs @|This costs @|The price is @", "Harganya @|Harga dia @|Harga ini @",
              "这个要@|這個要@|这个卖@|這個賣@", "呢個要@|呢个要@|呢個賣@|呢个卖@"),
        TOTAL("The total is @|Total @|Altogether @", "Jumlahnya @|Jumlah @|Semuanya @",
              "一共@|总共@|總共@", "總共@|总共@|一共@|埋單@|埋单@"),
        PRICE_CHECK("Does it cost @|Is the price @|Is it @", "Harganya @ ke|Harga dia @ ke",
                    "这个要@吗|這個要@嗎|是@吗|是@嗎", "呢個係@嗎|呢个系@吗|係咪@|系咪@"),
        OFFER("Can you do @|Can you take @|@ can or not", "@ boleh tak|Boleh @ tak",
              "@可以吗|@可以嗎|@行吗", "@得唔得|@得唔得呀|@可唔可以"),
        AMOUNT("@", "@", "@", "@");

        final String[][] forms = new String[4][];

        Phrase(String... languages) {
            for (int i = 0; i < forms.length; i++) forms[i] = languages[i].split("[|]");
        }
    }

    private static int language(String code) {
        if ("en".equals(code)) return 0;
        if ("ms".equals(code)) return 1;
        if ("zh-CN".equals(code)) return 2;
        if ("yue".equals(code)) return 3;
        return -1;
    }

    static String translate(String text, String source, String target) {
        int from = language(source), to = language(target);
        if (from < 0 || to < 0 || from == to || text == null || text.length() > 128) return null;
        // Convert full-width ASCII only. Compatibility normalization could turn a
        // superscript or a circled numeral into a different monetary amount.
        StringBuilder width = new StringBuilder();
        for (char c : text.toCharArray()) width.append(c >= '！' && c <= '～' ? (char)(c - 0xfee0) : c);
        String s = width.toString().toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Z}]+", " ").trim();
        if (s.isEmpty()) return null;
        boolean question = s.endsWith("?");
        if (question || s.endsWith(".") || s.endsWith("。") || s.endsWith("!"))
            s = s.substring(0, s.length() - 1).trim();
        // Some speech engines insert spaces between Han characters. Never join digits.
        if (from >= 2) s = s.replaceAll("(?<=[一-鿿]) | (?=[一-鿿])", "");

        for (Phrase phrase : Phrase.values()) {
            for (String form : phrase.forms[from]) {
                int split = form.indexOf('@');
                String before = form.substring(0, split).toLowerCase(Locale.ROOT);
                String after = form.substring(split + 1);
                if (!s.startsWith(before) || !s.endsWith(after) || s.length() < form.length()) continue;
                int amount = parse(s.substring(before.length(), s.length() - after.length()).trim());
                if (amount < 0) continue;
                boolean ask = question || phrase == Phrase.OFFER || phrase == Phrase.PRICE_CHECK;
                String end = to < 2 ? (ask ? "?" : ".") : (ask ? "？" : "。");
                return phrase.forms[to][0].replace("@", display(amount, to)) + end;
            }
        }
        return null;
    }

    // Parse in integer sen. Decline mixed decimal and sen notation, grouping
    // separators, unknown words, omitted currencies, signs and ambiguous fractions.
    private static int parse(String money) {
        if (money.equals("seringgit") || money.startsWith("seringgit "))
            return ringgit("1", money.substring("seringgit".length()).trim());
        Matcher code = PREFIX.matcher(money);
        if (code.matches()) return ringgit(code.group(1), "");
        Matcher units = UNITS.matcher(money);
        if (units.matches()) return ringgit(units.group(1).trim(), units.group(2).trim());
        return sen(money);
    }

    private static int ringgit(String main, String fraction) {
        Matcher digits = NUMBER.matcher(main);
        int whole;
        if (digits.matches()) {
            whole = Integer.parseInt(digits.group(1));
            String decimals = digits.group(2);
            if (decimals != null) {
                if (!fraction.isEmpty()) return -1;
                return whole * 100 + Integer.parseInt(decimals) * (decimals.length() == 1 ? 10 : 1);
            }
        } else {
            whole = WORDS.getOrDefault(main, -1);
            if (whole < 0) return -1;
        }
        if (fraction.isEmpty()) return whole * 100;
        if ("半".equals(fraction)) return whole * 100 + 50;
        int extra = sen(fraction.replaceFirst("^(?:and|dan) ", ""));
        return extra < 0 ? -1 : whole * 100 + extra;
    }

    private static int sen(String text) {
        Matcher minor = SEN.matcher(text);
        if (!minor.matches()) return -1;
        String value = minor.group(1).trim();
        return value.matches("[0-9]{1,2}") ? Integer.parseInt(value) : WORDS.getOrDefault(value, -1);
    }

    private static String display(int amount, int language) {
        int main = amount / 100, fraction = amount % 100;
        String major = main + (language < 2 ? " ringgit" : "令吉");
        String minor = fraction + (language < 2 ? " sen" : "仙");
        if (fraction == 0) return major;
        if (main == 0) return minor;
        return major + (language == 0 ? " and " : language == 1 ? " " : "") + minor;
    }

    /** Speech recognition may emit words instead of digits, including mixed-language amounts. */
    private static Map<String, Integer> numberWords() {
        Map<String, Integer> words = new HashMap<>();
        String[] en = ("zero one two three four five six seven eight nine ten eleven twelve thirteen "
                + "fourteen fifteen sixteen seventeen eighteen nineteen").split(" ");
        String[] tens = {"", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"};
        String[] ms = "kosong satu dua tiga empat lima enam tujuh lapan sembilan sepuluh sebelas".split(" ");
        String[] zh = "零 一 二 三 四 五 六 七 八 九".split(" ");
        for (int i = 0; i < 100; i++) {
            int t = i / 10, n = i % 10;
            String english = i < 20 ? en[i] : tens[t] + (n == 0 ? "" : " " + en[n]);
            words.put(english, i);
            words.put(english.replace(' ', '-'), i);
            words.put(i < 12 ? ms[i] : i < 20 ? ms[n] + " belas"
                    : ms[t] + " puluh" + (n == 0 ? "" : " " + ms[n]), i);
            if (t == 2) words.put("廿" + (n == 0 ? "" : zh[n]), i);
            words.put(t == 0 ? zh[n] : (t == 1 ? "" : zh[t]) + "十" + (n == 0 ? "" : zh[n]), i);
        }
        words.put("兩", 2);
        words.put("两", 2);
        return words;
    }
}
