package com.linguavoice.ai;

import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import javax.net.ssl.HttpsURLConnection;

final class Gateway {
    private final String base, token;

    Gateway(String url, String token) {
        try {
            URI uri = new URI(url);
            int port = uri.getPort();
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null ||
                    uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null ||
                    port == 0 || port > 65535 || !token.matches("[!-~]{24,512}")) {
                throw new IllegalArgumentException();
            }
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException();
        }
        this.base = url.replaceFirst("/+$", "");
        this.token = token;
    }

    String address() { return base; }

    static String read(InputStream input, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = input.read(buffer)) != -1) {
            if (out.size() + n > max) throw new IOException("Response too large");
            out.write(buffer, 0, n);
        }
        return out.toString("UTF-8");
    }

    static class HttpError extends IOException {
        final int status;
        HttpError(int status) { this.status = status; }
    }

    static String errorMessage(Exception e) {
        if (e instanceof HttpError) {
            return switch (((HttpError) e).status) {
                case 400, 413 -> "Check the language and try a shorter sentence.";
                case 401, 403 -> "Check your tester token and access settings.";
                case 429 -> "Request limit reached. Try later.";
                case 502, 503 -> "The cloud provider is unavailable for this request.";
                default -> "Check the server address and try again.";
            };
        }
        return "Check your internet connection and server settings.";
    }

    private JSONObject post(String route, JSONObject body) throws Exception {
        HttpsURLConnection c = (HttpsURLConnection) new URL(base + route).openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setConnectTimeout(12000);
            c.setReadTimeout(30000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream out = c.getOutputStream()) { out.write(bytes); }
            int status = c.getResponseCode();
            if (status != 200) throw new HttpError(status);
            try (InputStream in = c.getInputStream()) {
                return new JSONObject(read(in, 5_000_000));
            }
        } finally {
            c.disconnect();
        }
    }

    String translate(String text, Language from, Language to) throws Exception {
        if (from.dialect() || to.dialect()) throw new IllegalArgumentException("Local phrasebook only");
        JSONObject q = new JSONObject().put("text", text).put("source", from.code).put("target", to.code);
        Object result = post("/v1/translate", q).get("translation");
        if (!(result instanceof String) || ((String)result).trim().isEmpty()) throw new IOException();
        return (String)result;
    }

    byte[] audio(String text, String voice) throws Exception {
        JSONObject q = new JSONObject().put("text", text).put("locale", voice);
        JSONObject response = post("/v1/speak", q);
        if (!"mp3".equals(response.getString("format"))) throw new IOException();
        return Base64.getDecoder().decode(response.getString("audio"));
    }
}
