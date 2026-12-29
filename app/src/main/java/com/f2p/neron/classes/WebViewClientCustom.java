package com.f2p.neron.classes;

import android.graphics.Color;
import android.webkit.WebViewClient;

import androidx.core.graphics.ColorUtils;
import androidx.webkit.WebMessageCompat;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class WebViewClientCustom extends WebViewClient {

    public OnWebViewClientListener listener;
    public int themeColor = Color.TRANSPARENT;
    public int underPageBackgroundColor = Color.TRANSPARENT;

    public interface OnWebViewClientListener {
        void onThemeColorChange();
        void onUnderPageBackgroundColorChange();
    }

    public void init(CustomWebView webView) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return;
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return;
        Set<String> origins = Set.of(ChatChannel.ORIGIN);
        WebViewCompat.addWebMessageListener(webView, "neronColors", origins,
                (view, message, origin, mainFrame, sender) -> {
                    if (!mainFrame || view != webView || !ChatChannel.isChatOrigin(origin.toString())
                            || !ChatChannel.isChatUrl(view.getUrl())
                            || message.getType() != WebMessageCompat.TYPE_STRING) return;
                    String value = message.getData();
                    if (value == null || value.length() > 80 || listener == null) return;
                    try {
                        if (value.startsWith("theme:")) {
                            themeColor = getColorFromWeb(value.substring(6), "theme");
                            listener.onThemeColorChange();
                        } else if (value.startsWith("page:")) {
                            underPageBackgroundColor = getColorFromWeb(value.substring(5), "underPage");
                            listener.onUnderPageBackgroundColorChange();
                        }
                    } catch (IllegalArgumentException invalidColor) {
                        // Ignore malformed CSS values.
                    }
                });
        WebViewCompat.addDocumentStartJavaScript(webView, """
                (() => {
                    if (window !== window.top || !window.neronColors) return;
                    document.addEventListener('DOMContentLoaded', () => {
                        let previousTheme, previousPage;
                        const update = () => {
                            const theme = document.querySelector('meta[name="theme-color"]')?.content || '';
                            const background = el => el && getComputedStyle(el).backgroundColor;
                            const body = background(document.body);
                            const page = body && body !== 'rgba(0, 0, 0, 0)' ? body : background(document.documentElement);
                            if (theme !== previousTheme) neronColors.postMessage('theme:' + theme);
                            if (page !== previousPage) neronColors.postMessage('page:' + page);
                            previousTheme = theme;
                            previousPage = page;
                        };
                        new MutationObserver(update).observe(document.documentElement, {
                            attributes: true, attributeFilter: ['content', 'style'], childList: true, subtree: true
                        });
                        update();
                    }, { once: true });
                })();
                """, origins);
    }

    public int getColorFromWeb(String value, String type) {
        String color = value.replace("\"", "");
        if (color.startsWith("#")) {
            return Color.parseColor(color);
        }

        Matcher matcherRGB = Pattern.compile("rgb\\((\\d+),\\s*(\\d+),\\s*(\\d+)\\)").matcher(color);
        Matcher matcherRGBA = Pattern.compile("rgba\\((\\d+),\\s*(\\d+),\\s*(\\d+),\\s*(\\d+(\\.\\d+)?)\\)").matcher(color);
        Matcher matcherHSL = Pattern.compile("hsl\\((\\d+),\\s*(\\d+%),\\s*(\\d+%)\\)").matcher(color);
        Matcher matcherHSLA = Pattern.compile("hsla\\((\\d+),\\s*(\\d+%),\\s*(\\d+%),\\s*(\\d+(\\.\\d+)?)\\)").matcher(color);

        if (matcherRGB.matches()) {
            return Color.rgb(Integer.parseInt(matcherRGB.group(1)), Integer.parseInt(matcherRGB.group(2)), Integer.parseInt(matcherRGB.group(3)));
        } else if (matcherRGBA.matches()) {
            return Color.argb((int) (Float.parseFloat(matcherRGBA.group(4)) * 255), Integer.parseInt(matcherRGBA.group(1)), Integer.parseInt(matcherRGBA.group(2)), Integer.parseInt(matcherRGBA.group(3)));
        }
        else if (matcherHSL.matches()) {
            String[] hslValues = color.replaceAll("[^0-9,]", "").split(",");
            float h = Float.parseFloat(hslValues[0]);
            float s = Float.parseFloat(hslValues[1]) / 100;
            float l = Float.parseFloat(hslValues[2]) / 100;
            float[] hsl = {h, s, l};
            return ColorUtils.HSLToColor(hsl);
        }
        else if (matcherHSLA.matches()) {
            String[] hslValues = color.replaceAll("[^0-9,]", "").split(",");
            float h = Float.parseFloat(hslValues[0]);
            float s = Float.parseFloat(hslValues[1]) / 100;
            float l = Float.parseFloat(hslValues[2]) / 100;
            float a = Float.parseFloat(hslValues[3]) / 100;
            float[] hsla = {h, s, l, a};
            return ColorUtils.HSLToColor(hsla);
        }
        if (type.equals("theme")) {
            return Color.TRANSPARENT;
        }
        return Color.WHITE;
    }
}
