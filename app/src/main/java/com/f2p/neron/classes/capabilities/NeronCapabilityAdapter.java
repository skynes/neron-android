package com.f2p.neron.classes.capabilities;

import org.json.JSONObject;

/**
 * Describes the platform capabilities available to the Neron client.
 *
 * The web client asks for capabilities instead of assuming that an Android
 * API or a NeronOS system service exists. Implementations must not perform a
 * privileged action while building this description.
 */
public interface NeronCapabilityAdapter {

    /** Stable platform identifier consumed by the web client. */
    String getPlatformId();

    /** Human-readable platform name for diagnostics. */
    String getPlatformName();

    /** Platform and system-service state. */
    JSONObject getPlatformInfo();

    /** Capability name -> status/details object. */
    JSONObject getCapabilities();
}
