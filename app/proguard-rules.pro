# Keep the methods the web page calls through the JavaScript bridge.
-keepclassmembers class com.bizpos.app.MainActivity$NativeBridge {
    @android.webkit.JavascriptInterface <methods>;
}
