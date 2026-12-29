package com.f2p.neron.classes.netbird;

import android.content.Context;

/**
 * Thread-safe lifecycle facade for native callers.
 *
 * <p>Only the operation is accepted. This prevents a WebView/model caller
 * from smuggling setup keys or private tokens into the worker boundary.</p>
 */
public final class NetBirdWorkerController {

    private static NetBirdWorkerController defaultInstance;

    private final NetBirdWorkerAdapter adapter;
    private final NetBirdWorkerSecrets secrets;

    /**
     * Creates the production-safe default controller. The optional embedded
     * runtime and native enrollment state decide whether starts can proceed;
     * missing inputs fail closed.
     */
    public NetBirdWorkerController(Context context) {
        if (context == null) {
            throw new IllegalArgumentException("context is required");
        }
        this.secrets = new NetBirdWorkerSecrets(context);
        this.adapter = new NetBirdEmbeddedWorkerAdapter(context, this.secrets);
    }

    /** Keeps the embedded peer alive across separate WebView tool calls. */
    public static synchronized NetBirdWorkerController getDefault(Context context) {
        if (defaultInstance == null) {
            defaultInstance = new NetBirdWorkerController(context);
        }
        return defaultInstance;
    }

    /**
     * Injectable constructor for the eventual native adapter and unit tests.
     */
    public NetBirdWorkerController(NetBirdWorkerAdapter adapter) {
        if (adapter == null) {
            throw new IllegalArgumentException("adapter is required");
        }
        this.adapter = adapter;
        this.secrets = null;
    }

    public synchronized NetBirdWorkerResult enable() {
        return adapter.enable();
    }

    public synchronized NetBirdWorkerResult disable() {
        return adapter.disable();
    }

    public synchronized NetBirdWorkerResult status() {
        return adapter.status();
    }

    /** Dispatches only the versioned, secret-free worker operations. */
    public synchronized NetBirdWorkerResult execute(String operation) {
        if (NetBirdWorkerContract.OP_ENABLE.equals(operation)) {
            return enable();
        }
        if (NetBirdWorkerContract.OP_DISABLE.equals(operation)) {
            return disable();
        }
        if (NetBirdWorkerContract.OP_STATUS.equals(operation)) {
            return status();
        }
        return NetBirdWorkerResult.invalidOperation(operation);
    }

    /** Clears native enrollment state after a future real adapter disconnects. */
    public synchronized void clearStoredSecrets() {
        if (secrets != null) {
            secrets.clear();
        }
    }
}
