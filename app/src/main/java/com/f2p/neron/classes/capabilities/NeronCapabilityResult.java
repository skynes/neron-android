package com.f2p.neron.classes.capabilities;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Stable result envelope returned by executable device capabilities.
 *
 * A capability may be unavailable even when the Android app itself is healthy.
 * Keeping the status beside the error lets the agent choose a fallback instead
 * of treating every failure as an internal exception.
 */
public final class NeronCapabilityResult {

    private final boolean ok;
    private final String capability;
    private final String status;
    private final String code;
    private final String message;
    private final JSONObject data;

    private NeronCapabilityResult(boolean ok, String capability, String status,
                                  String code, String message, JSONObject data) {
        this.ok = ok;
        this.capability = capability;
        this.status = status;
        this.code = code;
        this.message = message;
        this.data = data;
    }

    public static NeronCapabilityResult success(String capability, JSONObject data) {
        return new NeronCapabilityResult(true, capability, "supported",
                null, null, data);
    }

    public static NeronCapabilityResult failure(String capability, String status,
                                                String code, String message) {
        return new NeronCapabilityResult(false, capability, status,
                code, message, null);
    }

    public boolean isOk() {
        return ok;
    }

    public String getCapability() {
        return capability;
    }

    public String getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }

    public JSONObject toJson() {
        JSONObject result = new JSONObject();
        try {
            result.put("ok", ok);
            result.put("capability", capability);
            result.put("status", status);
            if (ok) {
                if (data != null) {
                    result.put("data", data);
                }
            } else {
                JSONObject error = new JSONObject();
                error.put("code", code);
                error.put("message", message);
                result.put("error", error);
            }
        } catch (JSONException ignored) {
            // All values above are controlled primitives or JSONObjects. Keep
            // the bridge alive even if a platform JSON implementation fails.
            return new JSONObject();
        }
        return result;
    }
}
