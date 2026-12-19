package com.linguavoice.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class RinggitTest {
    @Test public void pricesKeepLeadingSenZerosAndDecimalScale() {
        assertEquals("12 ringgit and 5 sen.", Ringgit.translate("RM 12.05", "ms", "en"));
        assertEquals("12 ringgit 50 sen.", Ringgit.translate("MYR12.5", "en", "ms"));
        assertEquals("5仙。", Ringgit.translate("RM0.05", "ms", "yue"));
        assertEquals("10令吉。", Ringgit.translate("10.00 MYR", "en", "zh-CN"));
        assertEquals("1令吉10仙。", Ringgit.translate("Seringgit dan 10 sen", "ms", "zh-CN"));
        assertEquals("0 ringgit.", Ringgit.translate("RM0", "ms", "en"));
        assertEquals("999999 ringgit and 99 sen.", Ringgit.translate("RM999999.99", "ms", "en"));
    }

    @Test public void localSpokenAndWrittenVariantsWorkOffline() {
        assertEquals("It costs 25 ringgit and 50 sen.", Ringgit.translate("呢個要廿五蚊半", "yue", "en"));
        assertEquals("一共12令吉50仙。", Ringgit.translate("Jumlahnya dua belas ringgit lima puluh sen.", "ms", "zh-CN"));
        assertEquals("The total is 12 ringgit and 50 sen.", Ringgit.translate("一 共 ＲＭ１２．５０。", "zh-CN", "en"));
        assertEquals("Harganya 2 ringgit 5 sen.", Ringgit.translate("这个要两块五仙。", "zh-CN", "ms"));
        assertEquals("1令吉50仙。", Ringgit.translate("One ringgit and fifty sen", "en", "yue"));
        assertEquals("總共21令吉。", Ringgit.translate("The total is twenty-one ringgit", "en", "yue"));
        assertEquals("It costs 20 ringgit.", Ringgit.translate("Harganya 二十令吉", "ms", "en"));
    }

    @Test public void offersAndPriceChecksRemainQuestions() {
        assertEquals("12 ringgit 50 sen boleh tak?", Ringgit.translate("Can you do RM12.50?", "en", "ms"));
        assertEquals("Can you do 9 ringgit?", Ringgit.translate("9蚊得唔得？", "yue", "en"));
        assertEquals("15令吉得唔得？", Ringgit.translate("15 ringgit boleh tak", "ms", "yue"));
        assertEquals("Does it cost 30 ringgit?", Ringgit.translate("这个要三十令吉吗？", "zh-CN", "en"));
        assertEquals("Harganya 12 ringgit ke?", Ringgit.translate("係咪12蚊", "yue", "ms"));
        assertEquals("10令吉？", Ringgit.translate("RM10?", "en", "zh-CN"));
    }

    @Test public void roundTripsAcrossEveryPriorityDirection() {
        String[] languages = {"en", "ms", "zh-CN", "yue"};
        String[] outputs = {"12 ringgit and 5 sen.", "12 ringgit 5 sen.", "12令吉5仙。", "12令吉5仙。"};
        for (int i = 0; i < languages.length; i++) {
            for (int j = 0; j < languages.length; j++) {
                if (i != j) assertEquals(outputs[j], Ringgit.translate(outputs[i], languages[i], languages[j]));
            }
        }
    }

    @Test public void rejectsAmbiguousAmountsWrongCurrenciesAndExtraWords() {
        for (String input : new String[]{null, "", "  ", ".", "RM", "RM-2", "RM 20.555", "1,500 ringgit",
                "12,50 MYR", "RM00.05", "RM+2", "RM1e3", "RM 1 2", "RM²", "RM一二", "1.2.3 MYR",
                "RM1234567", "RM12 to RM15", "RM3 or RM5?", "12 ringgit and five cents", "12.50 ringgit 20 sen",
                "RM 12 ringgit", "5令吉5", "十蚊五", "一百令吉", "10块半价", "不是5令吉", "唔係五蚊",
                "It costs RM12 each.", "Not RM12", "Bukan RM12", "5 dollars", "5 RMB", "12美元",
                "12元", "12港幣", "100 sen", "15 ringgit 100 sen", "10", "one", "十二", "free", "RM10!!"}) {
            assertNull(input, Ringgit.translate(input, "en", "ms"));
        }
        assertNull(Ringgit.translate("RM12", "yue", "yue"));
        assertNull(Ringgit.translate("RM12", "fr", "en"));
        assertNull(Ringgit.translate("RM12", "en", "de"));
        assertNull(Ringgit.translate("RM12", null, null));
    }
}
