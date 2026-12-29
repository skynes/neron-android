package com.f2p.neron.classes.netbird;

/**
 * Native implementation seam for the NetBird worker.
 *
 * <p>The initial checkout intentionally provides a fail-closed implementation
 * because the upstream Android client is not vendored and its GPL packaging
 * decision is not part of this APK. A real adapter can later implement this
 * interface using the pinned upstream/fork runtime.</p>
 */
public interface NetBirdWorkerAdapter {

    NetBirdWorkerResult enable();

    NetBirdWorkerResult disable();

    NetBirdWorkerResult status();
}
