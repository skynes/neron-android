package com.f2p.neron.classes;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import androidx.core.app.NotificationCompat;

import com.f2p.neron.R;
import com.f2p.neron.classes.controllers.ActivityMainController;
import com.f2p.neron.classes.managers.WebTransferManager;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/** FCM transport used by the Google Play portable distribution. */
public class NotificationsService extends FirebaseMessagingService {

    @Override
    public void onMessageReceived(@NotNull RemoteMessage remoteMessage) {
        sendNotification(remoteMessage);
    }

    public void sendNotification(@NotNull RemoteMessage notification) {
        if (notification.getData().size() > 0) {
            try {
                Intent intent = new Intent(this, ActivityMainController.class);
                String title = "";
                String body = "";

                Map<String, String> map = notification.getData();
                if (map.get("action") != null) {
                    title = map.get("title");
                    body = map.get("message");
                    String action = map.get("action");
                    int notificationId = getID();
                    intent.putExtra("action", action);
                    PendingIntent pendingIntent = PendingIntent.getActivity(this, notificationId, intent,
                            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

                    NotificationManager notificationManager =
                            (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);

                    NotificationCompat.Builder notificationBuilder = new NotificationCompat.Builder(this, "default")
                            .setContentTitle(title)
                            .setContentText(body)
                            .setContentIntent(pendingIntent)
                            .setAutoCancel(true)
                            .setDefaults(Notification.DEFAULT_ALL)
                            .setSmallIcon(R.drawable.logo);

                    notificationManager.notify(notificationId, notificationBuilder.build());
                }
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public void onNewToken(@NotNull String token) {
        Config.SetValue(token, "push_token");
        WebTransferManager.getInstance().handle(token, "push_token", null);
    }

    private static final AtomicInteger COUNTER = new AtomicInteger(0);

    public static int getID() {
        return COUNTER.incrementAndGet();
    }
}
