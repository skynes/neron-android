package com.f2p.neron.classes.managers;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;

import com.f2p.neron.App;

import java.util.Arrays;
import java.util.List;

public class NotificationsManager {
    public static void create_channels()
    {
        NotificationManager notificationManager = (NotificationManager) App.getContext().getSystemService(Context.NOTIFICATION_SERVICE);

        for (int i = 0; i < channels_ids.size(); i++) {
            if (notificationManager.getNotificationChannel(channels_ids.get(i)) == null) {
                NotificationChannel channel = new NotificationChannel(channels_ids.get(i), channels_names.get(i), NotificationManager.IMPORTANCE_HIGH);
                //channel.setDescription(channels_descriptions.get(i));
                channel.enableLights(false);
                channel.enableVibration(false);
                notificationManager.createNotificationChannel(channel);
            }
        }
    }

    static List<String> channels_ids = Arrays.asList("default");
    static List<String> channels_names = Arrays.asList("Default");
    static List<String> channels_descriptions = Arrays.asList("");
}
