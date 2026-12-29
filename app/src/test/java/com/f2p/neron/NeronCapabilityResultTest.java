package com.f2p.neron;

import com.f2p.neron.classes.capabilities.NeronCapabilityResult;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class NeronCapabilityResultTest {

    @Test
    public void successKeepsStableFields() {
        NeronCapabilityResult result = NeronCapabilityResult.success("torch.set", null);

        assertTrue(result.isOk());
        assertEquals("torch.set", result.getCapability());
        assertEquals("supported", result.getStatus());
    }

    @Test
    public void failureKeepsActionableStatusAndCode() {
        NeronCapabilityResult result = NeronCapabilityResult.failure(
                "torch.set",
                "permission_required",
                "camera_permission_required",
                "Camera permission is required."
        );

        assertFalse(result.isOk());
        assertEquals("permission_required", result.getStatus());
        assertEquals("camera_permission_required", result.getCode());
        assertEquals("Camera permission is required.", result.getMessage());
    }
}
