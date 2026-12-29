package com.f2p.neron.classes;

import static com.f2p.neron.classes.ChatChannel.Command.*;
import static org.junit.Assert.*;

import org.junit.Test;

/** Isolated document/proxy fixture; no WebView, network clients, cookies or Android permissions. */
public class ChatChannelTest {
    private static final String ORIGIN = Config.origin();
    private static final String PAGE = ORIGIN + "/c/42#webview";
    private static final String PROPOSAL = "{\"action\":\"proposeTorchOn\"}";
    private final Object document = new Object();
    private final ChatChannel<Object> chat = new ChatChannel<>(true);

    private ChatChannel.Command send(String message) {
        return chat.accept(PAGE, ORIGIN, true, document, message);
    }

    private void open() {
        assertEquals(READY, send(chat.loaded(PAGE)));
        assertSame(document, chat.receiver(PAGE));
    }

    @Test public void notificationRoutesStayOnTheSelectedChatOrigin() {
        assertEquals(PAGE, ChatChannel.notificationRoute("/c/42#webview"));
        assertEquals(PAGE, ChatChannel.notificationRoute(PAGE));
        for (String action : new String[]{null, "", "//outside.test", "https://outside.test/c/1",
                ORIGIN + ".outside.test/", ORIGIN + "@outside.test/", "neron://open", "bad url"}) {
            assertNull(action, ChatChannel.notificationRoute(action));
        }
    }

    @Test public void mainDocumentCanOnlyPropose() {
        assertEquals(IGNORE, send(PROPOSAL));
        open();
        assertEquals(PROPOSE_TORCH_ON, send(PROPOSAL));
        assertEquals(SYSTEM, send("{\"action\":\"getSystemInfo\"}"));
        assertEquals(CAPABILITIES, send("{\"action\":\"getCapabilities\"}"));
        assertEquals(CONTROL_UNAVAILABLE, send("{\"action\":\"registerNetbirdControl\"}"));
        assertEquals(DENY, send("{\"action\":\"requestPushPermission\"}"));
        for (String old : new String[]{"agentToolCall", "openUri", "showNotification", "setTorch",
                "getBatteryInfo", "netbirdWorker", "change_url", "open_url", "setUserAgent",
                "clear_cache_cookies", "shortcuts", "store_review", "getDeviceInfo"}) {
            assertEquals(old, DENY, send("{\"action\":\"" + old + "\"}"));
        }
    }

    @Test public void noExtraFieldsTypeCoercionOrDuplicates() {
        open();
        for (String input : new String[]{"{}", "[]", "null", "{\"action\":true}", "{\"action\":null}",
                "{\"action\":\"proposeTorchOn\",\"approved\":true}",
                "{\"action\":\"proposeTorchOn\",\"action\":\"proposeTorchOn\"}",
                "{\"sourceOrigin\":\"https://neron.one\",\"action\":\"proposeTorchOn\"}",
                "{'action':'proposeTorchOn'}", PROPOSAL + " {}", "{"}) {
            assertEquals(input, DENY, send(input));
        }
        assertEquals(IGNORE, send(" ".repeat(257)));
        assertEquals(IGNORE, send(null));
    }

    @Test public void frameCannotRegisterOrPostEvenOnSameOrigin() {
        String hello = chat.loaded(PAGE);
        assertEquals(IGNORE, chat.accept(PAGE, ORIGIN, false, document, hello));
        assertEquals(IGNORE, chat.accept(PAGE, "https://outside.test", true, document, hello));
        assertNull(chat.receiver(PAGE));
        assertEquals(READY, send(hello));
        for (String msg : new String[]{PROPOSAL, "{\"action\":\"getSystemInfo\"}", "input:file", "input:media"}) {
            assertEquals(IGNORE, chat.accept(PAGE, ORIGIN, false, document, msg));
            assertEquals(IGNORE, chat.accept(PAGE, ORIGIN, true, new Object(), msg));
            assertEquals(IGNORE, chat.accept(PAGE, "https://outside.test", true, document, msg));
        }
    }

    @Test public void exactHttpsOriginOnEveryMessageAndReply() {
        assertEquals("https://" + com.f2p.neron.BuildConfig.NERON_HOST, ORIGIN);
        open();
        assertEquals(PROPOSE_TORCH_ON, chat.accept(PAGE, ORIGIN + ":443/", true, document, PROPOSAL));
        assertTrue(ChatChannel.isChatUrl(ORIGIN.toUpperCase(java.util.Locale.ROOT) + ":443/#webview"));
        assertFalse(ChatChannel.isChatOrigin(ORIGIN.equals("https://neron.one") ? "https://neron-ai.ru" : "https://neron.one"));
        assertFalse(ChatChannel.isChatOrigin(ORIGIN + ":444"));
        assertFalse(ChatChannel.isChatUrl("https://sub.neron-ai.ru/"));
        assertFalse(ChatChannel.isChatOrigin(PAGE));
        for (String value : new String[]{"https://images.neron.one", "https://neron.one.other.test",
                "http://neron.one", "https://neron.one:444", "https://user@neron.one", "https://neron.one:",
                "https://neron.one@other.test", "https://neron.one\\@other.test", "about:blank",
                "file:///android_asset/test.html", "data:text/html,test", "content://neron.one",
                "javascript:alert(1)", "https://neron.one.", "//neron.one", null}) {
            assertEquals(value, IGNORE, chat.accept(PAGE, value, true, document, PROPOSAL));
            assertEquals(value, IGNORE, chat.accept(value, ORIGIN, true, document, PROPOSAL));
            assertNull(value, chat.receiver(value));
        }
    }

    @Test public void redirectAndReturnRequireNewHandshakeAndNewReceiver() {
        String hello = chat.loaded(PAGE);
        assertEquals(READY, send(hello));
        chat.reset();
        assertNull(chat.receiver(PAGE));
        assertEquals(IGNORE, send(PROPOSAL));
        assertNull(chat.loaded("https://outside.test"));
        String next = chat.loaded(PAGE);
        assertNotEquals(next, hello);
        assertEquals(IGNORE, send(hello));
        Object replacement = new Object();
        assertEquals(READY, chat.accept(PAGE, ORIGIN, true, replacement, next));
        assertSame(replacement, chat.receiver(PAGE));
        assertEquals(IGNORE, send(PROPOSAL));
        assertEquals(PROPOSE_TORCH_ON, chat.accept(PAGE, ORIGIN, true, replacement, PROPOSAL));
    }

    @Test public void portableSystemInfoIsAvailableOnlyToTheActiveMainDocument() {
        ChatChannel<Object> portable = new ChatChannel<>(false);
        String request = "{\"action\":\"getSystemInfo\"}";
        assertEquals(IGNORE, portable.accept(PAGE, ORIGIN, true, document, request));
        assertEquals(READY, portable.accept(PAGE, ORIGIN, true, document, portable.loaded(PAGE)));
        assertEquals(SYSTEM, portable.accept(PAGE, ORIGIN, true, document, request));
        assertEquals(IGNORE, portable.accept(PAGE, ORIGIN, false, document, request));
        portable.reset();
        assertEquals(IGNORE, portable.accept(PAGE, ORIGIN, true, document, request));
    }

    @Test public void portableRetainsPushWithoutAnOsLaunch() {
        ChatChannel<Object> portable = new ChatChannel<>(false);
        assertEquals(READY, portable.accept(PAGE, ORIGIN, true, document, portable.loaded(PAGE)));
        assertEquals(DENY, portable.accept(PAGE, ORIGIN, true, document, PROPOSAL));
        assertEquals(PUSH_PERMISSION, portable.accept(PAGE, ORIGIN, true, document,
                "{\"action\":\"requestPushPermission\"}"));
        assertEquals(IGNORE, portable.accept(PAGE, ORIGIN, false, document,
                "{\"action\":\"requestPushPermission\"}"));
    }

    @Test public void browserOnlyReceivesWebLinks() {
        assertTrue(ChatChannel.isWebLink("https://outside.test/page"));
        assertTrue(ChatChannel.isWebLink("http://outside.test/"));
        for (String value : new String[]{"file:///a", "content://x", "intent://test", "neron://c/a",
                "javascript:alert(1)", "blob:https://neron.one/test", "https://outside.test:99999"}) {
            assertFalse(value, ChatChannel.isWebLink(value));
        }
    }

    @Test public void userNavigationWorksWithoutChannelAndCannotLaunchSchemesFromFrames() {
        String outside = "https://outside.test/";
        assertEquals(ChatChannel.Navigation.IN_PAGE, ChatChannel.navigation(PAGE, true, false, true));
        assertEquals(ChatChannel.Navigation.EXTERNAL, ChatChannel.navigation(outside, true, true, false));
        assertEquals(ChatChannel.Navigation.BLOCK, ChatChannel.navigation(outside, true, false, false));
        assertEquals(ChatChannel.Navigation.BLOCK, ChatChannel.navigation(outside, true, true, true));
        assertEquals(ChatChannel.Navigation.IN_PAGE, ChatChannel.navigation(outside, false, true, false));
        assertEquals(ChatChannel.Navigation.BLOCK, ChatChannel.navigation("neron://c/42", false, true, false));
        assertEquals(ChatChannel.Navigation.BLOCK, ChatChannel.navigation("file:///test", true, true, false));
        assertEquals(ChatChannel.Navigation.BLOCK, ChatChannel.navigation("intent://test", true, true, false));
    }
}
