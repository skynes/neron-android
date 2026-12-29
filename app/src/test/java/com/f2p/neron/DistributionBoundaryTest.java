package com.f2p.neron;

import com.f2p.neron.classes.capabilities.NeronOSCapabilityAdapter;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class DistributionBoundaryTest {
    @Test
    public void packageIdentitySelectsTheClientWithoutLookingUpOtherApps() {
        // No Context is available. Selecting the adapter must not query installed packages.
        if ("com.f2p.neron.community".equals(BuildConfig.APPLICATION_ID)) {
            assertEquals("community", BuildConfig.NERON_DISTRIBUTION);
            assertFalse(BuildConfig.NERONOS_VARIANT);
            assertFalse(NeronOSCapabilityAdapter.isAvailable(null));
        } else if ("com.f2p.neron".equals(BuildConfig.APPLICATION_ID)) {
            assertEquals("portable", BuildConfig.NERON_DISTRIBUTION);
            assertFalse(NeronOSCapabilityAdapter.isAvailable(null));
        } else {
            assertEquals("net.skynes.neronos", BuildConfig.APPLICATION_ID);
            assertEquals("neronos", BuildConfig.NERON_DISTRIBUTION);
            assertTrue(NeronOSCapabilityAdapter.isAvailable(null));
        }
    }
}
