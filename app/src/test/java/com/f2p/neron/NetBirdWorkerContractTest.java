package com.f2p.neron;

import com.f2p.neron.classes.netbird.NetBirdWorkerContract;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class NetBirdWorkerContractTest {

    @Test
    public void contractHasOnlyLifecycleOperations() {
        assertTrue(NetBirdWorkerContract.isKnownOperation(NetBirdWorkerContract.OP_ENABLE));
        assertTrue(NetBirdWorkerContract.isKnownOperation(NetBirdWorkerContract.OP_DISABLE));
        assertTrue(NetBirdWorkerContract.isKnownOperation(NetBirdWorkerContract.OP_STATUS));
        assertFalse(NetBirdWorkerContract.isKnownOperation("credential_input"));
        assertFalse(NetBirdWorkerContract.isKnownOperation("not_a_lifecycle_operation"));
    }

    @Test
    public void capabilityNameIsVersionedByOperation() {
        assertEquals(
                "netbird.worker.status",
                NetBirdWorkerContract.capabilityFor(NetBirdWorkerContract.OP_STATUS));
        assertEquals(1, NetBirdWorkerContract.VERSION);
    }
}
