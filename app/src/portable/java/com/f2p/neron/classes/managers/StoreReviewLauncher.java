package com.f2p.neron.classes.managers;

import androidx.appcompat.app.AppCompatActivity;

import com.f2p.neron.App;
import com.google.android.gms.tasks.Task;
import com.google.android.play.core.review.ReviewInfo;
import com.google.android.play.core.review.ReviewManager;
import com.google.android.play.core.review.ReviewManagerFactory;

/** Google Play in-app review implementation for the portable flavor. */
public final class StoreReviewLauncher {

    private StoreReviewLauncher() {
    }

    public static void launch(AppCompatActivity activity) {
        ReviewManager manager = ReviewManagerFactory.create(App.getContext());
        Task<ReviewInfo> request = manager.requestReviewFlow();
        request.addOnCompleteListener(task -> {
            if (!task.isSuccessful()) {
                return;
            }
            ReviewInfo reviewInfo = task.getResult();
            manager.launchReviewFlow(activity, reviewInfo);
        });
    }
}
