# Cầu nối JavaScript của WebView (OpenSheetMusicDisplay) gọi các hàm này theo tên.
-keepclassmembers class com.example.pianoapp.ui.player.SheetBridge {
    @android.webkit.JavascriptInterface <methods>;
}
