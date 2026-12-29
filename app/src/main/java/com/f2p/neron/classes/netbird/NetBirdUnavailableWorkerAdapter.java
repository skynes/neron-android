package com.f2p.neron.classes.netbird;

import android.content.Context;

/**
 * Safe default until the native Neron control-plane worker is connected. It
 * never starts a VPN service, establishes a tunnel, or accepts a setup key or
 * token from the UI bridge.
 */
public final class NetBirdUnavailableWorkerAdapter implements NetBirdWorkerAdapter {

    public NetBirdUnavailableWorkerAdapter(Context context) {
        // Keep the constructor context-shaped so the real adapter can later
        // receive application context without changing the controller seam.
        if (context == null) {
            throw new IllegalArgumentException("context is required");
        }
    }

    @Override
    public NetBirdWorkerResult enable() {
        return unavailable(NetBirdWorkerContract.OP_ENABLE);
    }

    @Override
    public NetBirdWorkerResult disable() {
        // Stop is safe and idempotent even when no runtime is bundled.
        return NetBirdWorkerResult.success(
                NetBirdWorkerContract.OP_DISABLE,
                NetBirdWorkerContract.STATE_DISABLED,
                false,
                false);
    }

    @Override
    public NetBirdWorkerResult status() {
        return unavailable(NetBirdWorkerContract.OP_STATUS);
    }

    private static NetBirdWorkerResult unavailable(String operation) {
        return NetBirdWorkerResult.unavailable(
                operation,
                "control_plane_not_connected",
                "Native Neron control-plane worker is not connected; worker start is disabled.");
    }
}
