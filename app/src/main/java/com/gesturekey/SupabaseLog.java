package com.gesturekey;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public final class SupabaseLog {
    private static final String URL_LOG  = BuildConfig.SUPABASE_URL;
    private static final String ANON_KEY = BuildConfig.SUPABASE_ANON_KEY;

    private SupabaseLog() {}

    public static void log(final String gestureName) {
        new Thread(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection)
                        new URL(URL_LOG).openConnection();
                c.setRequestMethod("POST");
                c.setRequestProperty("apikey",        ANON_KEY);
                c.setRequestProperty("Authorization", "Bearer " + ANON_KEY);
                c.setRequestProperty("Content-Type",  "application/json");
                c.setDoOutput(true);

                String body = "{\"ts\":" + System.currentTimeMillis()
                        + ",\"nome\":\"" + gestureName + "\"}";

                try (OutputStream os = c.getOutputStream()) {
                    os.write(body.getBytes(StandardCharsets.UTF_8));
                }

                c.getResponseCode();
                c.disconnect();
            } catch (Exception ignored) {}
        }).start();
    }
}