package com.f2p.neron.classes.controllers;

import android.os.Bundle;

import com.f2p.neron.R;

public class ActivityWebViewFull extends NavigationActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(R.style.TransparentTheme);
        super.onCreate(savedInstanceState);

        Bundle bundle = getIntent().getExtras();
        if (bundle != null) {
            url = bundle.getString("url", "");
            needTransparent = bundle.getBoolean("needTransparent", false);
        }
        if (currentScreen() == null) {
            setRoot(WebViewFragment.create(url, true, true, needTransparent));
        }
    }

    @Override
    public void onFinish() {

    }

    public String url = "";
    public Boolean needTransparent = false;
}
