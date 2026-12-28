# Keep entry points declared in AndroidManifest.xml
-keep class id.ajian.browser.MainActivity { *; }
-keep class id.ajian.browser.MediaPlaybackService { *; }

# Keep AndroidX WebKit boundary interfaces used via Chromium WebView
-keep class org.chromium.support_lib_boundary.** { *; }
-dontwarn org.chromium.support_lib_boundary.**
