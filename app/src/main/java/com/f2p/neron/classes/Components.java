package com.f2p.neron.classes;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowMetrics;
import android.view.inputmethod.InputMethodManager;
import android.webkit.URLUtil;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.ColorUtils;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.Locale;

public class Components {
    public static float getScreenWidth(Activity activity) {
        if (activity == null) {
            return 0;
        }
        if (activity.getWindowManager() == null) {
            return 0;
        }

        WindowMetrics windowMetrics = activity.getWindowManager().getCurrentWindowMetrics();
        return windowMetrics.getBounds().width();
    }

    public static int getScreenHeight(Activity activity) {
        if (activity == null) {
            return 0;
        }
        if (activity.getWindowManager() == null) {
            return 0;
        }

        WindowMetrics windowMetrics = activity.getWindowManager().getCurrentWindowMetrics();
        return windowMetrics.getBounds().height();
    }

    public static Insets getScreenInsets(Activity activity) {
        if (activity == null) {
            return null;
        }
        if (activity.getWindowManager() == null) {
            return null;
        }

        WindowMetrics windowMetrics = activity.getWindowManager().getCurrentWindowMetrics();
        return windowMetrics.getWindowInsets().getInsetsIgnoringVisibility(WindowInsets.Type.systemBars());
    }

    public static int getTopInset(Activity activity) {
        if (activity == null) {
            return 0;
        }
        return getScreenInsets(activity).top;
    }

    public static int getBottomInset(Activity activity) {
        if (activity == null) {
            return 0;
        }

        return getScreenInsets(activity).bottom;
    }

    public static boolean isValidURL(String link) {
        boolean isValid = URLUtil.isValidUrl(link);
        if (isValid) {
            if (URLUtil.isHttpsUrl(link)) {
                String URL_REGEX = "(https):\\/\\/(www\\.)?[-a-zA-Z0-9@:%._\\+~#=]{1,256}\\.[a-zA-Z0-9()]{1,6}\\b([-a-zA-Z0-9()@:%_\\+.~#?&//=]*)";
                Pattern p = Pattern.compile(URL_REGEX);
                Matcher m = p.matcher(link);
                return m.find();
            }
        }
        return false;

    }

    public static Bitmap getSnapshot(View view) {
        Bitmap bitmap = Bitmap.createBitmap(
                view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888
        );
        Canvas canvas = new Canvas(bitmap);
        view.draw(canvas);
        return bitmap;
    }

    public static int getColor(Bitmap bitmap, int x, int y) {
        try {
            int pixel =  bitmap.getPixel(x,y);
            int redValue = Color.red(pixel);
            int blueValue = Color.blue(pixel);
            int greenValue = Color.green(pixel);

            return getIntFromColor(redValue, greenValue, blueValue);

        }catch (Exception e){

        }
        return 0;
    }

    public static int getIntFromColor(int Red, int Green, int Blue){
        Red = (Red << 16) & 0x00FF0000; //Shift red 16-bits and mask out other stuff
        Green = (Green << 8) & 0x0000FF00; //Shift Green 8-bits and mask out other stuff
        Blue = Blue & 0x000000FF; //Mask out anything not blue.

        return 0xFF000000 | Red | Green | Blue; //0xFF000000 for 100% Alpha. Bitwise OR everything together.
    }

    public static Boolean isDark(int color){
        return ColorUtils.calculateLuminance(color) < 0.5;
    }

    public static String getDeviceName() {
        String manufacturer = Build.MANUFACTURER;
        String model = Build.MODEL;
        if (model.toLowerCase(Locale.ROOT).startsWith(manufacturer.toLowerCase(Locale.ROOT))) {
            return capitalize(model);
        } else {
            return capitalize(manufacturer) + " " + model;
        }
    }

    private static String capitalize(String s) {
        if (s == null || s.length() == 0) {
            return "";
        }
        char first = s.charAt(0);
        if (Character.isUpperCase(first)) {
            return s;
        } else {
            return Character.toUpperCase(first) + s.substring(1);
        }
    }

    public static void hideKeyboard(Activity activity) {
        if (activity != null && activity.getWindow() != null) {
            activity.getWindow().getDecorView();
            InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            imm.hideSoftInputFromWindow(activity.getWindow().getDecorView().getWindowToken(), 0);
        }
    }
}
