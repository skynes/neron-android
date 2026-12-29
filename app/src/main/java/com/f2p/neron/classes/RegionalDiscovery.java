package com.f2p.neron.classes;

import com.google.gson.JsonParser;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.net.CookieHandler;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.*;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLPeerUnverifiedException;

final class RegionalDiscovery {
    static final String GLOBAL = "neron.one", RU = "neron-ai.ru";
    static final List<String> GLOBAL_HOSTS = Collections.singletonList(GLOBAL);
    static final List<String> RU_HOSTS = Collections.singletonList(RU);
    private static final ConcurrentMap<String, Long> cooldown = new ConcurrentHashMap<>();

    static List<String> order(String country, List<String> global, List<String> russian, long now) {
        boolean regional = "RU".equals(country) || "CN".equals(country);
        var hosts = new LinkedHashSet<>(regional ? russian : global);
        hosts.addAll(regional ? global : russian);
        var result = new ArrayList<String>();
        var delayed = new ArrayList<String>();
        for (String host : hosts) {
            Long until = cooldown.get(host);
            (until != null && until > now ? delayed : result).add(host);
        }
        result.addAll(delayed);
        return result;
    }

    static void unavailable(String host) {
        cooldown.put(host, System.nanoTime() + TimeUnit.SECONDS.toNanos(60));
    }
    private static final String[] SOURCES = {"https://statica.me/ip?country", "https://ru.statica.me/ip?country",
            "https://api.country.is/", "https://api.myip.com/", "https://ipwho.is/?fields=success,country_code"};
    interface Get { String json(String url, int timeout) throws IOException; }
    static final class Refused extends IOException {}

    static String request(String url, int timeout) throws IOException {
        if (CookieHandler.getDefault() != null) throw new IOException();
        var connection = (HttpsURLConnection) new URL(url).openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setConnectTimeout(timeout);
            connection.setReadTimeout(timeout);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("Cache-Control", "no-store");
            int status = connection.getResponseCode();
            if (status == 401 || status == 403 || status == 429 || (status >= 300 && status < 400)) throw new Refused();
            String type = connection.getContentType();
            if (status != 200 || type == null || !type.split(";", 2)[0].trim().equalsIgnoreCase("application/json")) throw new IOException();
            int limit = url.endsWith("/api/version") ? 16384 : 2048;
            try (var input = connection.getInputStream()) {
                byte[] buffer = new byte[limit + 1];
                int size = 0;
                while (size <= limit && !Thread.currentThread().isInterrupted()) {
                    int count = input.read(buffer, size, buffer.length - size);
                    if (count < 0) return new String(buffer, 0, size, StandardCharsets.UTF_8);
                    size += count;
                }
                throw new IOException();
            }
        } finally { connection.disconnect(); }
    }

    private static String field(String body, String key) throws IOException {
        var reader = new JsonReader(new StringReader(body));
        reader.setStrictness(Strictness.STRICT);
        var json = JsonParser.parseReader(reader).getAsJsonObject();
        if (reader.peek() != JsonToken.END_DOCUMENT) throw new IOException();
        if (key.equals("country_code") && !new com.google.gson.JsonPrimitive(true).equals(json.get("success"))) throw new IOException();
        var value = json.getAsJsonPrimitive(key);
        return value != null && value.isString() ? value.getAsString() : "";
    }

    private static String probe(Get get, String host) throws Refused {
        try {
            return field(get.json("https://" + host + "/api/version", 6000), "version").trim().isEmpty() ? null : host;
        } catch (SSLHandshakeException | SSLPeerUnverifiedException | Refused denied) {
            throw new Refused();
        } catch (IOException | RuntimeException unavailable) { return null; }
    }

    static String select(Get get, String country) throws InterruptedException, Refused {
        var routes = discover(get, country, GLOBAL_HOSTS, RU_HOSTS);
        return routes.isEmpty() ? null : routes.get(0);
    }

    static List<String> discover(Get get, String country, List<String> global, List<String> russian) throws InterruptedException, Refused {
        var pool = Executors.newFixedThreadPool(7);
        try {
            for (String url : SOURCES) {
                var request = pool.submit(() -> get.json(url, 1000));
                try {
                    String key = url.equals(SOURCES[4]) ? "country_code" : url.equals(SOURCES[3]) ? "cc" : "country";
                    String code = field(request.get(1000, TimeUnit.MILLISECONDS), key);
                    if (code.matches("[A-Z]{2}") && !code.equals("XX") && !code.equals("ZZ")) {
                        country = code;
                        break;
                    }
                } catch (IOException | RuntimeException | ExecutionException | TimeoutException unavailable) {
                    request.cancel(true);
                }
            }
            var routes = order(country, global, russian, System.nanoTime());
            while (!routes.isEmpty()) {
                var probes = new ExecutorCompletionService<String>(pool);
                String first = routes.get(0);
                var primary = probes.submit(() -> probe(get, first));
                var early = probes.poll(routes.size() == 1 ? 6 : 4, TimeUnit.SECONDS);
                if (early != null && early.get() != null) {
                    cooldown.remove(first);
                    return routes;
                }
                if (routes.size() == 1) {
                    primary.cancel(true);
                    unavailable(first);
                    return Collections.emptyList();
                }
                String second = routes.get(1);
                var secondary = probes.submit(() -> probe(get, second));
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
                if (early != null) { routes.remove(first); unavailable(first); }
                for (int left = early == null ? 2 : 1; left > 0; left--) {
                    var result = probes.poll(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
                    if (result == null) break;
                    String host = result == primary ? first : second;
                    routes.remove(host);
                    if (result.get() != null) {
                        cooldown.remove(host);
                        routes.add(0, host);
                        return routes;
                    }
                    unavailable(host);
                }
                primary.cancel(true);
                secondary.cancel(true);
                for (String host : Arrays.asList(first, second)) if (routes.remove(host)) unavailable(host);
            }
            return routes;
        } catch (ExecutionException refused) { throw new Refused(); }
        finally { pool.shutdownNow(); }
    }
}
