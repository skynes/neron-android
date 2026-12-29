package com.f2p.neron.classes.netbird;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Typed result for the native NetBird/control-plane worker boundary.
 *
 * <p>This is deliberately not a VPN result. The Android worker does not create
 * a TUN, request VPN consent or expose a VpnService. It reports only the
 * control-plane lifecycle state and never contains setup keys, private keys,
 * bearer tokens or network handles.</p>
 */
public final class NetBirdWorkerResult {

    private final boolean ok;
    private final String operation;
    private final String state;
    private final String code;
    private final String message;
    private final boolean available;
    private final boolean connected;

    private NetBirdWorkerResult(
            boolean ok,
            String operation,
            String state,
            String code,
            String message,
            boolean available,
            boolean connected) {
        this.ok = ok;
        this.operation = operation;
        this.state = state;
        this.code = code;
        this.message = message;
        this.available = available;
        this.connected = connected;
    }

    public static NetBirdWorkerResult success(
            String operation,
            String state,
            boolean available,
            boolean connected) {
        return new NetBirdWorkerResult(
                true,
                operation,
                state,
                null,
                null,
                available,
                connected);
    }

    public static NetBirdWorkerResult unavailable(
            String operation,
            String code,
            String message) {
        return new NetBirdWorkerResult(
                false,
                operation,
                NetBirdWorkerContract.STATE_UNAVAILABLE,
                code,
                message,
                false,
                false);
    }

    public static NetBirdWorkerResult invalidOperation(String operation) {
        return new NetBirdWorkerResult(
                false,
                operation == null ? "" : operation,
                NetBirdWorkerContract.STATE_ERROR,
                "unknown_operation",
                "The NetBird worker operation is not supported.",
                false,
                false);
    }

    public boolean isOk() {
        return ok;
    }

    public String getOperation() {
        return operation;
    }

    public String getState() {
        return state;
    }

    public String getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }

    public boolean isAvailable() {
        return available;
    }

    public boolean isConnected() {
        return connected;
    }

    /**
     * Stable JSON representation for the future native control channel.
     * No caller-provided JSON or secret-bearing argument object is accepted.
     */
    public JSONObject toJson() {
        JSONObject result = new JSONObject();
        JSONObject data = new JSONObject();
        try {
            result.put("ok", ok);
            result.put("capability", NetBirdWorkerContract.CAPABILITY);
            result.put("operation", operation);
            result.put("status", ok ? "supported" : state);

            data.put("contract_version", NetBirdWorkerContract.VERSION);
            data.put("operation", operation);
            data.put("state", state);
            data.put("available", available);
            data.put("connected", connected);
            data.put("transport", ok && available ? "embedded-netstack" : "unavailable");
            data.put("target_mode", "embedded-netstack");
            data.put("system_tun", false);
            result.put("data", data);

            if (!ok) {
                JSONObject error = new JSONObject();
                error.put("code", code);
                error.put("message", message);
                result.put("error", error);
            }
        } catch (JSONException ignored) {
            return new JSONObject();
        }
        return result;
    }
}
