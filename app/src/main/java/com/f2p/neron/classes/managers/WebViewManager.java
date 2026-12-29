package com.f2p.neron.classes.managers;

import static android.content.Context.CLIPBOARD_SERVICE;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.MimeTypeMap;
import android.webkit.URLUtil;
import android.webkit.WebView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.f2p.neron.R;
import com.f2p.neron.classes.ChatChannel;
import com.f2p.neron.classes.Components;
import com.f2p.neron.classes.IconPowerMenuItem;
import com.skydoves.powermenu.CustomPowerMenu;
import com.skydoves.powermenu.MenuAnimation;
import com.skydoves.powermenu.OnMenuItemClickListener;

import java.io.OutputStream;
import java.util.Timer;
import java.util.TimerTask;

public class WebViewManager {
    private static WebViewManager instance;

    public static WebViewManager getInstance() {
        if (instance == null) {
            instance = new WebViewManager();
        }
        return instance;
    }

    public void showContextMenu(WebView.HitTestResult result, View target, MotionEvent event, Context context, Activity activity) {
        if (result == null || result.getExtra() == null) return;
        // Do not forward local URIs to image loaders or arbitrary schemes to ACTION_VIEW.
        if (result.getType() != WebView.HitTestResult.PHONE_TYPE
                && result.getType() != WebView.HitTestResult.EMAIL_TYPE
                && !ChatChannel.isWebLink(result.getExtra())) return;
        IconPowerMenuItem saveImageItem = new IconPowerMenuItem(activity.getString(R.string.webview_context_save_image), R.drawable.square_and_arrow_down);
        IconPowerMenuItem copyItem = new IconPowerMenuItem(activity.getString(R.string.webview_context_copy), R.drawable.doc_on_doc);
        IconPowerMenuItem shareItem = new IconPowerMenuItem(activity.getString(R.string.webview_context_share), R.drawable.square_and_arrow_up);
        IconPowerMenuItem phoneItem = new IconPowerMenuItem(activity.getString(R.string.webview_context_phone) + result.getExtra(), R.drawable.phone);
        IconPowerMenuItem mailItem = new IconPowerMenuItem(activity.getString(R.string.webview_context_email) + result.getExtra(), R.drawable.mail);
        IconPowerMenuItem otherItem = new IconPowerMenuItem(result.getExtra(), R.drawable.globe);

        CustomPowerMenu powerMenu = new CustomPowerMenu.Builder<>(context, new IconPowerMenuItem.IconMenuAdapter())
                .setMenuRadius(25f)
                .setMenuShadow(10f)
                .setAutoDismiss(true)
                .setDivider(new ColorDrawable(((context.getResources().getConfiguration().uiMode &
                        Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES) ? Color.parseColor("#1Affffff") : Color.parseColor("#1A000000"))) // sets a divider.
                .setDividerHeight(1)
                .setBackgroundColor(Color.TRANSPARENT)
                .setWidth((int) (Components.getScreenWidth(activity) * 0.65))
                .setAnimation(MenuAnimation.DROP_DOWN)
                .setOnMenuItemClickListener(new OnMenuItemClickListener<IconPowerMenuItem>() {
                    @Override
                    public void onItemClick(int position, IconPowerMenuItem item) {
                        if (item == saveImageItem) {
                            try{
                                String imageUrl = result.getExtra();
                                if (!Components.isValidURL(imageUrl)) {
                                    return;
                                }
                                DownloadManager dm = (DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE);
                                Uri downloadUri = Uri.parse(imageUrl);
                                DownloadManager.Request request = new DownloadManager.Request(downloadUri);
                                String fileName = URLUtil.guessFileName(imageUrl, null, MimeTypeMap.getFileExtensionFromUrl(imageUrl));
                                request.setAllowedNetworkTypes(DownloadManager.Request.NETWORK_WIFI | DownloadManager.Request.NETWORK_MOBILE)
                                        .setAllowedOverRoaming(false)
                                        .setTitle(fileName)
                                        .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                                dm.enqueue(request);
                            }
                            catch (Exception ignored){}
                        }
                        else if (item == shareItem) {
                            try {
                                String url = result.getExtra();
                                if (!Components.isValidURL(url)) {
                                    return;
                                }
                                Intent shareIntent = new Intent(Intent.ACTION_SEND);
                                shareIntent.setType("text/plain");
                                shareIntent.putExtra(Intent.EXTRA_TEXT, url);
                                context.startActivity(Intent.createChooser(shareIntent, activity.getString(R.string.webview_context_share)));
                            } catch (Exception ignored) {}
                        }
                        else if (item == phoneItem) {
                            try {
                                Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("tel:" + result.getExtra()));
                                context.startActivity(intent);
                            } catch (Exception ignored) {}
                        }
                        else if (item == mailItem) {
                            try {
                                Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("mailto:" + result.getExtra()));
                                context.startActivity(intent);
                            } catch (Exception ignored) {}
                        }
                        else if (item == otherItem) {
                            try {
                                Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(result.getExtra()));
                                context.startActivity(intent);
                            } catch (Exception ignored) {}
                        }
                        else if (item == copyItem) {
                            switch (result.getType()) {
                                case WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE:
                                case WebView.HitTestResult.IMAGE_TYPE:
                                    Glide.with(context)
                                            .asBitmap()
                                            .load(result.getExtra())
                                            .into(new CustomTarget<Bitmap>() {
                                                @Override
                                                public void onResourceReady(@NonNull Bitmap resource, @Nullable Transition<? super Bitmap> transition) {
                                                    try {
                                                        ContentValues values = new ContentValues();
                                                        values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                                                        Uri uri = context.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                                                                values);
                                                        OutputStream imageOutStream = null;
                                                        if (uri != null) {
                                                            imageOutStream = context.getContentResolver().openOutputStream(uri);
                                                        }
                                                        else return;
                                                        if (imageOutStream != null) {
                                                            resource.compress(Bitmap.CompressFormat.JPEG, 100, imageOutStream);
                                                        }
                                                        else return;
                                                        imageOutStream.close();

                                                        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(CLIPBOARD_SERVICE);
                                                        ClipData.Item item = new ClipData.Item(uri);
                                                        ClipData data = new ClipData("Image", new String[]{"image/jpeg"}, item);
                                                        clipboard.setPrimaryClip(data);

                                                        TimerTask timerTask = new TimerTask() {
                                                            @Override
                                                            public void run() {
                                                                Handler mainHandler = new Handler(Looper.getMainLooper());
                                                                final Runnable r = () -> {
                                                                    try {
                                                                        context.getContentResolver().delete(uri, null);
                                                                    }
                                                                    catch (Exception ignored) {}
                                                                };
                                                                mainHandler.post(r);
                                                            }
                                                        };
                                                        new Timer(false).schedule(timerTask, 1000);
                                                    }
                                                    catch (Exception ignored) {}
                                                }

                                                @Override
                                                public void onLoadCleared(@Nullable Drawable placeholder) {

                                                }
                                            });
                                    break;
                                case WebView.HitTestResult.PHONE_TYPE:
                                    try {
                                        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(CLIPBOARD_SERVICE);
                                        clipboard.setPrimaryClip(ClipData.newPlainText("phone", result.getExtra()));
                                    } catch (Exception ignored) {}
                                    break;
                                case WebView.HitTestResult.EMAIL_TYPE:
                                    try {
                                        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(CLIPBOARD_SERVICE);
                                        clipboard.setPrimaryClip(ClipData.newPlainText("email", result.getExtra()));
                                    } catch (Exception ignored) {}
                                    break;
                                case WebView.HitTestResult.SRC_ANCHOR_TYPE:
                                    try {
                                        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(CLIPBOARD_SERVICE);
                                        clipboard.setPrimaryClip(ClipData.newPlainText("url", result.getExtra()));
                                    } catch (Exception ignored) {}
                                    break;
                                default:
                                    try {
                                        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(result.getExtra()));
                                        context.startActivity(intent);
                                    } catch (Exception ignored) {}
                                    break;
                            }
                        }
                    }
                })
                .build();

        switch (result.getType()) {
            case WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE:
            case WebView.HitTestResult.IMAGE_TYPE:
                powerMenu.addItem(saveImageItem);
                powerMenu.addItem(shareItem);
                powerMenu.addItem(copyItem);
                break;
            case WebView.HitTestResult.SRC_ANCHOR_TYPE:
                powerMenu.addItem(shareItem);
                copyItem.setTitle(activity.getString(R.string.webview_context_copy_link));
                copyItem.setIcon(R.drawable.link);
                powerMenu.addItem(copyItem);
                break;
            case WebView.HitTestResult.PHONE_TYPE:
                powerMenu.addItem(phoneItem);
                copyItem.setTitle(activity.getString(R.string.webview_context_copy_phone));
                powerMenu.addItem(copyItem);
                break;
            case WebView.HitTestResult.EMAIL_TYPE:
                powerMenu.addItem(mailItem);
                copyItem.setTitle(activity.getString(R.string.webview_context_copy_email));
                powerMenu.addItem(copyItem);
                break;
            default:
                powerMenu.addItem(otherItem);
                break;
        }

        powerMenu.showAtLocation(target, (int) event.getX(), (int) event.getY());
    }
}
