package com.f2p.neron.classes.device;

import com.f2p.neron.classes.Config;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.CookieHandler;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import javax.net.ssl.HttpsURLConnection;

/** Dedicated, non-redirecting mobile API client. Does not share the chat origin settings. */
final class DeviceHttps implements DeviceSession.Transport {
    private static final String BASE = Config.origin() + "/api/neron/v1/device/mobile/";

    private volatile HttpsURLConnection active;
    private volatile boolean cancelled;

    // Used only on one-shot calls. Session-level transports are never cancelled.
    @Override public void cancel() {
        cancelled = true;
        HttpsURLConnection current = active;
        // The foreground owner may cancel from the main thread during a blocking read.
        if (current != null) new Thread(current::disconnect, "NeronHttpCancel").start();
    }

    @Override public DeviceSession.Response post(String path, String token, String json) throws IOException {
        // HttpsURLConnection can otherwise attach process-wide cookies behind the caller's back.
        if (CookieHandler.getDefault() != null) throw new IOException();
        HttpsURLConnection connection = (HttpsURLConnection) new URL(BASE + path).openConnection();
        active = connection;
        boolean ai = path.startsWith("ai/");
        try {
            if (cancelled || Thread.currentThread().isInterrupted()) throw new IOException();
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(ai ? 60_000 : 15_000);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setRequestProperty("Cache-Control", "no-store");
            if (token != null) connection.setRequestProperty("Authorization", "Bearer " + token);
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream output = connection.getOutputStream()) {
                if (cancelled || Thread.currentThread().isInterrupted()) throw new IOException();
                output.write(bytes);
            }
            int status = connection.getResponseCode();
            String response = "";
            if (status >= 200 && status < 300) response = read(connection.getInputStream());
            else if (ai || status == 404 || status == 409) response = read(connection.getErrorStream());
            return new DeviceSession.Response(status, response);
        } finally {
            active = null;
            connection.disconnect();
        }
    }

    private static String read(InputStream stream) throws IOException {
        if (stream == null) return "";
        try (InputStream input = stream) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int length;
            while ((length = input.read(buffer)) != -1) {
                if (bytes.size() + length > MobileProtocol.MAX_BYTES) throw new IOException();
                bytes.write(buffer, 0, length);
            }
            return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
