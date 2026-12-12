package app.focus.personal.ui

import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

@Composable
actual fun MyWebView(url: String, modifier: Modifier, onProgress: (Float) -> Unit, onTitle: (String) -> Unit) {
    val currentOnProgress by rememberUpdatedState(onProgress)
    val currentOnTitle by rememberUpdatedState(onTitle)

    AndroidView(
        factory = { context ->
            WebView(context).apply {
                webViewClient = WebViewClient()
                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        currentOnProgress(newProgress / 100f)
                    }

                    override fun onReceivedTitle(view: WebView?, title: String?) {
                        title?.takeIf { it.isNotBlank() }?.let(currentOnTitle)
                    }
                }
                settings.javaScriptEnabled = true
            }
        },
        // update は factory の直後にも呼ばれるため、読み込みはここだけで行う。
        // 再コンポーズで同じ URL を読み直さないよう、最後に読み込んだ URL を tag に覚えておく
        update = { webView ->
            if (webView.tag != url) {
                webView.tag = url
                webView.loadUrl(url)
            }
        },
        modifier = modifier,
    )
}
