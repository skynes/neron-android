package com.f2p.neron;

import com.f2p.neron.classes.netbird.NetBirdWorkerContract;
import com.f2p.neron.classes.netbird.NetBirdWorkerResult;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class NetBirdWorkerResultTest {

    @Test
    public void unavailableResultFailsClosed() {
        NetBirdWorkerResult result = NetBirdWorkerResult.unavailable(
                NetBirdWorkerContract.OP_ENABLE,
                "control_plane_not_connected",
                "runtime missing");

        assertFalse(result.isOk());
        assertEquals(NetBirdWorkerContract.STATE_UNAVAILABLE, result.getState());
        assertFalse(result.isAvailable());
        assertFalse(result.isConnected());

        assertEquals("control_plane_not_connected", result.getCode());
        assertEquals("runtime missing", result.getMessage());
    }

    @Test
    public void disableIsRepresentedAsSafeState() {
        NetBirdWorkerResult result = NetBirdWorkerResult.success(
                NetBirdWorkerContract.OP_DISABLE,
                NetBirdWorkerContract.STATE_DISABLED,
                true,
                false);

        assertTrue(result.isOk());
        assertEquals(NetBirdWorkerContract.STATE_DISABLED, result.getState());
        assertFalse(result.isConnected());
    }
}
