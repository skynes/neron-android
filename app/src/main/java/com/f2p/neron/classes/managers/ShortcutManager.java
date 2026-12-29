package com.f2p.neron.classes.managers;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.graphics.drawable.IconCompat;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.f2p.neron.App;
import com.f2p.neron.classes.Components;
import com.f2p.neron.classes.controllers.ActivityMainController;

import java.util.List;

public class ShortcutManager {

    public class ShortcutFormat {
        private String title;
        private String subtitle;
        private String type;
        private String icon_url;

        public ShortcutFormat(String title, String subtitle, String type, String icon_url) {
            this.title = title;
            this.subtitle = subtitle;
            this.type = type;
            this.icon_url = icon_url;
        }

        public String getTitle() {
            return title;
        }

        public String getSubtitle() {
            return subtitle;
        }

        public String getType() {
            return type;
        }

        public String getIconUrl() {
            return icon_url;
        }
    }

    private static ShortcutManager instance;
    public static ShortcutManager getInstance() {
        if (instance == null) {
            instance = new ShortcutManager();
        }
        return instance;
    }

    public void update(List<ShortcutFormat> array) {
        clear();
        for (ShortcutFormat shortcut: array) {
            if (shortcut.getTitle() == null || shortcut.getType() == null || shortcut.getIconUrl() == null || shortcut.getTitle().isEmpty() ||
                    shortcut.getType().isEmpty() || shortcut.getIconUrl().isEmpty() || !Components.isValidURL(shortcut.getIconUrl())) {
                continue;
            }
            Glide.with(App.getContext())
                    .asBitmap()
                    .load(shortcut.getIconUrl())
                    .into(new CustomTarget<Bitmap>() {

                        @Override
                        public void onResourceReady(@NonNull Bitmap resource, @Nullable Transition<? super Bitmap> transition) {
                            Intent intent = new Intent(App.getContext(), ActivityMainController.class);
                            intent.setAction(Intent.ACTION_VIEW);
                            intent.putExtra("shortcut", shortcut.getType());
                            ShortcutManagerCompat.pushDynamicShortcut(App.getContext(), new ShortcutInfoCompat.Builder(App.getContext(), shortcut.getType())
                                    .setShortLabel(shortcut.getTitle())
                                    .setLongLabel(shortcut.getSubtitle() == null ? "" : shortcut.getSubtitle())
                                    .setIntent(intent)
                                    .setIcon(IconCompat.createWithBitmap(resource))
                                    .build());
                        }

                        @Override
                        public void onLoadCleared(@Nullable Drawable placeholder) {
                        }
                    });
        }
    }

    public void clear() {
        ShortcutManagerCompat.removeAllDynamicShortcuts(App.getContext());
    }
}
