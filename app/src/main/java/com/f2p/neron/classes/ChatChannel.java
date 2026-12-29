package com.f2p.neron.classes;

import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.util.UUID;

/**
 * State of the native chat channel. A reply proxy belongs to exactly one JavaScript
 * object in one frame. A navigation discards that object's authority and replies.
 */
public final class ChatChannel<T> {
    static final String ORIGIN = Config.origin();

    public enum Command {
        IGNORE, READY, DENY, SYSTEM, CAPABILITIES, THEME, DEVICE_THEME, INSETS, URL,
        PUSH_PERMISSION, CONTROL_UNAVAILABLE, PROPOSE_TORCH_ON, FILE_INPUT, MEDIA_INPUT
    }

    enum Navigation { IN_PAGE, EXTERNAL, BLOCK }

    private final boolean neronOS;
    private String pendingHandshake;
    private T document;

    ChatChannel(boolean neronOS) {
        this.neronOS = neronOS;
    }

    void reset() {
        pendingHandshake = null;
        document = null;
    }

    String loaded(String url) {
        reset();
        if (!isChatUrl(url)) return null;
        pendingHandshake = "ready:" + UUID.randomUUID();
        return pendingHandshake;
    }

    T receiver(String url) {
        return isChatUrl(url) ? document : null;
    }

    Command accept(String pageUrl, String sourceOrigin, boolean isMainFrame, T sender, String message) {
        if (sender == null || message == null || message.length() > 256
                || !isMainFrame || !isChatOrigin(sourceOrigin) || !isChatUrl(pageUrl)) {
            return Command.IGNORE;
        }
        if (message.equals(pendingHandshake)) {
            pendingHandshake = null;
            document = sender;
            return Command.READY;
        }
        if (sender != document) return Command.IGNORE;
        if ("input:file".equals(message)) return Command.FILE_INPUT;
        if ("input:media".equals(message)) return Command.MEDIA_INPUT;
        // The contract is a single action without arguments. Never deserialize a tool call,
        // trust caller-supplied origin/context flags, or accept duplicate keys.
        try (JsonReader json = new JsonReader(new StringReader(message))) {
            json.setStrictness(Strictness.STRICT);
            json.beginObject();
            if (!"action".equals(json.nextName()) || json.peek() != JsonToken.STRING) return Command.DENY;
            String action = json.nextString();
            json.endObject();
            if (json.peek() != JsonToken.END_DOCUMENT) return Command.DENY;
            return switch (action) {
                case "getSystemInfo" -> Command.SYSTEM;
                case "getCapabilities" -> Command.CAPABILITIES;
                case "getTheme" -> Command.THEME;
                case "getDeviceTheme" -> Command.DEVICE_THEME;
                case "getSafeAreaInsets" -> Command.INSETS;
                case "get_url" -> Command.URL;
                case "requestPushPermission" -> neronOS ? Command.DENY : Command.PUSH_PERMISSION;
                case "registerNetbirdControl" -> Command.CONTROL_UNAVAILABLE;
                case "proposeTorchOn" -> neronOS ? Command.PROPOSE_TORCH_ON : Command.DENY;
                default -> Command.DENY;
            };
        } catch (IOException | IllegalStateException e) {
            return Command.DENY;
        }
    }

    public static boolean isChatOrigin(String origin) {
        return origin != null && (ORIGIN.equalsIgnoreCase(origin) || (ORIGIN + "/").equalsIgnoreCase(origin)
                || (ORIGIN + ":443").equalsIgnoreCase(origin) || (ORIGIN + ":443/").equalsIgnoreCase(origin));
    }

    public static String notificationRoute(String action) {
        if (action == null) return null;
        String url = action.startsWith("/") && !action.startsWith("//") ? ORIGIN + action : action;
        return isChatUrl(url) ? url : null;
    }

    public static boolean isChatUrl(String url) {
        URI uri = webUrl(url);
        return uri != null && isChatOrigin(uri.getScheme() + "://" + uri.getRawAuthority());
    }

    // Navigation does not depend on the availability of the Android message channel.
    static Navigation navigation(String url, boolean mainFrame, boolean gesture, boolean redirect) {
        if (!mainFrame) {
            return isWebLink(url) || "about:blank".equals(url) ? Navigation.IN_PAGE : Navigation.BLOCK;
        }
        if (isChatUrl(url)) return Navigation.IN_PAGE;
        return gesture && !redirect && isWebLink(url) ? Navigation.EXTERNAL : Navigation.BLOCK;
    }

    public static boolean isWebLink(String url) {
        return webUrl(url) != null;
    }

    private static URI webUrl(String url) {
        if (url == null) return null;
        try {
            URI uri = URI.create(url);
            if (!("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    || uri.getHost() == null || uri.getRawUserInfo() != null || uri.getPort() > 65535) {
                return null;
            }
            return uri;
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }
}
