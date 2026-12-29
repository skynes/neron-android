package com.f2p.neron.classes.managers;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.appcompat.app.AppCompatActivity;
import androidx.browser.customtabs.CustomTabsIntent;

import com.f2p.neron.App;
import com.f2p.neron.classes.Components;
import com.f2p.neron.classes.controllers.ActivityWebViewFull;
import com.f2p.neron.classes.controllers.NavigationActivity;
import com.f2p.neron.classes.controllers.WebViewBottomFragment;
import com.f2p.neron.classes.controllers.WebViewFragment;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Timer;
import java.util.TimerTask;

public class URLManager {
    public static void open(String url, String frame) {
        if (!Components.isValidURL(url))
            return;
        saved_url = url;
        saved_frame = frame;

        switch (frame) {
            case "app":
            case "_app": {
                AppCompatActivity activity = App.getActivity();
                if (activity == null) {
                    return;
                }
                try {
                    CustomTabsIntent.Builder builder = new CustomTabsIntent.Builder();
                    CustomTabsIntent customTabsIntent = builder.build();
                    Intent browserIntent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://"));
                    ResolveInfo resolveInfo = activity.getPackageManager().resolveActivity(browserIntent, PackageManager.MATCH_DEFAULT_ONLY);
                    customTabsIntent.intent.setPackage(resolveInfo.activityInfo.packageName);
                    customTabsIntent.launchUrl(activity, Uri.parse(url));
                }
                catch (Exception e) {

                }
            }
            break;
            case "push":
            case "pushWithBar": {
                NavigationActivity navigation = getNavigation();
                if (navigation == null) {
                    return;
                }

                navigation.push(WebViewFragment.create(url, "push".equals(frame), false, false), url);
            }
            break;
            case "presentBottom": {
                AppCompatActivity activity = App.getActivity();
                if (activity == null) {
                    return;
                }
                if (activity.getSupportFragmentManager().findFragmentByTag(url) != null) {
                    return;
                }
                WebViewBottomFragment webViewBottomFragment =
                        WebViewBottomFragment.newInstance();
                webViewBottomFragment.isCleanView = true;
                webViewBottomFragment.url = url;
                webViewBottomFragment.show(activity.getSupportFragmentManager(),
                        url);
            }
            break;
            case "presentBottomWithBar": {
                AppCompatActivity activity = App.getActivity();
                if (activity == null) {
                    return;
                }
                if (activity.getSupportFragmentManager().findFragmentByTag(url) != null) {
                    return;
                }
                WebViewBottomFragment webViewBottomFragment =
                        WebViewBottomFragment.newInstance();
                webViewBottomFragment.url = url;
                webViewBottomFragment.show(activity.getSupportFragmentManager(),
                        url);
            }
            break;
            case "blank":
            case "_blank": {
                AppCompatActivity activity = App.getActivity();
                if (activity == null) {
                    return;
                }
                try {
                    Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                    activity.startActivity(intent);
                }
                catch (Exception ignored) {
                }
            }
            break;
            case "presentFull": {
                AppCompatActivity activity = App.getActivity();
                if (activity == null) {
                    return;
                }
                if (activity instanceof ActivityWebViewFull) {
                    if (((ActivityWebViewFull)activity).url.equals(url)) {
                        return;
                    }
                }
                Intent intent = new Intent(activity, ActivityWebViewFull.class);
                intent.putExtra("url", url);
                activity.startActivity(intent);
            }
            break;
            case "presentFullTransparent": {
                AppCompatActivity activity = App.getActivity();
                if (activity == null) {
                    return;
                }
                if (activity instanceof ActivityWebViewFull) {
                    if (((ActivityWebViewFull)activity).url.equals(url)) {
                        return;
                    }
                }
                Intent intent = new Intent(activity, ActivityWebViewFull.class);
                intent.putExtra("url", url);
                intent.putExtra("needTransparent", true);
                activity.startActivity(intent);
            }
            break;
            default:
                open(url, "presentBottomWithBar");
                break;
        }
    }

    static NavigationActivity getNavigation() {
        Context context = App.getContext();
        if (context == null) {
            return null;
        }
        NavigationActivity navigationActivity = null;
        ArrayList<Activity> open_activities = new ArrayList<>(App.getActivitys());
        Collections.reverse(open_activities);
        if (open_activities.size() > 1) {
            for (Activity c: open_activities) {
                if (c instanceof NavigationActivity) {
                    navigationActivity = (NavigationActivity) c;
                    break;
                }
                else {
                    c.finish();
                    if (saved_url != null && saved_frame != null) {
                        TimerTask task = new TimerTask() {
                            @Override
                            public void run() {
                                Handler mainHandler = new Handler(Looper.getMainLooper());
                                final Runnable r = () -> {
                                    open(saved_url, saved_frame);
                                };
                                mainHandler.post(r);
                            }
                        };
                        new Timer().schedule(task, 500);
                    }
                    return null;
                }
            }
        }
        else {
            if (open_activities.get(0) instanceof NavigationActivity) {
                navigationActivity = (NavigationActivity) open_activities.get(0);
            }
        }

        return navigationActivity;
    }

    static String saved_url = null;
    static String saved_frame = null;
}
