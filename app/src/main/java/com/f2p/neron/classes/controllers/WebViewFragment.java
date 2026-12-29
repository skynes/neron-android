package com.f2p.neron.classes.controllers;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.ContextMenu;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.core.content.res.ResourcesCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.f2p.neron.R;
import com.f2p.neron.classes.Components;
import com.f2p.neron.classes.CustomWebView;
import com.f2p.neron.classes.IconPowerMenuItem;
import com.f2p.neron.classes.managers.WebTransferManager;
import com.f2p.neron.classes.managers.WebViewManager;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.skydoves.powermenu.CustomPowerMenu;
import com.skydoves.powermenu.MenuAnimation;
import com.skydoves.powermenu.OnMenuItemClickListener;

import java.util.Timer;
import java.util.TimerTask;

public class WebViewFragment extends UniversalFragment {

    private View view;
    private CircularProgressIndicator progress;
    public CustomWebView webView;

    RelativeLayout root_view;

    ImageView nav_back;
    ImageView nav_close;
    ImageView nav_more;
    TextView nav_title;
    View nav_separator;

    public static WebViewFragment create(String url, boolean clean, boolean fullScreen, boolean transparent) {
        Bundle arguments = new Bundle();
        arguments.putString("url", url);
        arguments.putBoolean("clean", clean);
        arguments.putBoolean("fullScreen", fullScreen);
        arguments.putBoolean("transparent", transparent);
        WebViewFragment fragment = new WebViewFragment();
        fragment.setArguments(arguments);
        return fragment;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Bundle arguments = requireArguments();
        url = arguments.getString("url", "");
        isCleanView = arguments.getBoolean("clean");
        isFullScreen = arguments.getBoolean("fullScreen");
        needTransparent = arguments.getBoolean("transparent");
    }

    @SuppressLint({"ClickableViewAccessibility", "SetJavaScriptEnabled"})
    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        view = inflater.inflate(R.layout.fragment_webview, container, false);

        nav_back = view.findViewById(R.id.nav_back);
        nav_back.setOnClickListener(button -> navigation_controller.closeScreen(this));

        if (isCleanView) {
            view.findViewById(R.id.bar).setVisibility(View.GONE);
            nav_back.setVisibility(View.VISIBLE);
        }

        if (isFullScreen) {
            nav_back.setVisibility(View.GONE);
        }

        GradientDrawable gradientMainDrawable = (GradientDrawable) view.findViewById(R.id.main_view).getBackground();
        gradientMainDrawable.setCornerRadius(0f);
        root_view = view.findViewById(R.id.root_view);
        GradientDrawable gradientDrawable = (GradientDrawable) root_view.getBackground();
        gradientDrawable.setCornerRadius(0f);
        View topBar = view.findViewById(R.id.top_bar);
        View navBackLayout = view.findViewById(R.id.nav_back_layout);
        ViewCompat.setOnApplyWindowInsetsListener(root_view, (insetView, windowInsets) -> {
            int systemBars = WindowInsetsCompat.Type.systemBars();
            androidx.core.graphics.Insets bars = windowInsets.getInsets(systemBars);
            if (isCleanView) {
                navBackLayout.setPadding(0, bars.top, 0, 0);
            } else {
                topBar.setPadding(0, bars.top, 0, 0);
            }
            if (webView != null) {
                webView.setPadding(0, 0, 0, bars.bottom);
            }
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(root_view);

        if (needTransparent) {
            view.findViewById(R.id.main_view).setBackground(null);
            view.findViewById(R.id.main_view).setBackgroundColor(Color.TRANSPARENT);
            root_view.setBackground(null);
            root_view.setBackgroundColor(Color.TRANSPARENT);
        }
        nav_close = view.findViewById(R.id.nav_close);
        nav_close.setImageResource(R.drawable.arrow_left);
        nav_close.setOnClickListener(button -> navigation_controller.closeScreen(this));
        nav_more = view.findViewById(R.id.nav_more);
        nav_more.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                IconPowerMenuItem reloadItem = new IconPowerMenuItem(getString(R.string.webview_context_reload), R.drawable.arrow_clockwise);
                IconPowerMenuItem shareItem = new IconPowerMenuItem(getString(R.string.webview_context_sharee), R.drawable.square_and_arrow_up);
                IconPowerMenuItem globeItem = new IconPowerMenuItem(getString(R.string.webview_context_globe), R.drawable.globe);

                CustomPowerMenu powerMenu = new CustomPowerMenu.Builder<>(view.getContext(), new IconPowerMenuItem.IconMenuAdapter())
                        .setMenuRadius(25f)
                        .setMenuShadow(10f)
                        .setAutoDismiss(true)
                        .setDivider(new ColorDrawable(((getResources().getConfiguration().uiMode &
                                Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES) ? Color.parseColor("#1Affffff") : Color.parseColor("#1A000000"))) // sets a divider.
                        .setDividerHeight(1)
                        .setBackgroundColor(Color.TRANSPARENT)
                        .setWidth((int) (Components.getScreenWidth(requireActivity()) * 0.65))
                        .setAnimation(MenuAnimation.DROP_DOWN)
                        .setOnMenuItemClickListener(new OnMenuItemClickListener<IconPowerMenuItem>() {
                            @Override
                            public void onItemClick(int position, IconPowerMenuItem item) {
                                if (reloadItem.equals(item)) {
                                    if (webView == null) {
                                        return;
                                    }
                                    webView.reload();
                                }
                                else if (shareItem.equals(item)) {
                                    if (webView == null) {
                                        return;
                                    }
                                    if (webView.getUrl() == null) {
                                        return;
                                    }
                                    try {
                                        Intent shareIntent = new Intent(Intent.ACTION_SEND);
                                        shareIntent.setType("text/plain");
                                        shareIntent.putExtra(Intent.EXTRA_TEXT, webView.getUrl());
                                        startActivity(Intent.createChooser(shareIntent, getString(R.string.share_intent)));
                                    } catch (Exception ignored) {}
                                }
                                else if (globeItem.equals(item)) {
                                    if (webView == null) {
                                        return;
                                    }
                                    if (webView.getUrl() == null) {
                                        return;
                                    }

                                    try {
                                        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(webView.getUrl()));
                                        requireActivity().startActivity(intent);
                                    } catch (Exception ignored) {}
                                }
                            }
                        })
                        .build();

                powerMenu.addItem(reloadItem);
                powerMenu.addItem(shareItem);
                powerMenu.addItem(globeItem);


                powerMenu.showAsDropDown(nav_more);
            }
        });
        nav_title = view.findViewById(R.id.nav_title);
        nav_separator = view.findViewById(R.id.nav_separator);

        nav_title.setText(Uri.parse(url).getHost());

        webView = view.findViewById(R.id.webView);
        webView.init(new CustomWebView.OnWebViewListener() {
            @Override
            public void webViewDidFinish() {

            }

            @Override
            public void webViewDidChangeUrl(Uri uri) {
                nav_title.setText(uri.getHost());
            }

            @Override
            public void webViewDidClose() {
                navigation_controller.closeScreen(WebViewFragment.this);
            }

            @Override
            public void webViewDidError(String error) {

            }

            @Override
            public void webViewDidChangeThemeColor(Integer color) {
                colorDidChange(color);
            }

            @Override
            public void webViewOnProgress(Integer newProgress) {
                if (newProgress > 0) {
                    nav_more.setVisibility(View.INVISIBLE);
                    progress.setVisibility(View.VISIBLE);
                    progress.setProgress(newProgress, true);
                }
                if (newProgress == 0){
                    progress.setVisibility(View.GONE);
                    nav_more.setVisibility(View.VISIBLE);
                    progress.setProgress(0);
                } else if (newProgress == 100){
                    TimerTask timerTask = new TimerTask() {
                        @Override
                        public void run() {
                            new Handler((Looper.getMainLooper())).post(new Runnable() {
                                @Override
                                public void run() {
                                    progress.setVisibility(View.GONE);
                                    progress.setProgress(0);
                                    nav_more.setVisibility(View.VISIBLE);
                                }
                            });
                        }
                    };
                    new Timer(false).schedule(timerTask, 1000);
                }
            }

            @Override
            public void webViewDidChangeColor() {
                if (webView.browserClient.themeColor != Color.TRANSPARENT) {
                    colorDidChange(webView.browserClient.themeColor);
                } else {
                    colorDidChange(webView.browserClient.underPageBackgroundColor);
                }
            }

        }, (NavigationActivity) requireActivity());
        ViewCompat.requestApplyInsets(root_view);

        webView.setOnTouchListener((v, event) -> {
            touch_event = event;
            switch(event.getAction()){
                case MotionEvent.ACTION_DOWN:
                    if (webView.getScrollY() == 0) {
                        break;
                    }
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    break;
                case MotionEvent.ACTION_UP:
                    v.getParent().requestDisallowInterceptTouchEvent(false);
                    break;
                default:
                    break;
            }
            return false;
        });
        progress = view.findViewById(R.id.progress);

        int nightModeFlags = getResources().getConfiguration().uiMode &
                Configuration.UI_MODE_NIGHT_MASK;
        switch (nightModeFlags) {
            case Configuration.UI_MODE_NIGHT_YES:
                colorDidChange(Color.parseColor("#212121"));
                break;
            case Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_UNDEFINED:
                colorDidChange(Color.WHITE);
                break;
        }

        webView.loadUrl(url);

        return view;
    }

    MotionEvent touch_event;
    @Override
    public void onCreateContextMenu(ContextMenu menu, View v, ContextMenu.ContextMenuInfo menuInfo) {
        super.onCreateContextMenu(menu, v, menuInfo);
        WebViewManager.getInstance().showContextMenu(webView.getHitTestResult(), webView, touch_event, webView.getContext(), requireActivity());
    }

    @Override
    public boolean handleBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
            return true;
        }
        return false;
    }

    private void colorDidChange(Integer color)
    {
        this.color = color;
        int newColor = Components.isDark(color) ? Color.WHITE : Color.BLACK;

        if (!needTransparent) {
            GradientDrawable gradientDrawable = (GradientDrawable) root_view.getBackground();
            gradientDrawable.setColor(color);
        }

        nav_back.setColorFilter(newColor);
        nav_close.setColorFilter(newColor);
        nav_more.setColorFilter(newColor);
        nav_title.setTextColor(newColor);
        nav_separator.setBackgroundColor(newColor);
        progress.setIndicatorColor(newColor);
        webView.setVerticalScrollbarThumbDrawable(ResourcesCompat.getDrawable(getResources(),
                Components.isDark(color) ? R.drawable.scroll_thumb_white : R.drawable.scroll_thumb_black, null));

        WindowInsetsControllerCompat windowInsetController = WindowCompat.getInsetsController(navigation_controller.getWindow(), navigation_controller.getWindow().getDecorView());
        windowInsetController.setAppearanceLightStatusBars(!Components.isDark(color));
        windowInsetController.setAppearanceLightNavigationBars(!Components.isDark(color));
    }


    @Override
    public void onDestroy()
    {
        super.onDestroy();
        Window window = navigation_controller.getWindow();
        int nightModeFlags = getResources().getConfiguration().uiMode &
                Configuration.UI_MODE_NIGHT_MASK;
        switch (nightModeFlags) {
            case Configuration.UI_MODE_NIGHT_YES:
                color = Color.parseColor("#212121");
                colorDidChange(Color.parseColor("#212121"));
                break;
            case Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_UNDEFINED:
                color = Color.WHITE;
                colorDidChange(Color.WHITE);
                break;
        }
        try {
            if (webView != null)
            {
                webView.loadUrl("about:blank");
                webView.stopLoading();
                webView.destroy();
                webView = null;
            }
        }
        catch (Exception ignored) {

        }

        WindowInsetsControllerCompat windowInsetController = WindowCompat.getInsetsController(window, window.getDecorView());
        windowInsetController.setAppearanceLightStatusBars(!Components.isDark(Color.TRANSPARENT));
        windowInsetController.setAppearanceLightNavigationBars(!Components.isDark(Color.TRANSPARENT));
    }

    @Override
    public void active(Boolean status) {
        View decorView = navigation_controller.getWindow().getDecorView();
        if (status) {
            WindowInsetsControllerCompat windowInsetController = WindowCompat.getInsetsController(navigation_controller.getWindow(), navigation_controller.getWindow().getDecorView());
            windowInsetController.setAppearanceLightStatusBars(!Components.isDark(color));
            windowInsetController.setAppearanceLightNavigationBars(!Components.isDark(color));

            if (isCleanView) {
                decorView.setOnApplyWindowInsetsListener((v, insets) -> {
                    Insets imeInsets = insets.getInsets(WindowInsets.Type.ime());
                    v.setPadding(0,0,0,imeInsets.bottom);
                    return insets;
                });
                ViewCompat.requestApplyInsets(decorView);
            }
            WebTransferManager.getInstance().checkData();
        }
        else {
            if (isCleanView) {
                decorView.setOnApplyWindowInsetsListener(null);
                decorView.setPadding(
                        decorView.getPaddingLeft(),
                        decorView.getPaddingTop(),
                        decorView.getPaddingRight(),
                        0
                );
            }
        }
    }

    public Boolean isCleanView = false;
    public String url = "";
    public Boolean isFullScreen = false;
    public Boolean needTransparent = false;
    private Integer color = Color.parseColor("#212121");
}
