package com.f2p.neron.classes.capabilities;

import android.content.Context;

/** Selects the safest adapter available on the current device. */
public final class NeronCapabilityRegistry {

    private NeronCapabilityRegistry() {
    }

    public static NeronCapabilityAdapter get(Context context) {
        Context applicationContext = context.getApplicationContext();
        if (NeronOSCapabilityAdapter.isAvailable(applicationContext)) {
            return new NeronOSCapabilityAdapter(applicationContext);
        }
        return new StockAndroidCapabilityAdapter(applicationContext);
    }
}
