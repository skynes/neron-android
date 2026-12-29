package com.f2p.neron.classes.netbird;

/**
 * Versioned, secret-free contract for the native NetBird worker lifecycle.
 *
 * <p>The contract intentionally accepts only an operation name. Setup keys,
 * peer private keys and management tokens are obtained and consumed by the
 * native adapter; they are never part of this boundary.</p>
 */
public final class NetBirdWorkerContract {

    public static final int VERSION = 1;
    public static final String CAPABILITY = "netbird.worker";

    public static final String OP_ENABLE = "enable";
    public static final String OP_DISABLE = "disable";
    public static final String OP_STATUS = "status";

    public static final String STATE_DISABLED = "disabled";
    public static final String STATE_STARTING = "starting";
    public static final String STATE_CONNECTED = "connected";
    public static final String STATE_STOPPING = "stopping";
    public static final String STATE_UNAVAILABLE = "unavailable";
    public static final String STATE_ERROR = "error";

    private NetBirdWorkerContract() {
    }

    public static boolean isKnownOperation(String operation) {
        return OP_ENABLE.equals(operation)
                || OP_DISABLE.equals(operation)
                || OP_STATUS.equals(operation);
    }

    public static String capabilityFor(String operation) {
        return CAPABILITY + "." + (operation == null ? "unknown" : operation);
    }
}
