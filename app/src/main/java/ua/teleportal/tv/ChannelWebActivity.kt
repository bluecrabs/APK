package ua.teleportal.tv

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.content.Intent
import android.widget.FrameLayout
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class ChannelWebActivity : Activity() {
    private lateinit var webView: WebView
    private val mainHandler = Handler(Looper.getMainLooper())
    private val handoffStarted = AtomicBoolean(false)
    // shouldInterceptRequest runs off the UI thread: cache WebView properties beforehand.
    private var cachedUserAgent: String = ""
    private var pageReferer: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.getStringExtra(EXTRA_URL) ?: "https://teleportal.ua/ru/live-channels"
        pageReferer = url
        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            cachedUserAgent = settings.userAgentString
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                    val streamUrl = request.url.toString()
                    val path = request.url.path.orEmpty().lowercase(Locale.ROOT)
                    if (!path.endsWith(".m3u8") || !handoffStarted.compareAndSet(false, true)) {
                        return super.shouldInterceptRequest(view, request)
                    }

                    val headers = linkedMapOf<String, String>()
                    request.requestHeaders.forEach { (name, value) ->
                        if (name.equals("user-agent", true) ||
                            name.equals("referer", true) ||
                            name.equals("origin", true) ||
                            name.equals("authorization", true)) {
                            headers[name] = value
                        }
                    }
                    CookieManager.getInstance().getCookie(streamUrl)?.let { headers["Cookie"] = it }
                    headers.putIfAbsent("User-Agent", cachedUserAgent)
                    headers.putIfAbsent("Referer", pageReferer)

                    mainHandler.post {
                        if (!isFinishing && !isDestroyed) {
                            startActivity(Intent(this@ChannelWebActivity, PlayerActivity::class.java)
                                .putExtra(PlayerActivity.EXTRA_URL, streamUrl)
                                .putExtra("ua.teleportal.tv.HLS_HEADERS", JSONObject(headers).toString()))
                            finish()
                        }
                    }
                    // Stop the WebView copy; playback continues in the native Media3 player.
                    return WebResourceResponse(
                        "application/vnd.apple.mpegurl",
                        "UTF-8",
                        ByteArrayInputStream(ByteArray(0))
                    )
                }
            }
            loadUrl(url)
        }
        setContentView(FrameLayout(this).apply {
            addView(webView, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ))
        })
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.stopLoading()
            webView.destroy()
        }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URL = "ua.teleportal.tv.CHANNEL_URL"
    }
}
