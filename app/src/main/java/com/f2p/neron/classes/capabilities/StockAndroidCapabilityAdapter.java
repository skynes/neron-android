package com.f2p.neron.classes.capabilities;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.Manifest;
import android.app.NotificationManager;

import com.f2p.neron.classes.netbird.NetBirdEmbeddedWorkerAdapter;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Capability description for a regular, user-installed Android application.
 */
public final class StockAndroidCapabilityAdapter implements NeronCapabilityAdapter {

    private final Context context;

    public StockAndroidCapabilityAdapter(Context context) {
        this.context = context.getApplicationContext();
    }

    @Override
    public String getPlatformId() {
        return "android";
    }

    @Override
    public String getPlatformName() {
        return "Stock Android";
    }

    @Override
    public JSONObject getPlatformInfo() {
        JSONObject platform = new JSONObject();
        put(platform, "id", getPlatformId());
        put(platform, "name", getPlatformName());
        put(platform, "system_service", "unavailable");
        put(platform, "system_app", false);
        return platform;
    }

    @Override
    public JSONObject getCapabilities() {
        JSONObject capabilities = new JSONObject();
        PackageManager packageManager = context.getPackageManager();

        putCapability(capabilities, "device.info", "supported", false);
        putCapability(capabilities, "device.battery", "supported", false);
        putCapability(capabilities, "device.storage", "supported", false);
        putCapability(capabilities, "open.uri", "supported", false);
        putCapability(capabilities, "app_intents", "supported", false);
        putCapability(capabilities, "files", "permission_required", true);
        putCapability(capabilities, "notifications", "permission_required", true);
        NotificationManager notificationManager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        boolean notificationPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
        boolean notificationsEnabled = notificationManager != null
                && notificationManager.areNotificationsEnabled();
        putCapability(capabilities, "notification.show",
                notificationPermission && notificationsEnabled ? "supported" : "permission_required",
                !(notificationPermission && notificationsEnabled));
        putCapability(capabilities, "netbird.worker",
                NetBirdEmbeddedWorkerAdapter.isRuntimePresent() ? "supported" : "unavailable",
                false);
        putCapability(capabilities, "voice_input", "permission_required", true);
        putCapability(capabilities, "launcher", "user_selectable", true);
        boolean hasTorch = packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH);
        boolean cameraPermission = context.checkSelfPermission(Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED;
        putCapability(capabilities, "torch",
                !hasTorch ? "unavailable" : (cameraPermission ? "supported" : "permission_required"),
                hasTorch && !cameraPermission);
        putCapability(capabilities, "screen_capture", "user_confirmation_required", true);
        putCapability(capabilities, "accessibility_ui_control", "user_permission_required", true);
        putCapability(capabilities, "neronos.system_service", "unavailable", false);
        return capabilities;
    }

    protected static void putCapability(JSONObject target, String name, String status,
                                        boolean requiresPermission) {
        JSONObject value = new JSONObject();
        put(value, "status", status);
        put(value, "requires_permission", requiresPermission);
        put(target, name, value);
    }

    protected static void put(JSONObject target, String name, Object value) {
        try {
            target.put(name, value);
        } catch (JSONException ignored) {
            // JSONObject only fails for invalid values. All values above are
            // primitives or JSONObjects, so a malformed response is safer
            // than crashing the WebView bridge.
        }
    }
}
