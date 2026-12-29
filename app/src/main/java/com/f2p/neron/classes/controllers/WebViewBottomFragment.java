package com.f2p.neron.classes.controllers;

import static android.content.Intent.FLAG_ACTIVITY_REQUIRE_DEFAULT;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.view.ContextMenu;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.fragment.app.Fragment;

import com.f2p.neron.R;
import com.f2p.neron.classes.Components;
import com.f2p.neron.classes.CustomWebView;
import com.f2p.neron.classes.IconPowerMenuItem;
import com.f2p.neron.classes.managers.WebTransferManager;
import com.f2p.neron.classes.managers.WebViewManager;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.skydoves.powermenu.CustomPowerMenu;
import com.skydoves.powermenu.MenuAnimation;
import com.skydoves.powermenu.OnMenuItemClickListener;

import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.List;
import java.util.Timer;
import java.util.TimerTask;

public class WebViewBottomFragment extends BottomSheetDialogFragment {
    public static WebViewBottomFragment newInstance(String url, boolean clean) {
        Bundle arguments = new Bundle();
        arguments.putString("url", url);
        arguments.putBoolean("clean", clean);
        WebViewBottomFragment fragment = new WebViewBottomFragment();
        fragment.setArguments(arguments);
        return fragment;
    }

    private View view;
    private BottomSheetBehavior<View> behavior;
    private CircularProgressIndicator progress;
    public CustomWebView webView;

    RelativeLayout root_view;
    ImageView nav_close;
    ImageView nav_more;
    TextView nav_title;
    View nav_separator;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setStyle(BottomSheetDialogFragment.STYLE_NORMAL, R.style.CustomBottomSheetDialogTheme);
    }
    @SuppressLint({"SetJavaScriptEnabled", "RestrictedApi", "ClickableViewAccessibility"})
    @Override
    public void setupDialog(Dialog dialog, int style) {
        String url = requireArguments().getString("url");
        dialog.setContentView(R.layout.fragment_webview);
        view = dialog.findViewById(R.id.main_view);
        if (dialog.getWindow() != null) {
            WindowCompat.setDecorFitsSystemWindows(dialog.getWindow(), false);
        }
        View dialogDecorView = dialog.getWindow().getDecorView();
        dialogDecorView.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets imeInsets = insets.getInsets(WindowInsets.Type.ime());
            v.setPadding(0,0,0,imeInsets.bottom);
            return insets;
        });
        ViewCompat.requestApplyInsets(dialogDecorView);

        if (requireArguments().getBoolean("clean")) {
            view.findViewById(R.id.space).setVisibility(View.VISIBLE);
            view.findViewById(R.id.bar).setVisibility(View.GONE);
        }

        root_view = view.findViewById(R.id.root_view);

        nav_close = view.findViewById(R.id.nav_close);
        nav_close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                dismiss();
            }
        });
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
                dismiss();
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

        behavior = BottomSheetBehavior.from((View) view.getParent());
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        webView.loadUrl(url);

        checkVisible();
    }

    MotionEvent touch_event;
    @Override
    public void onCreateContextMenu(ContextMenu menu, View v, ContextMenu.ContextMenuInfo menuInfo) {
        super.onCreateContextMenu(menu, v, menuInfo);
        WebViewManager.getInstance().showContextMenu(webView.getHitTestResult(), webView, touch_event, webView.getContext(), requireActivity());
    }

    boolean isVisible = true;
    private void checkVisible() {
        if (webView == null) {
            return;
        }
        TimerTask timerTask = new TimerTask() {
            @Override
            public void run() {
                new Handler((Looper.getMainLooper())).post(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            List<Fragment> fragments = requireActivity().getSupportFragmentManager().getFragments();
                            if (fragments.size() > 0 && fragments.get(fragments.size() - 1) == WebViewBottomFragment.this ){
                                if (!isVisible) {
                                    onResume();
                                }
                                isVisible = true;
                            }
                            else {
                                isVisible = false;
                            }
                        }
                        catch (Exception ignored) {}
                        checkVisible();
                    }
                });
            }
        };
        new Timer(false).schedule(timerTask, 500);
    }

    private void colorDidChange(Integer color)
    {
        this.color = color;
        int newColor = Components.isDark(color) ? Color.WHITE : Color.BLACK;
        GradientDrawable gradientDrawable = (GradientDrawable) root_view.getBackground();
        gradientDrawable.setColor(color);
        nav_close.setColorFilter(newColor);
        nav_more.setColorFilter(newColor);
        nav_title.setTextColor(newColor);
        nav_separator.setBackgroundColor(newColor);
        progress.setIndicatorColor(newColor);
        webView.setVerticalScrollbarThumbDrawable(ResourcesCompat.getDrawable(getResources(),
                Components.isDark(color) ? R.drawable.scroll_thumb_white : R.drawable.scroll_thumb_black, null));
        WindowInsetsControllerCompat windowInsetController = WindowCompat.getInsetsController(requireActivity().getWindow(), requireActivity().getWindow().getDecorView());
        windowInsetController.setAppearanceLightNavigationBars(!Components.isDark(color));
    }

    @Override
    public void onResume() {
        super.onResume();
        WebTransferManager.getInstance().checkData();
        if (getDialog() != null && getDialog().getWindow() != null) {
            View dialogDecorView = getDialog().getWindow().getDecorView();
            ViewCompat.requestApplyInsets(dialogDecorView);
        }
        WindowInsetsControllerCompat windowInsetController = WindowCompat.getInsetsController(requireActivity().getWindow(), requireActivity().getWindow().getDecorView());
        windowInsetController.setAppearanceLightNavigationBars(!Components.isDark(color));
        getDialog().getWindow().clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
    }

    @Override
    public void onPause() {
        if (getDialog() != null && getDialog().getWindow() != null) {
            View dialogDecorView = getDialog().getWindow().getDecorView();
            dialogDecorView.setPadding(
                    dialogDecorView.getPaddingLeft(),
                    dialogDecorView.getPaddingTop(),
                    dialogDecorView.getPaddingRight(),
                    0
            );
        }
        super.onPause();
    }


    @Override
    public void onDismiss(@NotNull final DialogInterface dialog) {
        super.onDismiss(dialog);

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

        WindowInsetsControllerCompat windowInsetController = WindowCompat.getInsetsController(requireActivity().getWindow(), requireActivity().getWindow().getDecorView());
        windowInsetController.setAppearanceLightNavigationBars(!Components.isDark(color));
        getDialog().getWindow().addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
    }
    private Integer color = Color.parseColor("#212121");
}
