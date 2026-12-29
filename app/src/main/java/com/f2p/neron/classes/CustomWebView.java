package com.f2p.neron.classes;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Message;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.View;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.f2p.neron.classes.controllers.NavigationActivity;
import com.f2p.neron.classes.managers.WebTransferManager;

import java.io.ByteArrayInputStream;
import java.util.Locale;


public class CustomWebView extends WebView {

    public interface OnWebViewListener{
        void webViewDidFinish();
        void webViewDidChangeUrl(Uri uri);
        void webViewDidClose();
        void webViewDidError(String error);
        default boolean retryChatRoute() { return false; }
        default void chatCommitted() {}
        void webViewDidChangeThemeColor(Integer color);
        void webViewOnProgress(Integer newProgress);
        void webViewDidChangeColor();
    }

    public CustomWebView(@NonNull Context context) {
        super(context);
    }

    public CustomWebView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public CustomWebView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public CustomWebView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
    }

    public OnWebViewListener listener;
    NavigationActivity controller;

    public CustomBrowserClient browserClient;

    public boolean isLoading = false;
    private Insets systemInsets = Insets.NONE;
    private float density = 1f;
    private boolean webPageReady = false;
    private ChatBridge chat;

    @SuppressLint("SetJavaScriptEnabled")
    public void init(OnWebViewListener listener, NavigationActivity controller) {
        this.listener = listener;
        this.controller = controller;

        getSettings().setJavaScriptEnabled(true);
        getSettings().setDatabaseEnabled(true);
        getSettings().setDomStorageEnabled(true);
        getSettings().setAllowFileAccess(false);
        getSettings().setAllowContentAccess(false);
        getSettings().setSupportMultipleWindows(true);
        getSettings().setCacheMode(WebSettings.LOAD_DEFAULT);
        getSettings().setJavaScriptCanOpenWindowsAutomatically(false);
        getSettings().setMediaPlaybackRequiresUserGesture(false);
        if (Config.GetValue("user_agent").isEmpty()) {
            getSettings().setUserAgentString(getSettings().getUserAgentString().replaceFirst("Linux;.*?wv","Linux; Android 10; K"));
        }
        else {
            getSettings().setUserAgentString(Config.GetValue("user_agent"));
        }
        setLayerType(View.LAYER_TYPE_HARDWARE, null);
        density = getResources().getDisplayMetrics().density;
        if (density <= 0f) {
            density = 1f;
        }
        ViewCompat.setOnApplyWindowInsetsListener(this, (view, windowInsets) -> {
            updateSystemInsets(windowInsets);
            return windowInsets;
        });
        post(() -> {
            ViewCompat.requestApplyInsets(this);
            refreshSystemInsetsFromWindow();
        });
        browserClient = new CustomBrowserClient();
        browserClient.init(this);
        browserClient.listener = new WebViewClientCustom.OnWebViewClientListener() {

            @Override
            public void onThemeColorChange() {
                if (CustomWebView.this.listener != null) {
                    CustomWebView.this.listener.webViewDidChangeColor();
                }
            }

            @Override
            public void onUnderPageBackgroundColorChange() {
                if (CustomWebView.this.listener != null) {
                    CustomWebView.this.listener.webViewDidChangeColor();
                }
            }
        };
        setWebViewClient(browserClient);
        setWebChromeClient(new CustomChromeClient());
        setOverScrollMode(View.OVER_SCROLL_NEVER);
        setOnKeyListener(new View.OnKeyListener() {
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if ((keyCode == KeyEvent.KEYCODE_BACK) && canGoBack()) {
                    goBack();
                    return true;
                }
                return false;
            }
        });
        setBackgroundColor(Color.TRANSPARENT);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        ViewCompat.requestApplyInsets(this);
        post(this::refreshSystemInsetsFromWindow);
    }

    private void refreshSystemInsetsFromWindow() {
        WindowInsetsCompat rootInsets = ViewCompat.getRootWindowInsets(this);
        if (rootInsets != null) {
            updateSystemInsets(rootInsets);
        }
    }

    private void updateSystemInsets(WindowInsetsCompat windowInsets) {
        int systemBarTypes = WindowInsetsCompat.Type.statusBars()
                | WindowInsetsCompat.Type.navigationBars()
                | WindowInsetsCompat.Type.displayCutout();
        Insets barInsets = windowInsets.getInsetsIgnoringVisibility(systemBarTypes);
        Insets gestureInsets = windowInsets.getInsetsIgnoringVisibility(
                WindowInsetsCompat.Type.mandatorySystemGestures()
        );
        Insets newInsets = Insets.of(
                Math.max(barInsets.left, gestureInsets.left),
                Math.max(barInsets.top, gestureInsets.top),
                Math.max(barInsets.right, gestureInsets.right),
                Math.max(barInsets.bottom, gestureInsets.bottom)
        );
        if (systemInsets.left == newInsets.left
                && systemInsets.top == newInsets.top
                && systemInsets.right == newInsets.right
                && systemInsets.bottom == newInsets.bottom) {
            return;
        }
        systemInsets = newInsets;
        dispatchSystemInsetsToWeb();
    }

    /** Secondary and popup WebViews never receive the chat channel. */
    public void enableChat() {
        if (chat == null) chat = ChatBridge.install(this);
    }

    public boolean chatActive() {
        return chat != null && chat.active();
    }

    public boolean sendChatEvent(String payload) {
        return chat != null && chat.post(payload);
    }

    private void clearPage() {
        webPageReady = false;
        if (chat != null) chat.reset();
        WebTransferManager.getInstance().cancelFor(this);
        if (filePath != null) {
            controller.cancelFileChooser(this);
            onFileChooserResult(android.app.Activity.RESULT_CANCELED, null);
        }
    }

    @Override
    public void destroy() {
        clearPage();
        chat = null;
        super.destroy();
    }

    public void onWebPageFinished() {
        webPageReady = true;
        dispatchSystemInsetsToWeb();
    }

    private void dispatchSystemInsetsToWeb() {
        if (!webPageReady) {
            return;
        }

        float top = toCssPixels(systemInsets.top);
        float right = toCssPixels(systemInsets.right);
        float bottom = toCssPixels(systemInsets.bottom);
        float left = toCssPixels(systemInsets.left);
        String values = String.format(Locale.US,
                "{\"top\":%.2f,\"right\":%.2f,\"bottom\":%.2f,\"left\":%.2f,"
                        + "\"topPx\":%d,\"rightPx\":%d,\"bottomPx\":%d,\"leftPx\":%d,"
                        + "\"density\":%.2f}",
                top, right, bottom, left,
                systemInsets.top, systemInsets.right, systemInsets.bottom, systemInsets.left,
                density);
        String script = String.format(Locale.US, """
                (function(insets) {
                    var root = document.documentElement;
                    if (!root) return;
                    var aliases = {
                        top: [
                            '--neron-safe-area-top',
                            '--neron-safe-area-inset-top',
                            '--safe-area-inset-top',
                            '--neron-system-inset-top',
                            '--safe-top',
                            '--neron-status-bar-height'
                        ],
                        right: [
                            '--neron-safe-area-right',
                            '--neron-safe-area-inset-right',
                            '--safe-area-inset-right',
                            '--neron-system-inset-right',
                            '--safe-right'
                        ],
                        bottom: [
                            '--neron-safe-area-bottom',
                            '--neron-safe-area-inset-bottom',
                            '--safe-area-inset-bottom',
                            '--neron-system-inset-bottom',
                            '--safe-bottom',
                            '--neron-navigation-bar-height'
                        ],
                        left: [
                            '--neron-safe-area-left',
                            '--neron-safe-area-inset-left',
                            '--safe-area-inset-left',
                            '--neron-system-inset-left',
                            '--safe-left'
                        ]
                    };
                    ['top', 'right', 'bottom', 'left'].forEach(function(side) {
                        var value = insets[side] + 'px';
                        aliases[side].forEach(function(name) {
                            root.style.setProperty(name, value, 'important');
                        });
                    });
                    window.NeronSystemInsets = insets;
                    window.dispatchEvent(new CustomEvent('neronSystemInsetsChange', { detail: insets }));
                    document.dispatchEvent(new CustomEvent('neronSystemInsetsChange', { detail: insets }));
                })(%s);
                """.trim(), values);
        evaluateJavascript(script, null);
    }

    private float toCssPixels(int pixels) {
        return Math.round((pixels / density) * 100f) / 100f;
    }

    public void onFileChooserResult(int resultCode, Intent data) {
        ValueCallback<Uri[]> callback = filePath;
        filePath = null;
        if (callback == null) return;
        Uri[] files = chatActive() ? WebChromeClient.FileChooserParams.parseResult(resultCode, data) : null;
        if (files != null) {
            for (Uri file : files) {
                if (!isChosenDocument(file)) {
                    files = null;
                    break;
                }
            }
        }
        callback.onReceiveValue(files);
    }

    private boolean isChosenDocument(Uri uri) {
        if (uri == null || !"content".equals(uri.getScheme()) || uri.getAuthority() == null) return false;
        Context context = getContext();
        ProviderInfo provider = context.getPackageManager().resolveContentProvider(uri.getAuthority(), 0);
        return provider != null && !context.getPackageName().equals(provider.packageName)
                && context.checkUriPermission(uri, android.os.Process.myPid(), android.os.Process.myUid(),
                Intent.FLAG_GRANT_READ_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED;
    }

    private void openExternal(String url) {
        // Ordinary clicked HTTP(S) links work even when the WebView lacks message support.
        if (!isShown() || !hasWindowFocus() || !ChatChannel.isChatUrl(getUrl())
                || !ChatChannel.isWebLink(url)) return;
        try {
            controller.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (android.content.ActivityNotFoundException | SecurityException ignored) {
            // Never load the URL in this WebView as a fallback.
        }
    }

    public class CustomChromeClient extends WebChromeClient {
        @Override
        public void onProgressChanged(WebView view, int newProgress) {
            isLoading = newProgress < 100;
            if (!isLoading && chatActive()) WebTransferManager.getInstance().checkData();
            if (CustomWebView.this.listener != null) {
                CustomWebView.this.listener.webViewOnProgress(newProgress);
            }
            super.onProgressChanged(view, newProgress);
        }

        @Override
        public void onPermissionRequest(PermissionRequest request) {
            if (chat == null || !chat.takeInput(true)) {
                request.deny();
                return;
            }
            WebTransferManager.getInstance().handlePermissionRequest(
                    request,
                    CustomWebView.this,
                    controller
            );
        }

        @Override
        public void onPermissionRequestCanceled(PermissionRequest request) {
            WebTransferManager.getInstance().cancelPermissionRequest(request);
        }

        @Override
        public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> filePathCallback, FileChooserParams fileChooserParams){
            if (filePath != null || chat == null || !chat.takeInput(false)) {
                filePathCallback.onReceiveValue(null);
                return true;
            }
            filePath = filePathCallback;
            try {
                controller.openFileChooser(
                        CustomWebView.this,
                        fileChooserParams.createIntent(),
                        requiresCameraPermission(fileChooserParams)
                );
            } catch (Exception ignored) {
                onFileChooserResult(android.app.Activity.RESULT_CANCELED, null);
            }
            return true;
        }

        private boolean requiresCameraPermission(FileChooserParams fileChooserParams) {
            if (!fileChooserParams.isCaptureEnabled()) {
                return false;
            }
            String[] acceptTypes = fileChooserParams.getAcceptTypes();
            if (acceptTypes == null || acceptTypes.length == 0) {
                return true;
            }
            for (String acceptType : acceptTypes) {
                if (acceptType == null || acceptType.isEmpty()
                        || acceptType.startsWith("image/")
                        || acceptType.startsWith("video/")) {
                    return true;
                }
            }
            return false;
        }

        public void onFileChooserResult(int resultCode, Intent data) {
            CustomWebView.this.onFileChooserResult(resultCode, data);
        }
        @Override
        public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg) {
            if (!isUserGesture || !ChatChannel.isChatUrl(view.getUrl()) || !view.hasWindowFocus()) return false;
            // Resolve a clicked target=_blank link without rendering its content or sharing a bridge.
            WebView popup = new WebView(view.getContext());
            popup.getSettings().setAllowFileAccess(false);
            popup.getSettings().setAllowContentAccess(false);
            popup.getSettings().setBlockNetworkLoads(true);
            popup.setWebViewClient(new WebViewClient() {
                private boolean handled;

                private void forward(String url) {
                    if (handled) return;
                    handled = true;
                    popup.stopLoading();
                    CustomWebView.this.post(popup::destroy);
                    openExternal(url);
                }

                @Override
                public boolean shouldOverrideUrlLoading(WebView unused, WebResourceRequest request) {
                    if (request.isForMainFrame()) forward(request.getUrl().toString());
                    return true;
                }

                @Override
                public void onPageStarted(WebView unused, String url, Bitmap favicon) {
                    forward(url);
                }
            });
            ((WebView.WebViewTransport) resultMsg.obj).setWebView(popup);
            resultMsg.sendToTarget();
            return true;
        }

        @Override
        public void onCloseWindow(WebView window) {
            if (CustomWebView.this.listener != null) {
                CustomWebView.this.listener.webViewDidClose();
            }
        }

    }

    public class CustomBrowserClient extends WebViewClientCustom {
        private boolean failed;

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            String url = request.getUrl().toString();
            ChatChannel.Navigation navigation = ChatChannel.navigation(url, request.isForMainFrame(),
                    request.hasGesture(), request.isRedirect());
            if (navigation == ChatChannel.Navigation.IN_PAGE) {
                if (request.isForMainFrame() && CustomWebView.this.listener != null) {
                    CustomWebView.this.listener.webViewDidChangeUrl(request.getUrl());
                }
                return false;
            }
            if (navigation == ChatChannel.Navigation.EXTERNAL) openExternal(url);
            return true;
        }

        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            // shouldOverrideUrlLoading is skipped for e.g. POST and native loadUrl.
            if (request.isForMainFrame() && !ChatChannel.isChatUrl(request.getUrl().toString())) {
                return new WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", null,
                        new ByteArrayInputStream(new byte[0]));
            }
            return null;
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap favicon) {
            clearPage();
            failed = false;
            if (!ChatChannel.isChatUrl(url) && !"about:blank".equals(url)) {
                view.stopLoading();
                return;
            }
            super.onPageStarted(view, url, favicon);
        }

        @Override
        public void onPageCommitVisible(WebView view, String url) {
            super.onPageCommitVisible(view, url);
            if (CustomWebView.this.listener != null && ChatChannel.isChatUrl(url)) CustomWebView.this.listener.chatCommitted();
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            if (failed || !ChatChannel.isChatUrl(url) || !ChatChannel.isChatUrl(view.getUrl())) return;
            CustomWebView.this.onWebPageFinished();
            if (chat != null) chat.loaded(url);
            WebTransferManager.getInstance().checkData();
            if (CustomWebView.this.listener != null) {
                CustomWebView.this.listener.webViewDidFinish();
            }
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError resourceError) {
            if (request.isForMainFrame() && CustomWebView.this.listener != null) {
                failed = true;
                clearPage();
                String description = resourceError == null || resourceError.getDescription() == null
                        ? ""
                        : resourceError.getDescription().toString();
                int errorCode = resourceError == null ? -1 : resourceError.getErrorCode();
                if ("GET".equals(request.getMethod()) && (errorCode == ERROR_HOST_LOOKUP || errorCode == ERROR_CONNECT
                        || errorCode == ERROR_TIMEOUT || errorCode == ERROR_IO) && CustomWebView.this.listener.retryChatRoute()) return;
                String error = description.isEmpty()
                        ? "WebView main-frame loading failed (" + errorCode + ")"
                        : description;
                CustomWebView.this.listener.webViewDidError(error);
            }
        }

        @Override
        public void onReceivedHttpError(final WebView view, final WebResourceRequest request, WebResourceResponse errorResponse) {
            if (request.isForMainFrame() && CustomWebView.this.listener != null) {
                failed = true;
                clearPage();
                int status = errorResponse == null ? 0 : errorResponse.getStatusCode();
                if ("GET".equals(request.getMethod()) && (status == 502 || status == 503 || status == 504)
                        && CustomWebView.this.listener.retryChatRoute()) return;
                String reason = errorResponse == null ? "" : errorResponse.getReasonPhrase();
                String error = reason == null || reason.isEmpty()
                        ? "HTTP " + (errorResponse == null ? "error" : errorResponse.getStatusCode())
                        : reason;
                CustomWebView.this.listener.webViewDidError(error);
            }
        }
    }

    private ValueCallback<Uri[]> filePath;
}
