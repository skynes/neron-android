package com.f2p.neron.classes.controllers;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Insets;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Bundle;
import android.view.ContextMenu;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebResourceError;
import com.f2p.neron.BuildConfig;
import com.f2p.neron.classes.StartupRegion;
import java.util.ArrayList;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.f2p.neron.R;
import com.f2p.neron.classes.Components;
import com.f2p.neron.classes.Config;
import com.f2p.neron.classes.CustomWebView;
import com.f2p.neron.classes.managers.WebTransferManager;
import com.f2p.neron.classes.managers.WebViewManager;
import com.f2p.neron.classes.LoadingGlowView;


public class MainFragment extends UniversalFragment {

    public CustomWebView webView;
    private LoadingGlowView progress;

    private ImageView logo;
    private RelativeLayout reload_view;
    private ImageView reload_icon;
    private Button reload_button;
    private View view;

    Integer click_count = 0;
    private boolean cacheFallbackAttempted = false;
    private ArrayList<String> routes;
    private String opening;
    private int generation;
    private WebView mirror;
    private final Runnable routeTimeout = () -> {
        if (opening == null) return;
        if (mirror == null) webView.stopLoading();
        advanceRoute();
    };
    @SuppressLint({"ClickableViewAccessibility", "SetJavaScriptEnabled"})
    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        view = inflater.inflate(R.layout.fragment_main, container, false);
        default_color = Color.parseColor("#18151B");
        logo = view.findViewById(R.id.logo);
        progress = view.findViewById(R.id.progress);
        reload_view = view.findViewById(R.id.reload_view);
        reload_icon = view.findViewById(R.id.reload_icon);
        reload_icon.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                click_count += 1;
                if (click_count == 3) {
                    click_count = 0;
                    new AlertDialog.Builder(view.getContext())
                            .setMessage((String) view.getTag())
                            .setCancelable(false)
                            .setPositiveButton(android.R.string.ok, null)
                            .show();
                }
            }
        });
        reload_button = view.findViewById(R.id.reload_button);
        reload_button.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                logo.setVisibility(View.VISIBLE);
                reload_view.setVisibility(View.GONE);
                StartupRegion.prepare(success -> {
                    if (webView == null || !isAdded()) return;
                    if (success) startRoutes();
                    else showReloadView("No available mirror");
                });
            }
        });

        webView = view.findViewById(R.id.webView);
        webView.init(new CustomWebView.OnWebViewListener() {
            @Override
            public void webViewDidFinish() {
                if (mirror != null) return;
                checkRoute(webView, generation);
                logo.setVisibility(View.GONE);
            }

            @Override public void chatCommitted() {
                if (mirror == null) responseStarted();
            }

            @Override public boolean retryChatRoute() {
                if (mirror != null) return true;
                if (opening == null) return false;
                advanceRoute();
                return true;
            }

            @Override
            public void webViewDidChangeUrl(Uri uri) {

            }

            @Override
            public void webViewDidClose() {

            }

            @Override
            public void webViewDidError(String error) {
                if (mirror != null) return;
                finishRoute();
                logo.setVisibility(View.GONE);
                colorDidChange(default_color);
                if (!BuildConfig.NERON_AUTO_REGION && !cacheFallbackAttempted) {
                    cacheFallbackAttempted = true;
                    webView.getSettings().setCacheMode(android.webkit.WebSettings.LOAD_CACHE_ELSE_NETWORK);
                    webView.loadUrl(actual_url);
                    return;
                }
                showReloadView(error);
            }

            @Override
            public void webViewDidChangeThemeColor(Integer color) {
                colorDidChange(color);
            }

            @Override
            public void webViewOnProgress(Integer newProgress) {
                progress.setProgress(newProgress);
            }

            @Override
            public void webViewDidChangeColor() {
                logo.setVisibility(View.GONE);
                if (webView.browserClient.themeColor != Color.TRANSPARENT) {
                    colorDidChange(webView.browserClient.themeColor);
                }
                else {
                    colorDidChange(webView.browserClient.underPageBackgroundColor);
                }
            }

        }, navigation_controller);
        webView.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View view, MotionEvent event) {
                touch_event = event;
                return false;
            }
        });
        registerForContextMenu(webView);
        webView.enableChat();
        startRoutes();

        return view;
    }

    private void startRoutes() {
        routes = StartupRegion.chatRoutes();
        if (!BuildConfig.NERON_AUTO_REGION) {
            webView.setVisibility(View.VISIBLE);
            loadActualUrl();
        } else advanceRoute();
    }

    private void responseStarted() {
        if (opening == null) return;
        view.removeCallbacks(routeTimeout);
        view.postDelayed(routeTimeout, 45000);
    }

    private void checkRoute(WebView browser, int attempt) {
        if (opening == null || attempt != generation) return;
        browser.evaluateJavascript("document.documentElement.dataset.neronRoute || 'legacy'", state -> {
            if (opening == null || attempt != generation) return;
            if ("\"pending\"".equals(state)) view.postDelayed(() -> checkRoute(browser, attempt), 250);
            else if ("\"unavailable\"".equals(state)) advanceRoute();
            else finishRoute();
        });
    }

    private void finishRoute() {
        generation++;
        opening = null;
        view.removeCallbacks(routeTimeout);
    }

    private void closeMirror() {
        if (mirror == null) return;
        WebView old = mirror;
        mirror = null;
        ((ViewGroup) view).removeView(old);
        old.destroy();
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void advanceRoute() {
        if (opening != null) StartupRegion.unavailable(opening);
        finishRoute();
        closeMirror();
        if (routes.isEmpty()) { showReloadView("No available mirror"); return; }
        opening = routes.remove(0);
        view.postDelayed(routeTimeout, 10000);
        String origin = "https://" + opening;
        if (Config.origin().equals(origin)) {
            webView.setVisibility(View.VISIBLE);
            loadActualUrl();
            return;
        }
        webView.setVisibility(View.GONE);
        mirror = new WebView(requireContext());
        mirror.getSettings().setAllowFileAccess(false);
        mirror.getSettings().setAllowContentAccess(false);
        mirror.getSettings().setJavaScriptEnabled(true);
        mirror.getSettings().setDomStorageEnabled(true);
        mirror.setWebViewClient(new WebViewClient() {
            private boolean allowed(Uri uri) {
                return "https".equals(uri.getScheme()) && origin.equals("https://" + uri.getEncodedAuthority());
            }
            @Override public boolean shouldOverrideUrlLoading(WebView browser, WebResourceRequest request) {
                return request.isForMainFrame() && !allowed(request.getUrl());
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView browser, WebResourceRequest request) {
                if (!request.isForMainFrame() || allowed(request.getUrl())) return null;
                return new WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", null, new java.io.ByteArrayInputStream(new byte[0]));
            }
            @Override public void onPageCommitVisible(WebView browser, String url) {
                if (browser == mirror) responseStarted();
            }
            @Override public void onPageFinished(WebView browser, String url) {
                if (browser != mirror || !allowed(Uri.parse(url))) return;
                checkRoute(browser, generation);
                logo.setVisibility(View.GONE);
            }
            private void failed(WebView browser, WebResourceRequest request, boolean retry) {
                if (browser != mirror || !request.isForMainFrame()) return;
                if (opening != null && retry && "GET".equals(request.getMethod())) advanceRoute();
                else showReloadView("Mirror unavailable");
            }
            @Override public void onReceivedError(WebView browser, WebResourceRequest request, WebResourceError error) {
                int code = error.getErrorCode();
                failed(browser, request, code == ERROR_HOST_LOOKUP || code == ERROR_CONNECT || code == ERROR_TIMEOUT || code == ERROR_IO);
            }
            @Override public void onReceivedHttpError(WebView browser, WebResourceRequest request, WebResourceResponse response) {
                int status = response.getStatusCode();
                failed(browser, request, status == 502 || status == 503 || status == 504);
            }
        });
        ((ViewGroup) view).addView(mirror, 1, new RelativeLayout.LayoutParams(-1, -1));
        mirror.loadUrl(origin + "/?app=1#webview");
    }

    void showReloadView(String error) {
        finishRoute();
        closeMirror();
        logo.setVisibility(View.GONE);
        click_count = 0;
        reload_icon.setTag(error);
        view.findViewById(R.id.main_view).setBackgroundColor(default_color);
        ((android.widget.TextView) view.findViewById(R.id.error_message))
                .setText(R.string.network_error_message);
        webView.setVisibility(View.GONE);
        reload_view.setVisibility(View.VISIBLE);
        reload_view.bringToFront();
    }

    MotionEvent touch_event;
    @Override
    public void onCreateContextMenu(ContextMenu menu, View v, ContextMenu.ContextMenuInfo menuInfo) {
        super.onCreateContextMenu(menu, v, menuInfo);
        WebViewManager.getInstance().showContextMenu(webView.getHitTestResult(), webView, touch_event, webView.getContext(), navigation_controller);
    }

    public void colorDidChange(Integer color)
    {
        view.findViewById(R.id.main_view).setBackgroundColor(color);
        int newColor = Components.isDark(color) ? Color.WHITE : Color.BLACK;
        webView.setVerticalScrollbarThumbDrawable(ResourcesCompat.getDrawable(getResources(),
                Components.isDark(color) ? R.drawable.scroll_thumb_white : R.drawable.scroll_thumb_black, null));
        WindowInsetsControllerCompat windowInsetController = WindowCompat.getInsetsController(navigation_controller.getWindow(), navigation_controller.getWindow().getDecorView());
        windowInsetController.setAppearanceLightStatusBars(!Components.isDark(color));
        windowInsetController.setAppearanceLightNavigationBars(!Components.isDark(color));
    }

    private void loadActualUrl() {
        if (webView == null) {
            return;
        }

        boolean online = hasValidatedNetwork();
        cacheFallbackAttempted = !online;
        webView.getSettings().setCacheMode(online
                ? android.webkit.WebSettings.LOAD_DEFAULT
                : android.webkit.WebSettings.LOAD_CACHE_ELSE_NETWORK);
        webView.loadUrl(actual_url);
    }

    private boolean hasValidatedNetwork() {
        ConnectivityManager connectivityManager = (ConnectivityManager)
                requireContext().getSystemService(Context.CONNECTIVITY_SERVICE);
        if (connectivityManager == null) {
            return true;
        }

        Network network = connectivityManager.getActiveNetwork();
        if (network == null) {
            return false;
        }

        NetworkCapabilities capabilities = connectivityManager.getNetworkCapabilities(network);
        return capabilities != null
                && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }

    @Override
    public boolean handleBackPressed() {
        if (mirror != null) {
            if (!mirror.canGoBack()) return false;
            mirror.goBack();
            return true;
        }
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
            return true;
        }
        return false;
    }

    @Override
    public void onDestroy()
    {
        if (view != null) finishRoute();
        closeMirror();
        super.onDestroy();
        if (webView != null)
        {
            WebTransferManager.getInstance().detach(this);
            webView.destroy();
            webView = null;
        }
    }

    @Override
    public void active(Boolean status) {
        View decorView = navigation_controller.getWindow().getDecorView();
        if (status) {
            decorView.setOnApplyWindowInsetsListener((v, insets) -> {
                Insets imeInsets = insets.getInsets(WindowInsets.Type.ime());
                v.setPadding(0,0,0,imeInsets.bottom);
                return insets;
            });
            ViewCompat.requestApplyInsets(decorView);
            WebTransferManager.getInstance().checkData();
        }
        else {
            decorView.setOnApplyWindowInsetsListener(null);
            decorView.setPadding(
                    decorView.getPaddingLeft(),
                    decorView.getPaddingTop(),
                    decorView.getPaddingRight(),
                    0
            );
        }
    }

    Integer default_color;
    public final String actual_url = Config.defaultUrl();
}
