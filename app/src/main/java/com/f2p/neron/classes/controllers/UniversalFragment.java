package com.f2p.neron.classes.controllers;

import android.content.Context;

import androidx.fragment.app.Fragment;

public abstract class UniversalFragment extends Fragment {

    public NavigationActivity navigation_controller;

    @Override
    public void onAttach(Context context) {
        super.onAttach(context);
        navigation_controller = (NavigationActivity) requireActivity();
    }

    @Override
    public void onResume() {
        super.onResume();
        active(true);
    }

    @Override
    public void onPause() {
        active(false);
        super.onPause();
    }

    public abstract void active(Boolean status);

    /**
     * Gives the currently visible fragment a chance to consume the system back gesture.
     * This is needed for WebView history on Android 16+, where KEYCODE_BACK is no
     * longer dispatched to a focused WebView for apps targeting API 36.
     */
    public boolean handleBackPressed() {
        return false;
    }
}
