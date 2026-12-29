package com.f2p.neron.classes.controllers;

import android.Manifest;
import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.Lifecycle;

import com.f2p.neron.R;
import com.f2p.neron.classes.Components;
import com.f2p.neron.classes.CustomWebView;
import com.f2p.neron.classes.managers.WebTransferManager;

public abstract class NavigationActivity extends AppCompatActivity {

    private static final int REQUEST_FILE_CHOOSER = 3001;
    private static final int REQUEST_FILE_CHOOSER_CAMERA_PERMISSION = 3002;
    private CustomWebView pendingFileChooserWebView;
    private Intent pendingFileChooserIntent;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Keep every screen edge-to-edge on Android 15+ and older releases.
        // Individual fragments apply system-bar insets to their own controls.
        EdgeToEdge.enable(this);
        setContentView(R.layout.navigation_view);
        OnBackPressedCallback onBackPressedCallback = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                UniversalFragment screen = currentScreen();
                if (screen != null && screen.handleBackPressed()) return;
                closeScreen(screen);
            }
        };
        getOnBackPressedDispatcher().addCallback(this, onBackPressedCallback);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_FILE_CHOOSER_CAMERA_PERMISSION) {
            boolean granted = grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            if (granted) {
                launchPendingFileChooser();
            } else {
                cancelPendingFileChooser();
            }
            return;
        }
        WebTransferManager.getInstance().onRequestPermissionsResult(requestCode, permissions, grantResults);
    }

    public void openFileChooser(CustomWebView webView, Intent intent, boolean requiresCameraPermission) {
        cancelPendingFileChooser();
        pendingFileChooserWebView = webView;
        pendingFileChooserIntent = intent;

        if (requiresCameraPermission
                && ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(
                    this,
                    new String[]{Manifest.permission.CAMERA},
                    REQUEST_FILE_CHOOSER_CAMERA_PERMISSION
            );
            return;
        }

        launchPendingFileChooser();
    }

    private void launchPendingFileChooser() {
        if (pendingFileChooserWebView == null || pendingFileChooserIntent == null) {
            return;
        }

        try {
            startActivityForResult(pendingFileChooserIntent, REQUEST_FILE_CHOOSER);
        } catch (Exception ignored) {
            cancelPendingFileChooser();
        }
    }

    public void cancelFileChooser(CustomWebView owner) {
        if (pendingFileChooserWebView == owner) cancelPendingFileChooser();
    }

    private void cancelPendingFileChooser() {
        CustomWebView webView = pendingFileChooserWebView;
        pendingFileChooserWebView = null;
        pendingFileChooserIntent = null;
        if (webView != null) {
            webView.onFileChooserResult(Activity.RESULT_CANCELED, null);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQUEST_FILE_CHOOSER) {
            CustomWebView webView = pendingFileChooserWebView;
            pendingFileChooserWebView = null;
            pendingFileChooserIntent = null;
            if (webView != null) {
                webView.onFileChooserResult(resultCode, data);
            }
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        View v = getCurrentFocus();

        if (v != null &&
                (ev.getAction() == MotionEvent.ACTION_UP || ev.getAction() == MotionEvent.ACTION_MOVE) &&
                v instanceof EditText &&
                !v.getClass().getName().startsWith("android.webkit.")) {
            int[] scrcoords = new int[2];
            v.getLocationOnScreen(scrcoords);
            float x = ev.getRawX() + v.getLeft() - scrcoords[0];
            float y = ev.getRawY() + v.getTop() - scrcoords[1];

            if (x < v.getLeft() || x > v.getRight() || y < v.getTop() || y > v.getBottom()){
                v.clearFocus();
                Components.hideKeyboard(this);
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus){
        super.onWindowFocusChanged(hasFocus);

        UniversalFragment screen = currentScreen();
        if (screen != null && screen.isResumed()) screen.active(hasFocus);
    }

    final UniversalFragment currentScreen() {
        return (UniversalFragment) getSupportFragmentManager().findFragmentById(R.id.navigator);
    }

    final void setRoot(UniversalFragment root) {
        getSupportFragmentManager().beginTransaction().setReorderingAllowed(true)
                .add(R.id.navigator, root, root instanceof WebViewFragment ? root.requireArguments().getString("url") : "root")
                .commitNow();
    }

    public final void push(UniversalFragment fragment, String id) {
        FragmentManager manager = getSupportFragmentManager();
        UniversalFragment current = currentScreen();
        if (manager.isStateSaved() || manager.isDestroyed() || current == null
                || id.equals(current.getTag())) return;
        manager.beginTransaction().setReorderingAllowed(true)
                .hide(current).setMaxLifecycle(current, Lifecycle.State.STARTED)
                .add(R.id.navigator, fragment, id).addToBackStack(null).commit();
        manager.executePendingTransactions();
    }

    final void closeScreen(UniversalFragment owner) {
        FragmentManager manager = getSupportFragmentManager();
        if (manager.isStateSaved() || manager.isDestroyed() || owner != currentScreen()) return;
        if (!manager.popBackStackImmediate()) {
            onFinish();
            if (allowFinish) finish();
        }
    }

    final void returnToRoot() {
        FragmentManager manager = getSupportFragmentManager();
        if (!manager.isStateSaved() && !manager.isDestroyed()) {
            manager.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
        }
    }

    public abstract void onFinish();

    public Boolean allowFinish = true;
}
