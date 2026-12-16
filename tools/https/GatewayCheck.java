package com.linguavoice.ai;

import org.json.JSONArray;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import javax.net.ssl.SSLHandshakeException;

public final class GatewayCheck {
    interface Action {
        void run() throws Exception;
    }

    static void expectError(Action request, int expected, String message) throws Exception {
        try {
            request.run();
            throw new AssertionError("Expected HTTP " + expected);
        } catch (Gateway.HttpError e) {
            if (e.status != expected) throw e;
            equal(Gateway.errorMessage(e), message);
            System.out.println("PASS HTTP " + e.status + " -> " + message);
        }
    }

    static void equal(String actual, String expected) {
        if (!expected.equals(actual)) throw new AssertionError("Expected " + expected + ", got " + actual);
    }

    public static void main(String[] args) throws Exception {
        String url = args[0];
        String token = System.getenv("TEST_GATEWAY_TOKEN");
        JSONArray catalog = new JSONArray(Files.readString(Path.of(args[1])));
        Language zh = new Language(catalog.getJSONObject(0));
        Language en = new Language(catalog.getJSONObject(1));
        Language yue = new Language(catalog.getJSONObject(2));
        Language ms = new Language(catalog.getJSONObject(3));
        Gateway gateway = new Gateway(url + "/", token);
        if (args.length == 2) {
            try {
                gateway.translate("你好", zh, en);
                throw new AssertionError("Certificate trusted unexpectedly");
            } catch (SSLHandshakeException expected) {
                System.out.println("PASS untrusted self-signed certificate refused");
                return;
            }
        }

        System.setProperty("javax.net.ssl.trustStore", args[2]);
        System.setProperty("javax.net.ssl.trustStorePassword", System.getenv("TEST_STORE_PASS"));
        equal(gateway.translate("你好", zh, en), "Hello");
        equal(gateway.translate("Hi", en, zh), "您好");
        equal(gateway.translate("多謝", yue, ms), "Terima kasih");
        equal(gateway.translate("Terima kasih", ms, yue), "多謝");
        System.out.println("PASS both directions for two priority pairs");
        byte[] expected = "ID3-test".getBytes(StandardCharsets.UTF_8);
        if (!Arrays.equals(gateway.audio("多謝", yue.cloudVoice), expected)) {
            throw new AssertionError("Incorrect audio bytes");
        }
        System.out.println("PASS exact decoding of test audio payload");
        expectError(() -> new Gateway(url, token + "x").translate("Hi", en, zh),
                401, "Check your tester token and access settings.");
        expectError(() -> gateway.translate("你".repeat(1601), zh, en),
                400, "Check the language and try a shorter sentence.");
        expectError(() -> gateway.translate("Provider failure", en, ms),
                502, "The cloud provider is unavailable for this request.");
        expectError(() -> gateway.translate("Hi", en, zh),
                429, "Request limit reached. Try later.");
    }
}
