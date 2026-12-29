package com.f2p.neron.classes.managers;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Insets;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.webkit.PermissionRequest;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.f2p.neron.App;
import com.f2p.neron.BuildConfig;
import com.f2p.neron.classes.ChatChannel;
import com.f2p.neron.classes.Components;
import com.f2p.neron.classes.Config;
import com.f2p.neron.classes.CustomWebView;
import com.f2p.neron.classes.capabilities.NeronCapabilityAdapter;
import com.f2p.neron.classes.capabilities.NeronCapabilityRegistry;
import com.f2p.neron.classes.controllers.MainFragment;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class WebTransferManager {

    private static final String TAG = "WebTransferManager";
    private static final boolean PLAY_CLIENT = "portable".equals(BuildConfig.NERON_DISTRIBUTION);
    private static final WebTransferManager INSTANCE = new WebTransferManager();
    private static final int REQUEST_PUSH_PERMISSION = 2001;
    private static final int REQUEST_MICROPHONE_PERMISSION = 2002;
    private final ArrayDeque<String> events = new ArrayDeque<>();
    private MainFragment controller;
    private CustomWebView pendingPushPermissionWebView;
    private AppCompatActivity pendingPushPermissionActivity;
    private PermissionRequest pendingMicrophonePermissionRequest;
    private CustomWebView pendingMicrophonePermissionWebView;
    private AppCompatActivity pendingMicrophonePermissionActivity;
    private String[] pendingWebViewPermissionResources;
    private String[] pendingWebViewRuntimePermissions;
    private String pendingNotificationUrl;

    public static WebTransferManager getInstance() {
        return INSTANCE;
    }

    public void set(MainFragment controller) {
        this.controller = controller;
    }

    public void detach(MainFragment screen) {
        if (controller == screen) controller = null;
    }

    public void checkData() {
        CustomWebView chat = controller == null ? null : controller.webView;
        if (chat == null || chat.isLoading) return;
        if (pendingNotificationUrl != null) {
            String url = pendingNotificationUrl;
            pendingNotificationUrl = null;
            chat.loadUrl(url);
            return;
        }
        while (!events.isEmpty() && chat.sendChatEvent(events.peekFirst())) {
            events.removeFirst();
        }
    }

    public void openNotificationRoute(String action) {
        if (action == null) return;
        String url = action.startsWith("/") && !action.startsWith("//")
                ? Config.origin() + action : action;
        if (!ChatChannel.isChatUrl(url)) return;
        pendingNotificationUrl = url;
        checkData();
    }

    // Only unsolicited native routes and the portable FCM event can survive a page reload.
    // Responses and permission results are sent to their own document or discarded.
    public void handle(Object value, String type, CustomWebView webView) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            new Handler(Looper.getMainLooper()).post(() -> handle(value, type, webView));
            return;
        }
        try {
            String event = new JSONObject().put(type, value).toString();
            if (webView != null) {
                if (controller != null && controller.webView == webView) webView.sendChatEvent(event);
            } else if ("deeplink".equals(type) || "shortcut".equals(type)
                    || ("push_token".equals(type) && PLAY_CLIENT)) {
                if (events.size() == 64) events.removeFirst();
                events.addLast(event);
                checkData();
            }
        } catch (JSONException ignored) { }
    }

    public void onChatCommand(CustomWebView webView, ChatChannel.Command command) {
        if (controller == null || controller.webView != webView || !webView.chatActive()) return;
        try {
            JSONObject response = new JSONObject();
            switch (command) {
                case SYSTEM, CAPABILITIES -> {
                    NeronCapabilityAdapter adapter = NeronCapabilityRegistry.get(App.getContext());
                    response.put("platform", adapter.getPlatformInfo());
                    response.put("capabilities", adapter.getCapabilities());
                    if (command == ChatChannel.Command.SYSTEM) addSystemInfo(response);
                }
                case THEME -> response.put("theme", Config.GetValue("theme"));
                case DEVICE_THEME -> {
                    int flags = Resources.getSystem().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
                    response.put("theme", flags == Configuration.UI_MODE_NIGHT_YES ? "dark"
                            : flags == Configuration.UI_MODE_NIGHT_NO ? "light" : "auto");
                }
                case URL -> response.put("actual_url", controller.actual_url);
                case INSETS -> {
                    Insets insets = Components.getScreenInsets(controller.navigation_controller);
                    response.put("top", insets.top).put("bottom", insets.bottom)
                            .put("left", insets.left).put("right", insets.right);
                }
                case CONTROL_UNAVAILABLE -> response.put("netbird_registration", new JSONObject()
                        .put("ok", false).put("status", "denied").put("code", "native_only"));
                case PUSH_PERMISSION -> {
                    if (PLAY_CLIENT && webView.hasWindowFocus() && webView.isShown()) {
                        requestPushPermission(webView);
                        return;
                    }
                    response.put("error", "unavailable");
                }
                case PROPOSE_TORCH_ON -> {
                    if (BuildConfig.NERONOS_VARIANT && webView.hasWindowFocus() && webView.isShown()) {
                        AppCompatActivity activity = controller.navigation_controller;
                        // This private OS screen still requires a native decision. Do not copy
                        // parameters or a caller-supplied task/approval into the Intent.
                        Intent intent = new Intent("net.skynes.neronos.PROPOSE_TORCH_ON")
                                .setClassName(activity, activity.getPackageName() + ".LocalActivity");
                        activity.startActivity(intent);
                        response.put("proposal", "shown");
                    } else {
                        response.put("error", "unavailable");
                    }
                }
                default -> response.put("error", "unsupported_action");
            }
            webView.sendChatEvent(response.toString());
        } catch (JSONException | PackageManager.NameNotFoundException | ActivityNotFoundException
                 | SecurityException unavailable) {
            handle("unavailable", "error", webView);
        }
    }

    @SuppressLint("HardwareIds")
    private void addSystemInfo(JSONObject response) throws JSONException, PackageManager.NameNotFoundException {
        PackageInfo info = App.getContext().getPackageManager().getPackageInfo(App.getContext().getPackageName(), 0);
        response.put("os", new JSONObject().put("name", "Android")
                .put("version", Build.VERSION.RELEASE).put("sdk", Build.VERSION.SDK_INT));
        response.put("app", new JSONObject().put("name", "Neron")
                .put("code", String.valueOf(info.getLongVersionCode())).put("version", info.versionName));
        response.put("kind", "android").put("runtime", "android").put("app_version", info.versionName);
        response.put("device", Components.getDeviceName());
        // Keep the existing Play installation and FCM contract. NeronOS registration will
        // use its own native device session, not the chat bridge.
        if (PLAY_CLIENT) {
            response.put("device_id", Settings.Secure.getString(App.getContext().getContentResolver(),
                    Settings.Secure.ANDROID_ID));
            String token = Config.GetValue("push_token");
            if (!token.isEmpty()) response.put("push_token", token);
        }
    }

    public void cancelFor(CustomWebView view) {
        if (pendingPushPermissionWebView == view) {
            pendingPushPermissionWebView = null;
            pendingPushPermissionActivity = null;
        }
        if (pendingMicrophonePermissionWebView == view) {
            cancelPermissionRequest(pendingMicrophonePermissionRequest);
        }
    }

    private void requestPushPermission(CustomWebView webView) {
        AppCompatActivity activity = controller.navigation_controller;
        if (activity == null) {
            handle("Failed to request push permission\nMain activity not found", "error", webView);
            return;
        }

        Runnable request = () -> {
            if (pendingPushPermissionWebView != null) {
                handle("Push permission request is already in progress", "error", webView);
                return;
            }

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                sendPushPermissionResult(webView,
                        NotificationManagerCompat.from(activity).areNotificationsEnabled()
                                ? "granted" : "blocked",
                        false);
                return;
            }

            if (ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS)
                    == PackageManager.PERMISSION_GRANTED) {
                sendPushPermissionResult(webView, "granted", false);
                return;
            }

            pendingPushPermissionWebView = webView;
            pendingPushPermissionActivity = activity;
            ActivityCompat.requestPermissions(
                    activity,
                    new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQUEST_PUSH_PERMISSION
            );
        };

        if (Looper.myLooper() == Looper.getMainLooper()) {
            request.run();
        } else {
            new Handler(Looper.getMainLooper()).post(request);
        }
    }

    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode == REQUEST_MICROPHONE_PERMISSION) {
            handleWebViewPermissionResult(grantResults);
            return;
        }

        if (requestCode != REQUEST_PUSH_PERMISSION) {
            return;
        }

        CustomWebView webView = pendingPushPermissionWebView;
        AppCompatActivity activity = pendingPushPermissionActivity;
        pendingPushPermissionWebView = null;
        pendingPushPermissionActivity = null;

        if (webView == null || activity == null) {
            return;
        }

        boolean granted = grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        boolean canRequestAgain = false;
        if (!granted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            canRequestAgain = ActivityCompat.shouldShowRequestPermissionRationale(
                    activity, Manifest.permission.POST_NOTIFICATIONS);
        }
        sendPushPermissionResult(
                webView,
                granted ? "granted" : (canRequestAgain ? "denied" : "blocked"),
                canRequestAgain
        );
    }

    private void sendPushPermissionResult(CustomWebView webView, String status, boolean canRequestAgain) {
        try {
            JSONObject result = new JSONObject();
            result.put("status", status);
            result.put("can_request_again", canRequestAgain);
            handle(result, "push_permission", webView);
        } catch (Exception ignored) {
        }
    }

    public void handlePermissionRequest(PermissionRequest request, CustomWebView webView,
                                        AppCompatActivity activity) {
        if (request == null) {
            return;
        }

        String[] requestedResources = request.getResources();
        String[] grantableResources = getGrantableResources(requestedResources);
        String[] runtimePermissions = getRuntimePermissions(grantableResources);
        if (controller == null || controller.webView != webView || !webView.chatActive()
                || !isTrustedMediaRequest(request) || grantableResources == null
                || runtimePermissions == null) {
            request.deny();
            return;
        }

        if (activity == null) {
            request.deny();
            sendMediaPermissionResult(webView, grantableResources, "blocked", false);
            return;
        }

        Runnable handleRequest = () -> {
            if (pendingMicrophonePermissionRequest != null) {
                request.deny();
                sendMediaPermissionResult(webView, grantableResources, "denied", true);
                return;
            }

            if (hasAllPermissions(activity, runtimePermissions)) {
                request.grant(grantableResources);
                sendMediaPermissionResult(webView, grantableResources, "granted", false);
                return;
            }

            pendingMicrophonePermissionRequest = request;
            pendingMicrophonePermissionWebView = webView;
            pendingMicrophonePermissionActivity = activity;
            pendingWebViewPermissionResources = grantableResources;
            pendingWebViewRuntimePermissions = runtimePermissions;
            ActivityCompat.requestPermissions(
                    activity,
                    runtimePermissions,
                    REQUEST_MICROPHONE_PERMISSION
            );
        };

        if (Looper.myLooper() == Looper.getMainLooper()) {
            handleRequest.run();
        } else {
            new Handler(Looper.getMainLooper()).post(handleRequest);
        }
    }

    public void cancelPermissionRequest(PermissionRequest request) {
        if (request == null || request != pendingMicrophonePermissionRequest) {
            return;
        }

        CustomWebView webView = pendingMicrophonePermissionWebView;
        pendingMicrophonePermissionRequest = null;
        pendingMicrophonePermissionWebView = null;
        pendingMicrophonePermissionActivity = null;
        pendingWebViewPermissionResources = null;
        pendingWebViewRuntimePermissions = null;
        request.deny();
        sendMediaPermissionResult(webView, request.getResources(), "denied", true);
    }

    private void handleWebViewPermissionResult(int[] grantResults) {
        PermissionRequest request = pendingMicrophonePermissionRequest;
        CustomWebView webView = pendingMicrophonePermissionWebView;
        AppCompatActivity activity = pendingMicrophonePermissionActivity;
        String[] resources = pendingWebViewPermissionResources;
        String[] runtimePermissions = pendingWebViewRuntimePermissions;
        pendingMicrophonePermissionRequest = null;
        pendingMicrophonePermissionWebView = null;
        pendingMicrophonePermissionActivity = null;
        pendingWebViewPermissionResources = null;
        pendingWebViewRuntimePermissions = null;

        if (request == null || webView == null || activity == null
                || resources == null || runtimePermissions == null) {
            return;
        }

        boolean granted = webView.chatActive() && controller != null && controller.webView == webView
                && isTrustedMediaRequest(request) && grantResults.length == runtimePermissions.length;
        for (int i = 0; i < grantResults.length && granted; i++) {
            granted = grantResults[i] == PackageManager.PERMISSION_GRANTED;
        }
        if (granted) {
            request.grant(resources);
            sendMediaPermissionResult(webView, resources, "granted", false);
            Log.d(TAG, "WebView media permission granted: origin=" + request.getOrigin()
                    + ", resources=" + Arrays.toString(resources));
            return;
        }

        request.deny();
        Log.d(TAG, "WebView media permission denied: origin=" + request.getOrigin()
                + ", resources=" + Arrays.toString(resources));
        boolean canRequestAgain = false;
        for (String permission : runtimePermissions) {
            canRequestAgain = canRequestAgain
                    || ActivityCompat.shouldShowRequestPermissionRationale(activity, permission);
        }
        sendMediaPermissionResult(webView, resources,
                canRequestAgain ? "denied" : "blocked", canRequestAgain);
    }

    private boolean isTrustedMediaRequest(PermissionRequest request) {
        return request.getOrigin() != null && ChatChannel.isChatOrigin(request.getOrigin().toString());
    }

    private String[] getGrantableResources(String[] resources) {
        if (resources == null || resources.length == 0) {
            return null;
        }

        List<String> grantableResources = new ArrayList<>();
        for (String resource : resources) {
            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource)
                    || PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(resource)) {
                if (!grantableResources.contains(resource)) {
                    grantableResources.add(resource);
                }
                continue;
            }
            // Never grant resources introduced by a newer WebView implicitly.
            return null;
        }
        return grantableResources.toArray(new String[0]);
    }

    private String[] getRuntimePermissions(String[] resources) {
        if (resources == null || resources.length == 0) {
            return null;
        }

        List<String> permissions = new ArrayList<>();
        for (String resource : resources) {
            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource)) {
                if (!permissions.contains(Manifest.permission.RECORD_AUDIO)) {
                    permissions.add(Manifest.permission.RECORD_AUDIO);
                }
            } else if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(resource)) {
                if (!permissions.contains(Manifest.permission.CAMERA)) {
                    permissions.add(Manifest.permission.CAMERA);
                }
            } else {
                return null;
            }
        }
        return permissions.toArray(new String[0]);
    }

    private boolean hasAllPermissions(AppCompatActivity activity, String[] permissions) {
        for (String permission : permissions) {
            if (ContextCompat.checkSelfPermission(activity, permission)
                    != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    private void sendMediaPermissionResult(CustomWebView webView, String[] resources,
                                           String status, boolean canRequestAgain) {
        if (webView == null) {
            return;
        }
        try {
            if (Arrays.asList(resources).contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
                sendMicrophonePermissionResult(webView, status, canRequestAgain);
            }
            if (Arrays.asList(resources).contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE)) {
                JSONObject result = new JSONObject();
                result.put("status", status);
                result.put("can_request_again", canRequestAgain);
                handle(result, "camera_permission", webView);
            }
        } catch (Exception ignored) {
        }
    }

    private void sendMicrophonePermissionResult(CustomWebView webView, String status, boolean canRequestAgain) {
        try {
            JSONObject result = new JSONObject();
            result.put("status", status);
            result.put("can_request_again", canRequestAgain);
            handle(result, "microphone_permission", webView);
        } catch (Exception ignored) {
        }
    }
}
