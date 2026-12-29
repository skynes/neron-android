package com.f2p.neron.classes.capabilities;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.PackageInfo;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.net.Uri;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.StatFs;

import com.f2p.neron.BuildConfig;
import com.f2p.neron.classes.Components;
import com.f2p.neron.classes.netbird.NetBirdWorkerController;
import com.f2p.neron.classes.netbird.NetBirdWorkerResult;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Executes the small set of device capabilities that are safe to expose from
 * the portable APK. The broker is deliberately separate from the WebView
 * bridge so future Agent/MCP callers use the same implementation and result
 * envelope.
 */
public final class NeronCapabilityBroker {

    public static final String TORCH_SET = "torch.set";
    public static final String DEVICE_INFO = "device.info";
    public static final String DEVICE_BATTERY = "device.battery";
    public static final String DEVICE_STORAGE = "device.storage";
    public static final String NOTIFICATION_SHOW = "notification.show";
    public static final String NETBIRD_WORKER = "netbird.worker";
    public static final String OPEN_URI = "open.uri";

    private static final String NOTIFICATION_CHANNEL_ID = "neron.agent";
    private static final int DEFAULT_NOTIFICATION_ID = 0x4E524E;

    private final Context context;
    private final NetBirdWorkerController netBirdWorkerController;

    public NeronCapabilityBroker(Context context) {
        this.context = context.getApplicationContext();
        this.netBirdWorkerController = NetBirdWorkerController.getDefault(this.context);
    }

    /**
     * Executes a typed capability call.
     *
     * New device tools are added as separate typed methods, not as arbitrary
     * shell or WebView commands. The broker is shared by the WebView bridge
     * and the native Agent Core.
     */
    public JSONObject execute(String capability, JSONObject arguments) {
        if (TORCH_SET.equals(capability)) {
            return setTorch(arguments);
        }
        if (DEVICE_INFO.equals(capability)) {
            return deviceInfo();
        }
        if (DEVICE_BATTERY.equals(capability)) {
            return deviceBattery();
        }
        if (DEVICE_STORAGE.equals(capability)) {
            return deviceStorage();
        }
        if (NOTIFICATION_SHOW.equals(capability)) {
            return showNotification(arguments);
        }
        if (NETBIRD_WORKER.equals(capability)) {
            return netBirdWorker(arguments);
        }
        if (OPEN_URI.equals(capability)) {
            return openUri(arguments);
        }
        return NeronCapabilityResult.failure(
                capability,
                "unavailable",
                "unknown_capability",
                "Capability is not registered on this build."
        ).toJson();
    }

    private JSONObject deviceInfo() {
        try {
            JSONObject os = new JSONObject();
            os.put("name", "Android");
            os.put("version", Build.VERSION.RELEASE);
            os.put("sdk", Build.VERSION.SDK_INT);

            JSONObject app = new JSONObject();
            app.put("package", context.getPackageName());
            app.put("distribution", BuildConfig.NERON_DISTRIBUTION);
            PackageInfo packageInfo = context.getPackageManager().getPackageInfo(
                    context.getPackageName(), 0);
            if (packageInfo != null) {
                app.put("code", String.valueOf(packageInfo.getLongVersionCode()));
                app.put("version", packageInfo.versionName == null
                        ? JSONObject.NULL : packageInfo.versionName);
            }

            JSONObject data = new JSONObject();
            data.put("name", Components.getDeviceName());
            data.put("manufacturer", Build.MANUFACTURER);
            data.put("brand", Build.BRAND);
            data.put("model", Build.MODEL);
            data.put("device", Build.DEVICE);
            data.put("os", os);
            data.put("app", app);
            data.put("platform", NeronCapabilityRegistry.get(context).getPlatformInfo());
            return NeronCapabilityResult.success(DEVICE_INFO, data).toJson();
        } catch (Exception ignored) {
            return NeronCapabilityResult.failure(
                    DEVICE_INFO,
                    "unavailable",
                    "device_info_unavailable",
                    "Android device information could not be read."
            ).toJson();
        }
    }

    /**
     * Reads the public sticky battery snapshot. This does not require a
     * runtime permission and intentionally returns aggregate state only.
     */
    private JSONObject deviceBattery() {
        try {
            Intent batteryIntent = context.registerReceiver(
                    null, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (batteryIntent == null) {
                return NeronCapabilityResult.failure(
                        DEVICE_BATTERY,
                        "unavailable",
                        "battery_snapshot_unavailable",
                        "Android did not provide a battery snapshot."
                ).toJson();
            }

            int level = batteryIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = batteryIntent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            int status = batteryIntent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            int plugged = batteryIntent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
            int health = batteryIntent.getIntExtra(BatteryManager.EXTRA_HEALTH, -1);
            int temperature = batteryIntent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
            int voltage = batteryIntent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, Integer.MIN_VALUE);

            JSONObject data = new JSONObject();
            data.put("present", batteryIntent.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true));
            if (level >= 0 && scale > 0) {
                data.put("level_percent", Math.round((level * 100f) / scale));
            } else {
                data.put("level_percent", JSONObject.NULL);
            }
            data.put("status", batteryStatus(status));
            data.put("charging", status == BatteryManager.BATTERY_STATUS_CHARGING
                    || status == BatteryManager.BATTERY_STATUS_FULL
                    || plugged != 0);
            data.put("plugged", batteryPlugged(plugged));
            data.put("health", batteryHealth(health));
            if (temperature != Integer.MIN_VALUE) {
                data.put("temperature_celsius", temperature / 10.0);
            }
            if (voltage != Integer.MIN_VALUE) {
                data.put("voltage_mv", voltage);
            }
            return NeronCapabilityResult.success(DEVICE_BATTERY, data).toJson();
        } catch (Exception ignored) {
            return NeronCapabilityResult.failure(
                    DEVICE_BATTERY,
                    "unavailable",
                    "battery_read_failed",
                    "Android battery information could not be read."
            ).toJson();
        }
    }

    /**
     * Reports only the app-private data volume. It never enumerates arbitrary
     * files or asks for broad external-storage access.
     */
    private JSONObject deviceStorage() {
        try {
            StatFs stats = new StatFs(context.getFilesDir().getAbsolutePath());
            long total = stats.getTotalBytes();
            long available = stats.getAvailableBytes();
            JSONObject data = new JSONObject();
            data.put("scope", "app_data");
            data.put("total_bytes", total);
            data.put("available_bytes", available);
            data.put("used_bytes", Math.max(0L, total - available));
            return NeronCapabilityResult.success(DEVICE_STORAGE, data).toJson();
        } catch (Exception ignored) {
            return NeronCapabilityResult.failure(
                    DEVICE_STORAGE,
                    "unavailable",
                    "storage_read_failed",
                    "Android app storage information could not be read."
            ).toJson();
        }
    }

    private JSONObject showNotification(JSONObject arguments) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return NeronCapabilityResult.failure(
                    NOTIFICATION_SHOW,
                    "permission_required",
                    "notification_permission_required",
                    "Notification permission is required before Neron can show an agent notification."
            ).toJson();
        }

        String title = arguments == null ? "" : arguments.optString("title", "").trim();
        String body = arguments == null ? "" : arguments.optString("body", "").trim();
        if (title.isEmpty()) {
            return NeronCapabilityResult.failure(
                    NOTIFICATION_SHOW,
                    "invalid_argument",
                    "title_required",
                    "The 'title' argument is required."
            ).toJson();
        }
        if (body.isEmpty()) {
            return NeronCapabilityResult.failure(
                    NOTIFICATION_SHOW,
                    "invalid_argument",
                    "body_required",
                    "The 'body' argument is required."
            ).toJson();
        }
        if (title.length() > 120 || body.length() > 2000) {
            return NeronCapabilityResult.failure(
                    NOTIFICATION_SHOW,
                    "invalid_argument",
                    "notification_too_large",
                    "Notification title or body exceeds the allowed size."
            ).toJson();
        }

        NotificationManager manager = (NotificationManager) context.getSystemService(
                Context.NOTIFICATION_SERVICE);
        if (manager == null || !manager.areNotificationsEnabled()) {
            return NeronCapabilityResult.failure(
                    NOTIFICATION_SHOW,
                    "permission_required",
                    "notifications_blocked",
                    "Android notifications are disabled for Neron."
            ).toJson();
        }

        try {
            manager.createNotificationChannel(new NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    "Neron agent",
                    NotificationManager.IMPORTANCE_DEFAULT));
            int id = arguments == null ? DEFAULT_NOTIFICATION_ID
                    : arguments.optInt("id", DEFAULT_NOTIFICATION_ID);
            if (id <= 0) {
                return NeronCapabilityResult.failure(
                        NOTIFICATION_SHOW,
                        "invalid_argument",
                        "invalid_notification_id",
                        "The notification id must be positive."
                ).toJson();
            }
            Notification notification = new Notification.Builder(context, NOTIFICATION_CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(new Notification.BigTextStyle().bigText(body))
                    .setAutoCancel(true)
                    .build();
            manager.notify(id, notification);

            JSONObject data = new JSONObject();
            data.put("id", id);
            data.put("shown", true);
            return NeronCapabilityResult.success(NOTIFICATION_SHOW, data).toJson();
        } catch (SecurityException e) {
            return NeronCapabilityResult.failure(
                    NOTIFICATION_SHOW,
                    "permission_required",
                    "notification_permission_required",
                    "Android denied the notification request."
            ).toJson();
        } catch (Exception ignored) {
            return NeronCapabilityResult.failure(
                    NOTIFICATION_SHOW,
                    "unavailable",
                    "notification_failed",
                    "Android could not show the notification."
            ).toJson();
        }
    }

    private JSONObject netBirdWorker(JSONObject arguments) {
        String operation = arguments == null
                ? ""
                : arguments.optString("operation", "").trim();
        NetBirdWorkerResult result = netBirdWorkerController.execute(operation);
        return result.toJson();
    }

    private String batteryStatus(int status) {
        switch (status) {
            case BatteryManager.BATTERY_STATUS_CHARGING:
                return "charging";
            case BatteryManager.BATTERY_STATUS_DISCHARGING:
                return "discharging";
            case BatteryManager.BATTERY_STATUS_FULL:
                return "full";
            case BatteryManager.BATTERY_STATUS_NOT_CHARGING:
                return "not_charging";
            default:
                return "unknown";
        }
    }

    private String batteryPlugged(int plugged) {
        if (plugged == BatteryManager.BATTERY_PLUGGED_USB) return "usb";
        if (plugged == BatteryManager.BATTERY_PLUGGED_AC) return "ac";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1
                && plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS) return "wireless";
        return plugged == 0 ? "none" : "other";
    }

    private String batteryHealth(int health) {
        switch (health) {
            case BatteryManager.BATTERY_HEALTH_GOOD:
                return "good";
            case BatteryManager.BATTERY_HEALTH_OVERHEAT:
                return "overheat";
            case BatteryManager.BATTERY_HEALTH_DEAD:
                return "dead";
            case BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE:
                return "over_voltage";
            case BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE:
                return "failure";
            case BatteryManager.BATTERY_HEALTH_COLD:
                return "cold";
            default:
                return "unknown";
        }
    }

    private JSONObject openUri(JSONObject arguments) {
        final String rawUri;
        try {
            rawUri = arguments == null ? "" : arguments.optString("uri", "").trim();
        } catch (RuntimeException ignored) {
            return NeronCapabilityResult.failure(
                    OPEN_URI,
                    "invalid_argument",
                    "invalid_arguments",
                    "URI arguments could not be read."
            ).toJson();
        }

        if (rawUri.isEmpty()) {
            return NeronCapabilityResult.failure(
                    OPEN_URI,
                    "invalid_argument",
                    "uri_required",
                    "The 'uri' argument is required."
            ).toJson();
        }

        final Uri uri;
        try {
            uri = Uri.parse(rawUri);
        } catch (RuntimeException ignored) {
            return NeronCapabilityResult.failure(
                    OPEN_URI,
                    "invalid_argument",
                    "invalid_uri",
                    "The URI could not be parsed."
            ).toJson();
        }

        String scheme = uri.getScheme();
        if (scheme == null || !isAllowedUriScheme(scheme)) {
            return NeronCapabilityResult.failure(
                    OPEN_URI,
                    "unavailable",
                    "uri_scheme_not_allowed",
                    "This URI scheme is not allowed by the portable Agent Core."
            ).toJson();
        }

        Intent intent = new Intent(Intent.ACTION_VIEW, uri);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (context.getPackageManager().resolveActivity(
                intent, PackageManager.MATCH_DEFAULT_ONLY) == null) {
            return NeronCapabilityResult.failure(
                    OPEN_URI,
                    "unavailable",
                    "no_uri_handler",
                    "No installed application can open this URI."
            ).toJson();
        }

        try {
            context.startActivity(intent);
            JSONObject data = new JSONObject();
            data.put("uri", uri.toString());
            data.put("scheme", scheme.toLowerCase(java.util.Locale.ROOT));
            data.put("opened", true);
            return NeronCapabilityResult.success(OPEN_URI, data).toJson();
        } catch (ActivityNotFoundException | SecurityException e) {
            return NeronCapabilityResult.failure(
                    OPEN_URI,
                    "unavailable",
                    "uri_open_failed",
                    "Android could not open this URI."
            ).toJson();
        } catch (JSONException e) {
            return NeronCapabilityResult.failure(
                    OPEN_URI,
                    "unavailable",
                    "result_encoding_failed",
                    "URI result could not be encoded."
            ).toJson();
        }
    }

    private boolean isAllowedUriScheme(String scheme) {
        String normalized = scheme.toLowerCase(java.util.Locale.ROOT);
        return "http".equals(normalized)
                || "https".equals(normalized)
                || "mailto".equals(normalized)
                || "tel".equals(normalized)
                || "sms".equals(normalized)
                || "smsto".equals(normalized)
                || "geo".equals(normalized)
                || "market".equals(normalized)
                || "spotify".equals(normalized)
                || "tg".equals(normalized)
                || "telegram".equals(normalized);
    }

    private JSONObject setTorch(JSONObject arguments) {
        final boolean enabled;
        try {
            Object rawEnabled = arguments == null ? null : arguments.opt("enabled");
            if (!(rawEnabled instanceof Boolean)) {
                return NeronCapabilityResult.failure(
                        TORCH_SET,
                        "invalid_argument",
                        "invalid_enabled",
                        "The 'enabled' argument must be a boolean."
                ).toJson();
            }
            enabled = (Boolean) rawEnabled;
        } catch (RuntimeException ignored) {
            return NeronCapabilityResult.failure(
                    TORCH_SET,
                    "invalid_argument",
                    "invalid_arguments",
                    "Torch arguments could not be read."
            ).toJson();
        }

        if (!hasFlashHardware()) {
            return NeronCapabilityResult.failure(
                    TORCH_SET,
                    "unavailable",
                    "torch_unavailable",
                    "This device does not report a camera torch."
            ).toJson();
        }

        if (context.checkSelfPermission(Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED) {
            return NeronCapabilityResult.failure(
                    TORCH_SET,
                    "permission_required",
                    "camera_permission_required",
                    "Camera permission is required to control the torch."
            ).toJson();
        }

        CameraManager cameraManager =
                (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
        if (cameraManager == null) {
            return NeronCapabilityResult.failure(
                    TORCH_SET,
                    "unavailable",
                    "camera_service_unavailable",
                    "Android CameraManager is unavailable."
            ).toJson();
        }

        try {
            String cameraId = findTorchCameraId(cameraManager);
            if (cameraId == null) {
                return NeronCapabilityResult.failure(
                        TORCH_SET,
                        "unavailable",
                        "torch_unavailable",
                        "No camera with a usable torch was found."
                ).toJson();
            }

            cameraManager.setTorchMode(cameraId, enabled);
            JSONObject data = new JSONObject();
            data.put("enabled", enabled);
            data.put("camera_id", cameraId);
            return NeronCapabilityResult.success(TORCH_SET, data).toJson();
        } catch (SecurityException e) {
            return NeronCapabilityResult.failure(
                    TORCH_SET,
                    "permission_required",
                    "camera_permission_required",
                    "Android denied access to the camera torch."
            ).toJson();
        } catch (CameraAccessException e) {
            String code = e.getReason() == CameraAccessException.CAMERA_IN_USE
                    || e.getReason() == CameraAccessException.MAX_CAMERAS_IN_USE
                    ? "camera_busy" : "camera_access_failed";
            return NeronCapabilityResult.failure(
                    TORCH_SET,
                    "unavailable",
                    code,
                    "Android could not access the camera torch."
            ).toJson();
        } catch (IllegalArgumentException e) {
            return NeronCapabilityResult.failure(
                    TORCH_SET,
                    "unavailable",
                    "invalid_camera",
                    "Android rejected the selected torch camera."
            ).toJson();
        } catch (JSONException e) {
            return NeronCapabilityResult.failure(
                    TORCH_SET,
                    "unavailable",
                    "result_encoding_failed",
                    "Torch state could not be encoded."
            ).toJson();
        }
    }

    private boolean hasFlashHardware() {
        return context.getPackageManager().hasSystemFeature(
                PackageManager.FEATURE_CAMERA_FLASH);
    }

    private String findTorchCameraId(CameraManager cameraManager)
            throws CameraAccessException {
        String fallback = null;
        for (String cameraId : cameraManager.getCameraIdList()) {
            CameraCharacteristics characteristics =
                    cameraManager.getCameraCharacteristics(cameraId);
            Boolean flashAvailable = characteristics.get(
                    CameraCharacteristics.FLASH_INFO_AVAILABLE);
            if (!Boolean.TRUE.equals(flashAvailable)) {
                continue;
            }

            Integer lensFacing = characteristics.get(
                    CameraCharacteristics.LENS_FACING);
            if (lensFacing != null
                    && lensFacing == CameraCharacteristics.LENS_FACING_BACK) {
                return cameraId;
            }
            if (fallback == null) {
                fallback = cameraId;
            }
        }
        return fallback;
    }
}
