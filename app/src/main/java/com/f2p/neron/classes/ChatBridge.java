package com.f2p.neron.classes;

import android.os.SystemClock;

import androidx.webkit.JavaScriptReplyProxy;
import androidx.webkit.WebMessageCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import com.f2p.neron.BuildConfig;
import com.f2p.neron.classes.managers.WebTransferManager;

import java.util.Set;

/** Attached only to the main chat WebView. All callbacks are on the UI thread. */
final class ChatBridge {
    private static final Set<String> ORIGINS = Set.of(ChatChannel.ORIGIN);
    // Preserve the chat's DOM API and Android detection, without exporting Java methods.
    private static final String SCRIPT = """
            (() => {
                if (window !== window.top || !window.neronChat) return;
                const channel = window.neronChat;
                // The pinned app.html registers its early event buffer with
                // addEventListener(NativeApp, ...) before the chat bundle loads.
                if (!('NativeApp' in window)) window.NativeApp = 'NativeApp';
                let ready = false;
                const waiting = [];
                const send = value => {
                    if (typeof value !== 'string' || value.length > 256) return;
                    if (ready) channel.postMessage(value);
                    else if (waiting.length < 16) waiting.push(value);
                };
                window.listener = Object.freeze({ receiveMessage: send });
                window.addEventListener('WebApp', e => send(JSON.stringify(e.detail)));
                channel.onmessage = e => {
                    if (e.data === 'ready') {
                        ready = true;
                        waiting.splice(0).forEach(send);
                        return;
                    }
                    window.dispatchEvent(new CustomEvent('NativeApp', { detail: JSON.parse(e.data) }));
                };
                // WebChromeClient does not tell us which frame opened a picker. Pair its
                // callback with a fresh, user-initiated message from the top document.
                document.addEventListener('click', e => {
                    if (ready && navigator.userActivation.isActive
                            && e.target instanceof HTMLInputElement && e.target.type === 'file')
                        channel.postMessage('input:file');
                }, true);
                const media = navigator.mediaDevices;
                if (media && media.getUserMedia) {
                    const capture = media.getUserMedia.bind(media);
                    media.getUserMedia = constraints => {
                        if (ready && navigator.userActivation.isActive) channel.postMessage('input:media');
                        return capture(constraints);
                    };
                }
            })();
            """;

    private final CustomWebView view;
    private final ChatChannel<JavaScriptReplyProxy> channel = new ChatChannel<>(BuildConfig.NERONOS_VARIANT);
    private long fileUntil;
    private long mediaUntil;

    private ChatBridge(CustomWebView view) {
        this.view = view;
    }

    static ChatBridge install(CustomWebView view) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return null;
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return null;

        ChatBridge bridge = new ChatBridge(view);
        WebViewCompat.addWebMessageListener(view, "neronChat", ORIGINS,
                (source, message, origin, mainFrame, sender) -> {
                    if (source != view || message.getType() != WebMessageCompat.TYPE_STRING) return;
                    bridge.receive(origin.toString(), mainFrame, sender, message.getData());
                });
        WebViewCompat.addDocumentStartJavaScript(view, SCRIPT, ORIGINS);
        return bridge;
    }

    void reset() {
        channel.reset();
        mediaUntil = fileUntil = 0;
    }

    void loaded(String url) {
        // The challenge goes only to the main frame, with no user data. Bind replies
        // to its proxy, never to a future occupant of this WebView.
        String hello = channel.loaded(url);
        if (hello != null && ChatChannel.isChatUrl(view.getUrl())) {
            view.evaluateJavascript("window.neronChat?.postMessage('" + hello + "')", null);
        }
    }

    private void receive(String origin, boolean mainFrame, JavaScriptReplyProxy sender, String message) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return;
        ChatChannel.Command command = channel.accept(view.getUrl(), origin, mainFrame, sender, message);
        switch (command) {
            case IGNORE -> { }
            case READY -> {
                sender.postMessage("ready");
                WebTransferManager.getInstance().checkData();
            }
            case FILE_INPUT -> fileUntil = SystemClock.elapsedRealtime() + 1000;
            case MEDIA_INPUT -> mediaUntil = SystemClock.elapsedRealtime() + 1000;
            default -> WebTransferManager.getInstance().onChatCommand(view, command);
        }
    }

    boolean takeInput(boolean media) {
        long deadline = media ? mediaUntil : fileUntil;
        if (media) mediaUntil = 0;
        else fileUntil = 0;
        return SystemClock.elapsedRealtime() < deadline && active() && view.hasWindowFocus() && view.isShown();
    }

    boolean active() {
        return channel.receiver(view.getUrl()) != null;
    }

    boolean post(String payload) {
        JavaScriptReplyProxy receiver = channel.receiver(view.getUrl());
        if (receiver == null || !WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            return false;
        }
        receiver.postMessage(payload);
        return true;
    }
}
