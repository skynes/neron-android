package com.f2p.neron.classes.capabilities;

import android.content.Context;
import android.content.pm.ApplicationInfo;

import com.f2p.neron.BuildConfig;

import org.json.JSONObject;

/**
 * The standalone AOSP flavor has no Binder connection. The NeronOS build
 * replaces this file with its own adapter backed by SystemLink.
 */
public final class NeronOSCapabilityAdapter implements NeronCapabilityAdapter {

    public static final String SYSTEM_PACKAGE = "net.skynes.neronos.system";

    private final Context context;

    public NeronOSCapabilityAdapter(Context context) {
        this.context = context.getApplicationContext();
    }

    public static boolean isAvailable(Context ignored) {
        // Installing another package cannot turn the portable client into the OS client.
        return BuildConfig.NERONOS_VARIANT;
    }

    @Override
    public String getPlatformId() {
        return "neronos";
    }

    @Override
    public String getPlatformName() {
        return "NeronOS";
    }

    @Override
    public JSONObject getPlatformInfo() {
        JSONObject platform = new JSONObject();
        StockAndroidCapabilityAdapter.put(platform, "id", getPlatformId());
        StockAndroidCapabilityAdapter.put(platform, "name", getPlatformName());
        StockAndroidCapabilityAdapter.put(platform, "system_service", "not_connected");
        StockAndroidCapabilityAdapter.put(platform, "system_package", SYSTEM_PACKAGE);
        StockAndroidCapabilityAdapter.put(platform, "system_app",
                (context.getApplicationInfo().flags & ApplicationInfo.FLAG_SYSTEM) != 0);
        return platform;
    }

    @Override
    public JSONObject getCapabilities() {
        JSONObject capabilities = new StockAndroidCapabilityAdapter(context).getCapabilities();
        StockAndroidCapabilityAdapter.putCapability(
                capabilities, "neronos.system_service", "not_connected", false);
        StockAndroidCapabilityAdapter.putCapability(
                capabilities, "netbird.worker", "not_connected", true);
        for (String name : new String[]{"vpn.control", "hotspot.control", "package.control",
                "background.app_orchestration", "project_roots"}) {
            StockAndroidCapabilityAdapter.putCapability(capabilities, name, "unavailable", false);
        }
        return capabilities;
    }
}
