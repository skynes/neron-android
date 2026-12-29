package com.f2p.neron;

import com.f2p.neron.classes.netbird.NetBirdWorkerAdapter;
import com.f2p.neron.classes.netbird.NetBirdWorkerContract;
import com.f2p.neron.classes.netbird.NetBirdWorkerController;
import com.f2p.neron.classes.netbird.NetBirdWorkerResult;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

public class NetBirdWorkerControllerTest {

    @Test
    public void dispatchesLifecycleCallsToInjectedNativeAdapter() {
        RecordingAdapter adapter = new RecordingAdapter();
        NetBirdWorkerController controller = new NetBirdWorkerController(adapter);

        assertEquals(NetBirdWorkerContract.OP_ENABLE,
                controller.execute(NetBirdWorkerContract.OP_ENABLE).getOperation());
        assertEquals(NetBirdWorkerContract.OP_DISABLE,
                controller.execute(NetBirdWorkerContract.OP_DISABLE).getOperation());
        assertEquals(NetBirdWorkerContract.OP_STATUS,
                controller.execute(NetBirdWorkerContract.OP_STATUS).getOperation());
        assertEquals(3, adapter.calls);
    }

    @Test
    public void unknownOperationIsRejectedWithoutCallingAdapter() {
        RecordingAdapter adapter = new RecordingAdapter();
        NetBirdWorkerController controller = new NetBirdWorkerController(adapter);

        NetBirdWorkerResult result = controller.execute("credential_input");

        assertFalse(result.isOk());
        assertEquals("unknown_operation", result.getCode());
        assertEquals(0, adapter.calls);
    }

    private static final class RecordingAdapter implements NetBirdWorkerAdapter {
        private int calls;

        @Override
        public NetBirdWorkerResult enable() {
            calls++;
            return NetBirdWorkerResult.success(
                    NetBirdWorkerContract.OP_ENABLE,
                    NetBirdWorkerContract.STATE_STARTING,
                    true,
                    false);
        }

        @Override
        public NetBirdWorkerResult disable() {
            calls++;
            return NetBirdWorkerResult.success(
                    NetBirdWorkerContract.OP_DISABLE,
                    NetBirdWorkerContract.STATE_DISABLED,
                    true,
                    false);
        }

        @Override
        public NetBirdWorkerResult status() {
            calls++;
            return NetBirdWorkerResult.success(
                    NetBirdWorkerContract.OP_STATUS,
                    NetBirdWorkerContract.STATE_CONNECTED,
                    true,
                    true);
        }
    }
}
