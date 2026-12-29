package com.f2p.neron.classes.agent;

import android.content.Context;

import com.f2p.neron.classes.capabilities.NeronCapabilityBroker;
import com.f2p.neron.classes.capabilities.NeronCapabilityResult;

import org.json.JSONObject;

/**
 * Minimal native Agent Core tool dispatcher.
 *
 * This is deliberately not a model loop yet. It owns the stable boundary
 * between a typed native tool call and the capability broker so WebView,
 * backend/device sessions and a future local planner can share execution.
 */
public final class NeronAgentCore {

    public static final String TOOL = "tool";
    public static final String CAPABILITY = "capability";
    public static final String ARGUMENTS = "arguments";
    public static final String CALL_ID = "call_id";

    private final NeronCapabilityBroker capabilityBroker;

    public NeronAgentCore(Context context) {
        this.capabilityBroker = new NeronCapabilityBroker(context);
    }

    /** Execute a typed capability through the shared broker. */
    public JSONObject execute(String capability, JSONObject arguments) {
        return capabilityBroker.execute(capability, arguments);
    }

    /**
     * Execute the first versioned Agent Core tool-call envelope:
     * {"tool":"device.info","arguments":{},"call_id":"..."}.
     */
    public JSONObject executeToolCall(JSONObject call) {
        if (call == null) {
            return NeronCapabilityResult.failure(
                    "agent.tool",
                    "invalid_argument",
                    "tool_call_required",
                    "A tool call object is required."
            ).toJson();
        }

        String capability = call.optString(TOOL,
                call.optString(CAPABILITY, "")).trim();
        if (capability.isEmpty()) {
            return NeronCapabilityResult.failure(
                    "agent.tool",
                    "invalid_argument",
                    "tool_required",
                    "The tool call must include 'tool'."
            ).toJson();
        }

        JSONObject arguments = call.optJSONObject(ARGUMENTS);
        if (arguments == null) {
            arguments = new JSONObject();
        }

        JSONObject result = execute(capability, arguments);
        String callId = call.optString(CALL_ID, "").trim();
        if (!callId.isEmpty()) {
            try {
                result.put(CALL_ID, callId);
            } catch (Exception ignored) {
                // The capability result is still useful without an optional id.
            }
        }
        return result;
    }
}
