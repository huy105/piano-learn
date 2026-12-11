package com.example.pianoapp.ui.player

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONArray
import org.json.JSONObject

/** Nhận callback từ JavaScript (chạy trên thread của WebView) rồi chuyển về main thread. */
class SheetBridge(
    private val onReady: () -> Unit,
    private val onLoaded: (Int) -> Unit,
    private val onError: (String) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface fun onReady() { main.post { onReady.invoke() } }
    @JavascriptInterface fun onLoaded(stepCount: Int) { main.post { onLoaded.invoke(stepCount) } }
    @JavascriptInterface fun onError(message: String) { main.post { onError.invoke(message) } }
}

/**
 * Sheet nhạc khuông đôi vẽ bằng OpenSheetMusicDisplay trong WebView (chạy offline từ assets).
 *
 * @param cursorIndex vị trí con trỏ (index trong `Score.cursorBeats`)
 * @param noteColors màu cho các nốt dưới con trỏ, theo số MIDI
 * @param dimmedStaves các khuông bị làm mờ (tay không luyện)
 * @param resetKey đổi giá trị để xoá hết màu đã tô (khi chơi lại)
 * @param showMeasureNumbers hiện số ô nhịp trên sheet
 * @param showFingerings hiện số ngón tay (nếu file có ghi)
 * @param onLoaded số bước con trỏ OSMD đếm được (để kiểm tra khớp với engine)
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SheetView(
    musicXml: String,
    cursorIndex: Int,
    noteColors: Map<Int, Color>,
    dimmedStaves: List<Int>,
    correctColor: Color,
    cursorColor: Color,
    resetKey: Int,
    showMeasureNumbers: Boolean,
    showFingerings: Boolean,
    onLoaded: (Int) -> Unit,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var pageReady by remember { mutableStateOf(false) }
    var scoreLoaded by remember { mutableStateOf(false) }
    val latestOnLoaded by rememberUpdatedState(onLoaded)
    val latestOnError by rememberUpdatedState(onError)

    val webView = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.allowFileAccess = true
            settings.domStorageEnabled = false
            settings.builtInZoomControls = false
            webViewClient = WebViewClient()
            addJavascriptInterface(
                SheetBridge(
                    onReady = { pageReady = true },
                    onLoaded = { count -> scoreLoaded = true; latestOnLoaded(count) },
                    onError = { msg -> Log.e("SheetView", msg); latestOnError(msg) },
                ),
                "Android",
            )
            loadUrl("file:///android_asset/osmd/index.html")
        }
    }

    DisposableEffect(webView) {
        onDispose {
            webView.removeJavascriptInterface("Android")
            webView.destroy()
        }
    }

    fun js(code: String) = webView.evaluateJavascript(code, null)

    // Đặt trước khi load để lần vẽ đầu đã đúng; đổi khi đang xem thì sheet vẽ lại, giữ vị trí con trỏ
    LaunchedEffect(pageReady, showMeasureNumbers, showFingerings) {
        if (!pageReady) return@LaunchedEffect
        val json = JSONObject().put("measureNumbers", showMeasureNumbers).put("fingerings", showFingerings)
        js("pianoSheet.setDisplayOptions(${JSONObject.quote(json.toString())})")
    }
    LaunchedEffect(pageReady, musicXml) {
        if (!pageReady) return@LaunchedEffect
        scoreLoaded = false
        js("pianoSheet.setCorrectColor(${JSONObject.quote(correctColor.hex())})")
        js("pianoSheet.setCursorColor(${JSONObject.quote(cursorColor.hex())})")
        js("pianoSheet.load(${JSONObject.quote(musicXml)})")
    }
    LaunchedEffect(scoreLoaded, dimmedStaves) {
        if (scoreLoaded) js("pianoSheet.setDimmedStaves(${JSONObject.quote(JSONArray(dimmedStaves).toString())})")
    }
    LaunchedEffect(scoreLoaded, resetKey) {
        if (scoreLoaded) js("pianoSheet.clearColors()")
    }
    LaunchedEffect(scoreLoaded, cursorIndex) {
        if (scoreLoaded) js("pianoSheet.goTo($cursorIndex)")
    }
    LaunchedEffect(scoreLoaded, cursorIndex, noteColors) {
        if (!scoreLoaded) return@LaunchedEffect
        val json = JSONObject().apply { noteColors.forEach { (pitch, color) -> put(pitch.toString(), color.hex()) } }
        js("pianoSheet.colorNotes(${JSONObject.quote(json.toString())})")
    }

    AndroidView(factory = { webView }, modifier = modifier)
}

private fun Color.hex(): String = String.format("#%06X", toArgb() and 0xFFFFFF)
