package com.f2p.neron.classes;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.webkit.CookieManager;
import com.f2p.neron.BuildConfig;
import java.io.File;
import java.util.ArrayList;
import java.util.Locale;
import java.util.function.Consumer;

public final class StartupRegion {
    private static final ArrayList<Consumer<Boolean>> waiting = new ArrayList<>();
    private static String selected;
    private static SharedPreferences preferences;
    private static boolean blocked;
    private static final ArrayList<String> routes = new ArrayList<>();

    public static synchronized ArrayList<String> chatRoutes() {
        return new ArrayList<>(routes);
    }

    public static void unavailable(String host) {
        RegionalDiscovery.unavailable(host);
    }

    public static synchronized void initialize(Context app) {
        if (selected != null) return;
        preferences = app.getSharedPreferences("neron_startup_region", Context.MODE_PRIVATE);
        if (!BuildConfig.NERON_AUTO_REGION) {
            if (!preferences.contains("host")) preferences.edit().putString("previous", BuildConfig.NERON_HOST).apply();
            return;
        }
        String saved = preferences.getString("host", null);
        if (saved != null) {
            if (RegionalDiscovery.GLOBAL_HOSTS.contains(saved) || RegionalDiscovery.RU_HOSTS.contains(saved)) selected = saved;
            else blocked = true;
            return;
        }
        boolean bound = !app.getSharedPreferences("neron_netbird_worker_secrets", Context.MODE_PRIVATE).getAll().isEmpty()
                || new File(app.getNoBackupFilesDir(), "neron-mobile-v1.bin").exists()
                || new File(app.getNoBackupFilesDir(), "neronos-registration-v1.json").exists();
        boolean legacy = !preferences.contains("pending")
                && !app.getSharedPreferences("NeronPreferences", Context.MODE_PRIVATE).getAll().isEmpty();
        if (bound || legacy) {
            String previous = preferences.getString("previous", null);
            if (previous == null) {
                var cookies = CookieManager.getInstance();
                boolean global = cookies.getCookie("https://neron.one/") != null;
                boolean ru = cookies.getCookie("https://neron-ai.ru/") != null;
                if (global && ru) { blocked = true; return; }
                previous = ru ? RegionalDiscovery.RU : BuildConfig.NERON_HOST;
            }
            if (RegionalDiscovery.GLOBAL.equals(previous) || RegionalDiscovery.RU.equals(previous)) selected = previous;
            else blocked = true;
        } else {
            preferences.edit().putBoolean("pending", true).apply();
        }
    }

    static synchronized String host() {
        if (blocked) throw new IllegalStateException("Invalid region profile");
        if (selected == null) selected = BuildConfig.NERON_HOST;
        return selected;
    }

    public static synchronized void prepare(Consumer<Boolean> ready) {
        if (!BuildConfig.NERON_AUTO_REGION || blocked) {
            ready.accept(!blocked);
            return;
        }
        waiting.add(ready);
        if (waiting.size() > 1) return;
        var cookies = CookieManager.getInstance();
        boolean global = cookies.getCookie("https://neron.one/") != null;
        boolean ru = cookies.getCookie("https://neron-ai.ru/") != null;
        if (selected == null && (global || ru)) {
            if (global && ru) { finish(new ArrayList<>()); return; }
            selected = ru ? RegionalDiscovery.RU : RegionalDiscovery.GLOBAL;
        }
        new Thread(() -> {
            var result = new ArrayList<String>();
            try {
                result.addAll(RegionalDiscovery.discover(RegionalDiscovery::request, Locale.getDefault().getCountry(),
                        RegionalDiscovery.GLOBAL_HOSTS, RegionalDiscovery.RU_HOSTS));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (RegionalDiscovery.Refused denied) {
                result.clear();
            }
            new Handler(Looper.getMainLooper()).post(() -> finish(result));
        }, "NeronRegion").start();
    }

    private static synchronized void finish(ArrayList<String> result) {
        routes.clear();
        if (!result.isEmpty()) {
            String binding = selected == null ? result.get(0) : selected;
            if (binding.equals(preferences.getString("host", null)) || preferences.edit().putString("host", binding).commit()) {
                selected = binding;
                routes.addAll(result);
            }
        }
        var callbacks = new ArrayList<>(waiting);
        waiting.clear();
        for (var callback : callbacks) callback.accept(!routes.isEmpty());
    }
}
