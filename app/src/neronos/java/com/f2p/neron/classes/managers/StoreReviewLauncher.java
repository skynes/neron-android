package com.f2p.neron.classes.managers;

import androidx.appcompat.app.AppCompatActivity;

/** NeronOS has no Google Play review dependency in its AOSP/Local variant. */
public final class StoreReviewLauncher {

    private StoreReviewLauncher() {
    }

    public static void launch(AppCompatActivity activity) {
        // Deliberately a no-op. The web client can use the capability response
        // to hide the Play-only review action on this distribution.
    }
}
