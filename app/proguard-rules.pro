# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# WebView JavaScript bridges are looked up by their runtime method names.
-keepattributes *Annotation*
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.f2p.neron.classes.WebViewClientCustom$ff { *; }
-keep class com.f2p.neron.classes.WebViewClientCustom$themeColorInterface { *; }
-keep class com.f2p.neron.classes.WebViewClientCustom$underPageBackgroundColorInterface { *; }
-keep class com.f2p.neron.classes.controllers.MainFragment$JsInterface { *; }

# Shortcut data is populated by Gson using field names at runtime.
-keep class com.f2p.neron.classes.managers.ShortcutManager$ShortcutFormat { *; }

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile
