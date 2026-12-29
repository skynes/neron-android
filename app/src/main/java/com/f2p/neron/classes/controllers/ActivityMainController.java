package com.f2p.neron.classes.controllers;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

import androidx.core.splashscreen.SplashScreen;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;

import com.f2p.neron.BuildConfig;
import com.f2p.neron.R;
import com.f2p.neron.classes.StartupRegion;
import com.f2p.neron.classes.managers.WebTransferManager;
import com.f2p.neron.classes.managers.NotificationsManager;

public class ActivityMainController extends NavigationActivity {

    private static final String TAG = "ActivityMainController";
    private boolean starting = true;
    private boolean ready;
    private boolean attached;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SplashScreen.installSplashScreen(this).setKeepOnScreenCondition(() -> starting);
        setTheme(R.style.AppTheme);
        boolean needsDiscovery = BuildConfig.NERON_AUTO_REGION && StartupRegion.chatRoutes().isEmpty();
        super.onCreate(needsDiscovery ? null : savedInstanceState);

        if (getSupportFragmentManager().findFragmentByTag("root") instanceof MainFragment restored) {
            WebTransferManager.getInstance().set(restored);
            attached = true;
            starting = false;
            return;
        }
        prepareRegion();
    }

    private void prepareRegion() {
        StartupRegion.prepare(success -> {
            if (isFinishing() || isDestroyed()) return;
            starting = false;
            if (!success) {
                new androidx.appcompat.app.AlertDialog.Builder(this)
                        .setMessage(R.string.network_error_message)
                        .setPositiveButton(R.string.repeat, (dialog, which) -> prepareRegion())
                        .setNegativeButton(android.R.string.cancel, (dialog, which) -> finish())
                        .setOnCancelListener(dialog -> finish()).show();
                return;
            }
            ready = true;
            if (!getSupportFragmentManager().isStateSaved()) showChat();
        });
    }

    @Override protected void onPostResume() {
        super.onPostResume();
        if (ready) showChat();
    }

    private void showChat() {
        ready = false;
        MainFragment mainFragment = new MainFragment();
        WebTransferManager.getInstance().set(mainFragment);
        attached = true;
        // After set(): queued events must reach this screen's WebView, not
        // the one of a previous instance.
        handleIntent(getIntent());
        NotificationsManager.create_channels();
        setRoot(mainFragment);
    }

    // Screens: this activity is the only main screen (singleTask) and its
    // MainFragment WebView is the app. Pushed WebViews, bottom sheets and the
    // full-screen WebView activity sit on top of it. A push tap, shortcut or
    // App Link while the app runs comes here (singleTask already finished any
    // activity above), closes what covers the main WebView and hands the event
    // to it: the page routes itself, nothing reloads.
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (!attached) return;
        if (hasRoute(intent)) {
            showMainScreen();
        }
        handleIntent(intent);
    }

    private static boolean hasRoute(Intent intent) {
        Bundle bundle = intent == null ? null : intent.getExtras();
        return intent != null && (intent.getData() != null
                || (bundle != null && (bundle.get("action") != null || bundle.get("shortcut") != null)));
    }

    private void showMainScreen() {
        for (Fragment fragment : getSupportFragmentManager().getFragments()) {
            if (fragment instanceof DialogFragment) {
                ((DialogFragment) fragment).dismissAllowingStateLoss();
            }
        }
        returnToRoot();
    }

    private void handleIntent(Intent intent) {
        if (intent == null) {
            return;
        }
        Uri data = intent.getData();
        Bundle bundle = intent.getExtras();

        if (bundle != null) {
            if (bundle.size() > 0) {
                try
                {
                    if (bundle.get("action") != null) {
                        String action = (String) bundle.get("action");
                        Log.d(TAG, "Push click received: action=" + action);
                        WebTransferManager.getInstance().openNotificationRoute(action);
                    }

                    if (bundle.get("shortcut") != null) {
                        String shortcut = (String) bundle.get("shortcut");
                        WebTransferManager.getInstance().handle(shortcut, "shortcut", null);
                    }

                }
                catch (Exception ignored) {
                }
            }
        }
        if (data != null) {
            WebTransferManager.getInstance().handle(data.toString(), "deeplink", null);
        }
    }

    @Override
    public void onFinish() {

    }
}
