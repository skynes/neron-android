package com.f2p.neron.classes;

import android.content.Context;
import android.content.SharedPreferences;

import com.f2p.neron.App;
import com.f2p.neron.BuildConfig;

public class Config {
    /** Основной сайт, который отображается в главном фрейме приложения. */
    public static String origin() { return "https://" + StartupRegion.host(); }
    public static String defaultUrl() {
        return origin() + (BuildConfig.NERON_AUTO_REGION ? "/?app=1#webview" : "/#webview");
    }

    /**
     * Возвращает true для основного домена и его поддоменов.
     * Поддомены нужны, чтобы ссылки внутри сайта не покидали WebView.
     */
    public static boolean isPrimaryHost(String host) {
        String primary = StartupRegion.host();
        return host != null && (primary.equalsIgnoreCase(host) || ("neron.one".equals(primary)
                && host.toLowerCase(java.util.Locale.ROOT).endsWith("." + primary)));
    }

    public static boolean isNeronScheme(String scheme) {
        return "neron".equalsIgnoreCase(scheme);
    }

    public static void SetValue(String value, String key) {
        getEditor().putString(key, value).commit();
    }

    public static void Remove(String key) {
        getEditor().remove(key).commit();
    }

    public static void clear() {
        getEditor().clear().commit();
    }

    public static String GetValue(String key) {
        return getPreferences().getString(key, "");
    }

    public static Boolean Exist(String key) {
        return getPreferences().contains(key);
    }

    private static SharedPreferences getPreferences() {
        return App.getContext().getSharedPreferences("NeronPreferences", Context.MODE_PRIVATE);
    }

    private static SharedPreferences.Editor getEditor() {
        return getPreferences().edit();
    }
}
