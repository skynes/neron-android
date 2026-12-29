package com.f2p.neron;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleEventObserver;
import androidx.lifecycle.LifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.ProcessLifecycleOwner;

import com.f2p.neron.classes.Config;
import com.f2p.neron.classes.managers.WebTransferManager;

import java.util.ArrayList;


public class App extends Application implements Application.ActivityLifecycleCallbacks, LifecycleObserver {

    private static Application sApplication;
    private static ArrayList<Activity> open_activities = new ArrayList<>();

    public static Application getApplication() {
        return sApplication;
    }

    public static Context getContext() {
        if (open_activities.isEmpty()) {
            return getApplication().getApplicationContext();
        }
        return open_activities.get(open_activities.size() - 1);
    }

    public static ArrayList<Activity> getActivitys() {
        return open_activities;
    }

    public static AppCompatActivity getActivity() {
        if (getActivitys().isEmpty()) {
            return null;
        }
        return (AppCompatActivity) open_activities.get(open_activities.size() - 1);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        sApplication = this;
        com.f2p.neron.classes.StartupRegion.initialize(this);
        registerActivityLifecycleCallbacks(this);
        if (Config.GetValue("theme").isEmpty()) {
            Config.SetValue("auto", "theme");
        }

        if (Config.GetValue("theme").equals("dark")) {
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
        }
        else if (Config.GetValue("theme").equals("light")) {
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
        }
        else if (Config.GetValue("theme").equals("auto")) {
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        }
        ProcessLifecycleOwner.get().getLifecycle().addObserver(new LifecycleEventObserver() {
            @Override
            public void onStateChanged(@NonNull LifecycleOwner source, @NonNull Lifecycle.Event event) {
                if (event == Lifecycle.Event.ON_RESUME) {
                    WebTransferManager.getInstance().checkData();
                }
            }
        });
    }

    @Override
    public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
        if (!open_activities.contains(activity)) {
            open_activities.add(activity);
        }
    }

    @Override
    public void onActivityStarted(Activity activity) {

    }

    @Override
    public void onActivityResumed(Activity activity) {

    }

    @Override
    public void onActivityPaused(Activity activity) {

    }

    @Override
    public void onActivityStopped(Activity activity) {

    }

    @Override
    public void onActivitySaveInstanceState(Activity activity, Bundle outState) {

    }

    @Override
    public void onActivityDestroyed(Activity activity) {
        open_activities.remove(activity);
    }
}
