package com.f2p.neron.classes.netbird;

import android.content.Context;
import android.provider.Settings;

import com.f2p.neron.App;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = App.class)
public class EnrollmentIdentityTest {
    @Test public void newInstallKeepsItsOwnIdentityAfterEnrollment() {
        Context context = RuntimeEnvironment.getApplication();
        Settings.Secure.putString(context.getContentResolver(), Settings.Secure.ANDROID_ID, "legacy-id");
        NetBirdWorkerSecrets secrets = new NetBirdWorkerSecrets(context);
        String generated = NeronDeviceControlClient.deviceId(context, secrets);
        assertTrue(generated.matches("[0-9a-f]{32}"));
        markEnrolled(context);
        assertEquals(generated, NeronDeviceControlClient.deviceId(context, secrets));
    }

    @Test public void existingEnrollmentRetainsItsLegacyIdentity() {
        Context context = RuntimeEnvironment.getApplication();
        Settings.Secure.putString(context.getContentResolver(), Settings.Secure.ANDROID_ID, "legacy-id");
        markEnrolled(context);
        assertEquals("legacy-id", NeronDeviceControlClient.deviceId(context, new NetBirdWorkerSecrets(context)));
    }

    private static void markEnrolled(Context context) {
        context.getSharedPreferences("neron_netbird_worker_secrets", Context.MODE_PRIVATE)
                .edit().putString("device_token", "test-marker").apply();
    }
}
