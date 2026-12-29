package com.f2p.neron.classes.netbird;

import android.content.Context;

import com.f2p.neron.classes.Components;

import org.json.JSONObject;

import java.io.File;
import java.lang.reflect.Method;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Optional reflection adapter for the Desktop-compatible embedded NetBird AAR.
 *
 * <p>The AAR is deliberately optional so the normal Play build remains
 * unchanged until enrollment and lifecycle acceptance are complete. Reflection
 * keeps the Java app compilable without the optional artifact while preserving
 * a narrow native boundary when the artifact is supplied to Gradle.</p>
 */
public final class NetBirdEmbeddedWorkerAdapter implements NetBirdWorkerAdapter {

    private static final String BRIDGE_CLASS =
            "one.neron.android.netbird.netbirdandroid.Netbirdandroid";
    private static final String CLIENT_CLASS =
            "one.neron.android.netbird.netbirdandroid.Client";
    private static final long DEFAULT_TIMEOUT_SECONDS = 45L;
    private static final long HEARTBEAT_INTERVAL_SECONDS = 30L;

    private final Context context;
    private final NetBirdWorkerSecrets secrets;
    private final Method newClient;
    private final Method start;
    private final Method stop;
    private final Method status;
    private final ScheduledExecutorService controlExecutor =
            Executors.newSingleThreadScheduledExecutor();
    private ScheduledFuture<?> heartbeatTask;
    private Object client;

    public NetBirdEmbeddedWorkerAdapter(Context context, NetBirdWorkerSecrets secrets) {
        if (context == null || secrets == null) {
            throw new IllegalArgumentException("context and secrets are required");
        }
        this.context = context.getApplicationContext();
        this.secrets = secrets;

        Method discoveredNew = null;
        Method discoveredStart = null;
        Method discoveredStop = null;
        Method discoveredStatus = null;
        try {
            Class<?> bridge = Class.forName(BRIDGE_CLASS);
            discoveredNew = bridge.getMethod(
                    "new_", String.class, String.class, String.class, String.class);
            Class<?> clientClass = Class.forName(CLIENT_CLASS);
            discoveredStart = clientClass.getMethod("start", long.class);
            discoveredStop = clientClass.getMethod("stop", long.class);
            discoveredStatus = clientClass.getMethod("status");
        } catch (ReflectiveOperationException ignored) {
            // The optional AAR is not present in the default APK.
        }
        this.newClient = discoveredNew;
        this.start = discoveredStart;
        this.stop = discoveredStop;
        this.status = discoveredStatus;
    }

    /** Returns true only when the optional gomobile AAR is on the APK classpath. */
    public static boolean isRuntimePresent() {
        try {
            Class.forName(BRIDGE_CLASS);
            Class.forName(CLIENT_CLASS);
            return true;
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    @Override
    public synchronized NetBirdWorkerResult enable() {
        if (!isRuntimeAvailable()) {
            return unavailable(NetBirdWorkerContract.OP_ENABLE,
                    "embedded_runtime_missing",
                    "Desktop-compatible embedded NetBird AAR is not wired into this APK.");
        }
        if (client != null) {
            return status();
        }

        String managementUrl = secrets.readManagementUrl();
        String setupKey = secrets.readSetupKey();
        if (!isHttpsUrl(managementUrl) || setupKey == null || setupKey.trim().isEmpty()) {
            return unavailable(NetBirdWorkerContract.OP_ENABLE,
                    "enrollment_required",
                    "Native NetBird management URL and setup key are required.");
        }

        File dataDir = new File(context.getFilesDir(), "netbird");
        if (!dataDir.exists() && !dataDir.mkdirs()) {
            return unavailable(NetBirdWorkerContract.OP_ENABLE,
                    "data_dir_unavailable",
                    "The private NetBird data directory could not be created.");
        }
        boolean hasExistingState = new File(dataDir, "config.json").isFile()
                || new File(dataDir, "state.json").isFile();
        if ((setupKey == null || setupKey.trim().isEmpty()) && !hasExistingState) {
            return unavailable(NetBirdWorkerContract.OP_ENABLE,
                    "enrollment_required",
                    "Native NetBird enrollment is required before the first start.");
        }

        try {
            Object created = newClient.invoke(
                    null,
                    Components.getDeviceName(),
                    managementUrl,
                    setupKey == null ? "" : setupKey,
                    dataDir.getAbsolutePath());
            start.invoke(created, DEFAULT_TIMEOUT_SECONDS);
            client = created;
            startHeartbeat();
            // The embedded client consumes setup key during initial enrollment;
            // it must not remain in the encrypted store after success.
            secrets.clearSetupKey();
            return status();
        } catch (ReflectiveOperationException ignored) {
            return unavailable(NetBirdWorkerContract.OP_ENABLE,
                    "runtime_start_failed",
                    "The embedded NetBird runtime could not be started.");
        }
    }

    @Override
    public synchronized NetBirdWorkerResult disable() {
        if (client == null) {
            return NetBirdWorkerResult.success(
                    NetBirdWorkerContract.OP_DISABLE,
                    NetBirdWorkerContract.STATE_DISABLED,
                    isRuntimeAvailable(),
                    false);
        }
        try {
            stop.invoke(client, DEFAULT_TIMEOUT_SECONDS);
        } catch (ReflectiveOperationException ignored) {
            client = null;
            stopHeartbeat();
            return unavailable(NetBirdWorkerContract.OP_DISABLE,
                    "runtime_stop_failed",
                    "The embedded NetBird runtime could not be stopped cleanly.");
        }
        client = null;
        stopHeartbeat();
        reportStatusAsync(disconnectedStatus());
        return NetBirdWorkerResult.success(
                NetBirdWorkerContract.OP_DISABLE,
                NetBirdWorkerContract.STATE_DISABLED,
                true,
                false);
    }

    @Override
    public synchronized NetBirdWorkerResult status() {
        if (!isRuntimeAvailable()) {
            return unavailable(NetBirdWorkerContract.OP_STATUS,
                    "embedded_runtime_missing",
                    "Desktop-compatible embedded NetBird AAR is not wired into this APK.");
        }
        if (client == null) {
            return NetBirdWorkerResult.success(
                    NetBirdWorkerContract.OP_STATUS,
                    NetBirdWorkerContract.STATE_DISABLED,
                    true,
                    false);
        }
        try {
            String rawStatus = String.valueOf(status.invoke(client));
            JSONObject payload = new JSONObject(rawStatus);
            String state = payload.optString(
                    "state", NetBirdWorkerContract.STATE_STARTING);
            boolean connected = NetBirdWorkerContract.STATE_CONNECTED.equals(state);
            reportStatusAsync(payload);
            return NetBirdWorkerResult.success(
                    NetBirdWorkerContract.OP_STATUS,
                    state,
                    true,
                    connected);
        } catch (Exception ignored) {
            return unavailable(NetBirdWorkerContract.OP_STATUS,
                    "runtime_status_failed",
                    "The embedded NetBird runtime status could not be read.");
        }
    }

    private boolean isRuntimeAvailable() {
        return newClient != null && start != null && stop != null && status != null;
    }

    private synchronized void startHeartbeat() {
        if (heartbeatTask != null && !heartbeatTask.isCancelled()) {
            return;
        }
        heartbeatTask = controlExecutor.scheduleWithFixedDelay(() -> {
            try {
                new NeronDeviceControlClient(context, secrets).heartbeat("online");
            } catch (Exception ignored) {
                // The next heartbeat retries after a transient control-plane failure.
            }
            status();
        }, 0, HEARTBEAT_INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    private synchronized void stopHeartbeat() {
        if (heartbeatTask != null) {
            heartbeatTask.cancel(false);
            heartbeatTask = null;
        }
    }

    private void reportStatusAsync(JSONObject payload) {
        final String serialized = payload == null ? "{}" : payload.toString();
        controlExecutor.execute(() -> {
            try {
                new NeronDeviceControlClient(context, secrets)
                        .reportNetbirdStatus(new JSONObject(serialized));
            } catch (Exception ignored) {
                // Status reporting must never make local worker control fail.
            }
        });
    }

    private static JSONObject disconnectedStatus() {
        JSONObject status = new JSONObject();
        try {
            status.put("state", "disconnected");
        } catch (Exception ignored) {
            // The constant above is always valid JSON.
        }
        return status;
    }

    private static boolean isHttpsUrl(String value) {
        return value != null
                && value.startsWith("https://")
                && !value.contains("\r")
                && !value.contains("\n")
                && value.length() <= 2048;
    }

    private static NetBirdWorkerResult unavailable(
            String operation, String code, String message) {
        return NetBirdWorkerResult.unavailable(operation, code, message);
    }
}
