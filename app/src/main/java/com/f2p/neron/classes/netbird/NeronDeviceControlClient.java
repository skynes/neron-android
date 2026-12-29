package com.f2p.neron.classes.netbird;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.Uri;
import android.provider.Settings;
import android.webkit.CookieManager;

import com.f2p.neron.BuildConfig;
import com.f2p.neron.classes.Components;
import com.f2p.neron.classes.Config;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Native account-to-device enrollment client.
 *
 * <p>The WebView only triggers this operation. The authenticated OWUI session
 * cookie is used to call the account endpoint, while the returned device token
 * and NetBird setup key are consumed immediately by native Keystore storage.
 * Neither secret is included in the object returned to JavaScript.</p>
 */
public final class NeronDeviceControlClient {

    private static final int CONTRACT_VERSION = 1;
    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 20_000;
    private static final String INSTALL_ID_KEY = "android_install_identity_v1";
    private static final String CONTROL_PATH = "/api/neron/v1/me/devices/register-control";
    private static final String DEVICE_CONTROL_PATH = "/api/neron/v1/device/control";

    private final Context context;
    private final NetBirdWorkerSecrets secrets;

    public NeronDeviceControlClient(Context context, NetBirdWorkerSecrets secrets) {
        if (context == null || secrets == null) {
            throw new IllegalArgumentException("context and secrets are required");
        }
        this.context = context.getApplicationContext();
        this.secrets = secrets;
    }

    /**
     * Registers or refreshes the Android control device and stores any
     * one-use NetBird enrollment material in native Keystore-backed storage.
     */
    public JSONObject registerControl() throws Exception {
        String cookie = CookieManager.getInstance().getCookie(Config.defaultUrl());
        if (cookie == null || cookie.trim().isEmpty()) {
            throw new ControlException(
                    "account_session_required",
                    "An authenticated Neron WebView session is required.");
        }

        JSONObject response = postRegistration(cookie);
        String deviceToken = nonEmpty(response.optString("deviceToken", ""));
        if (deviceToken == null) {
            // The backend intentionally omits a preserved token on repeated
            // registration; the native copy is already in Keystore.
            deviceToken = secrets.readDeviceToken();
        }
        if (deviceToken == null) {
            throw new ControlException(
                    "device_token_missing",
                    "The control plane did not return an Android device token.");
        }

        JSONObject netbird = response.optJSONObject("netbird");
        String managementUrl = netbird == null
                ? null
                : nonEmpty(netbird.optString("managementUrl", ""));
        String setupKey = netbird == null
                ? null
                : nonEmpty(netbird.optString("setupKey", ""));

        // Secrets are written only after the complete response is validated.
        secrets.storeDeviceToken(deviceToken);
        if (managementUrl != null) {
            secrets.storeManagementUrl(managementUrl);
        }
        if (setupKey != null) {
            secrets.storeSetupKey(setupKey);
        }

        JSONObject result = new JSONObject();
        result.put("ok", true);
        result.put("status", "registered");
        JSONObject publicDevice = response.optJSONObject("device");
        if (publicDevice != null) {
            result.put("device", publicDevice);
        }
        if (netbird != null) {
            result.put("netbird", publicNetbird(netbird));
        }
        return result;
    }

    /** Reports the Android process heartbeat through the scoped device token. */
    public void heartbeat(String status) throws Exception {
        JSONObject body = new JSONObject();
        body.put("status", nonEmpty(status) == null ? "online" : nonEmpty(status));
        postDeviceControl("/heartbeat", body);
    }

    /** Reports only bounded NetBird runtime fields to the control plane. */
    public void reportNetbirdStatus(JSONObject runtimeStatus) throws Exception {
        JSONObject body = new JSONObject();
        String state = runtimeStatus == null
                ? "unavailable"
                : runtimeStatus.optString("state", "unavailable");
        if ("starting".equals(state)) state = "pending";
        if ("disabled".equals(state)) state = "disconnected";
        if ("error".equals(state)) state = "unavailable";
        body.put("state", state);
        copyIfPresent(runtimeStatus, body, "peerId");
        copyIfPresent(runtimeStatus, body, "netbirdIp");
        postDeviceControl("/netbird/status", body);
    }

    private JSONObject postRegistration(String cookie) throws Exception {
        URL endpoint = new URL(controlEndpoint(CONTROL_PATH));
        HttpURLConnection connection = (HttpURLConnection) endpoint.openConnection();
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setDoOutput(true);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        connection.setRequestProperty("Cookie", cookie);
        connection.setRequestProperty("X-Neron-Android-Registration", "1");
        connection.setRequestProperty("X-Neron-Android-Contract", String.valueOf(CONTRACT_VERSION));
        connection.setRequestProperty("X-Neron-Android-Version", appVersion());

        JSONObject body = new JSONObject();
        body.put("deviceId", "android:" + deviceId(context, secrets));
        body.put("kind", "android");
        body.put("name", Components.getDeviceName());
        body.put("os", "Android " + android.os.Build.VERSION.RELEASE);
        body.put("appVersion", appVersion());
        body.put("runtime", "android");
        body.put("capabilities", capabilities());
        body.put("execution", "native-agent");
        body.put("storage", "private-app");
        body.put("preserveDeviceToken", secrets.readDeviceToken() != null);

        byte[] request = body.toString().getBytes(StandardCharsets.UTF_8);
        try (OutputStream output = connection.getOutputStream()) {
            output.write(request);
        }

        int status = connection.getResponseCode();
        String payload = readBody(status >= 400
                ? connection.getErrorStream()
                : connection.getInputStream());
        JSONObject parsed = payload.isEmpty() ? new JSONObject() : new JSONObject(payload);
        if (status < 200 || status >= 300) {
            JSONObject error = parsed.optJSONObject("error");
            String code = error == null
                    ? "device_control_registration_failed"
                    : nonEmpty(error.optString("code", ""));
            String message = error == null
                    ? "The Neron control plane rejected Android registration."
                    : nonEmpty(error.optString("message", ""));
            throw new ControlException(
                    code == null ? "device_control_registration_failed" : code,
                    message == null ? "The Neron control plane rejected Android registration." : message);
        }
        return parsed;
    }

    private JSONObject postDeviceControl(String path, JSONObject body) throws Exception {
        String deviceToken = nonEmpty(secrets.readDeviceToken());
        if (deviceToken == null) {
            throw new ControlException(
                    "device_token_missing",
                    "The Android device is not registered for control.");
        }
        URL endpoint = new URL(controlEndpoint(DEVICE_CONTROL_PATH + path));
        HttpURLConnection connection = (HttpURLConnection) endpoint.openConnection();
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setDoOutput(true);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        connection.setRequestProperty("Authorization", "Bearer " + deviceToken);
        byte[] request = body.toString().getBytes(StandardCharsets.UTF_8);
        try (OutputStream output = connection.getOutputStream()) {
            output.write(request);
        }
        int status = connection.getResponseCode();
        String payload = readBody(status >= 400
                ? connection.getErrorStream()
                : connection.getInputStream());
        JSONObject parsed = payload.isEmpty() ? new JSONObject() : new JSONObject(payload);
        if (status < 200 || status >= 300) {
            JSONObject error = parsed.optJSONObject("error");
            String code = error == null
                    ? "device_control_request_failed"
                    : nonEmpty(error.optString("code", ""));
            String message = error == null
                    ? "The Android device control request was rejected."
                    : nonEmpty(error.optString("message", ""));
            throw new ControlException(
                    code == null ? "device_control_request_failed" : code,
                    message == null ? "The Android device control request was rejected." : message);
        }
        return parsed;
    }

    private JSONArray capabilities() {
        JSONArray capabilities = new JSONArray();
        capabilities.put("device.info");
        capabilities.put("device.battery");
        capabilities.put("device.storage");
        capabilities.put("open.uri");
        capabilities.put("torch.set");
        capabilities.put("notification.show");
        capabilities.put("netbird.worker");
        return capabilities;
    }

    /** Keep setupKey out of the WebView response even if the backend adds fields. */
    private JSONObject publicNetbird(JSONObject source) throws Exception {
        JSONObject result = new JSONObject();
        copyIfPresent(source, result, "configured");
        copyIfPresent(source, result, "managementUrl");
        copyIfPresent(source, result, "state");
        copyIfPresent(source, result, "peerId");
        copyIfPresent(source, result, "netbirdIp");
        copyIfPresent(source, result, "setupKeyExpiresAt");
        return result;
    }

    private static void copyIfPresent(JSONObject source, JSONObject target, String key)
            throws Exception {
        if (source != null && source.has(key) && !source.isNull(key)) {
            target.put(key, source.get(key));
        }
    }

    static synchronized String deviceId(Context context, NetBirdWorkerSecrets secrets) {
        String stored = nonEmpty(Config.GetValue(INSTALL_ID_KEY));
        if (stored != null) return stored;
        if (secrets.hasEnrollmentState()) {
            String legacy = legacyEnrollmentId(context);
            if (legacy != null) return legacy;
        }
        String generated = UUID.randomUUID().toString().replace("-", "");
        Config.SetValue(generated, INSTALL_ID_KEY);
        return generated;
    }

    @SuppressLint("HardwareIds")
    private static String legacyEnrollmentId(Context context) {
        return nonEmpty(Settings.Secure.getString(context.getContentResolver(), Settings.Secure.ANDROID_ID));
    }

    private String appVersion() {
        return BuildConfig.VERSION_NAME == null ? "unknown" : BuildConfig.VERSION_NAME;
    }

    private static String controlEndpoint(String path) throws Exception {
        Uri base = Uri.parse(Config.defaultUrl());
        if (!"https".equalsIgnoreCase(base.getScheme())
                || !Config.isPrimaryHost(base.getHost())) {
            throw new ControlException("control_url_invalid", "The Neron control URL is not trusted.");
        }
        String authority = base.getHost();
        if (base.getPort() > 0) {
            authority += ":" + base.getPort();
        }
        return "https://" + authority + path;
    }

    private static String readBody(InputStream input) throws Exception {
        if (input == null) return "";
        StringBuilder builder = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line);
            }
        }
        return builder.toString();
    }

    private static String nonEmpty(String value) {
        String normalized = value == null ? "" : value.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    public static final class ControlException extends Exception {
        private final String code;

        public ControlException(String code, String message) {
            super(message);
            this.code = code;
        }

        public String getCode() {
            return code;
        }
    }
}
