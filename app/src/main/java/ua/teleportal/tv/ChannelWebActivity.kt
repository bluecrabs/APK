package ua.teleportal.tv

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.content.Intent
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class ChannelWebActivity : Activity() {
    private lateinit var webView: WebView
    private lateinit var overlay: LinearLayout
    private val mainHandler = Handler(Looper.getMainLooper())
    private val handoffStarted = AtomicBoolean(false)
    private val unavailableShown = AtomicBoolean(false)
    // shouldInterceptRequest runs off the UI thread: cache WebView properties beforehand.
    private var cachedUserAgent: String = ""
    private var pageReferer: String = ""

    private val unavailableCheck = Runnable {
        if (!isFinishing && !isDestroyed && !handoffStarted.get()) {
            showUnavailable()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(8, 12, 25)
        window.navigationBarColor = Color.rgb(8, 12, 25)
        val url = intent.getStringExtra(EXTRA_URL) ?: "https://teleportal.ua/ru/live-channels"
        pageReferer = url

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(8, 12, 25))
        }
        webView = WebView(this).apply {
            // Keep the page alive to discover its HLS request, but never show the browser
            // frame or its controls while handing playback over to the native player.
            alpha = 0f
            isFocusable = false
            isFocusableInTouchMode = false
            setBackgroundColor(Color.rgb(8, 12, 25))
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
                            mainHandler.removeCallbacks(unavailableCheck)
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

                override fun onReceivedHttpError(
                    view: WebView,
                    request: WebResourceRequest,
                    errorResponse: WebResourceResponse
                ) {
                    super.onReceivedHttpError(view, request, errorResponse)
                    if (request.isForMainFrame &&
                        (errorResponse.statusCode == 404 || errorResponse.statusCode == 410)) {
                        mainHandler.post { showUnavailable() }
                    }
                }

                override fun onPageFinished(view: WebView, finishedUrl: String) {
                    super.onPageFinished(view, finishedUrl)
                    if (finishedUrl != pageReferer || handoffStarted.get()) return
                    // Some Teleportal pages return HTTP 200 even when an episode has no
                    // playable file. Check for an actual player/embed, not just page text.
                    view.postDelayed({
                        if (isFinishing || isDestroyed || handoffStarted.get()) return@postDelayed
                        view.evaluateJavascript(
                            "(function(){try{" +
                                "if(document.querySelector('video,iframe[src*=player],iframe[src*=video],iframe[src*=starlight]'))return 'yes';" +
                                "const ss=Array.from(document.querySelectorAll('script[type=application/ld+json]'));" +
                                "for(const s of ss){try{const j=JSON.parse(s.textContent);const a=Array.isArray(j)?j:(j['@graph']||[j]);" +
                                "if(a.some(x=>x&&String(x['@type']||'').toLowerCase().includes('videoobject')&&(x.embedUrl||x.contentUrl)))return 'yes';" +
                                "}catch(e){}}" +
                                "return 'no';}catch(e){return 'no';}})();"
                        ) { result ->
                            if (result == "\"yes\"") {
                                (this@ChannelWebActivity.overlay.getChildAt(0) as? TextView)?.text =
                                    "Подключаем видео…"
                                mainHandler.removeCallbacks(unavailableCheck)
                                mainHandler.postDelayed(unavailableCheck, 15000)
                            } else {
                                showUnavailable()
                            }
                        }
                    }, 2500)
                }
            }
            loadUrl(url)
        }

        overlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 36, 48, 36)
            setBackgroundColor(Color.rgb(8, 12, 25))
            addView(TextView(this@ChannelWebActivity).apply {
                tag = "message"
                text = "Подключаем видео…"
                textSize = 23f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            addView(TextView(this@ChannelWebActivity).apply {
                text = "Если серия отсутствует на сервере, здесь появится сообщение."
                textSize = 15f
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(170, 185, 205))
                setPadding(0, 14, 0, 0)
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            visibility = View.VISIBLE
        }
        root.addView(webView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        root.addView(overlay, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        setContentView(root)
    }

    private fun showUnavailable() {
        if (isFinishing || isDestroyed || handoffStarted.get() ||
            !unavailableShown.compareAndSet(false, true)) return
        mainHandler.removeCallbacks(unavailableCheck)
        overlay.removeAllViews()
        overlay.addView(TextView(this).apply {
            text = "Видео пока недоступно"
            textSize = 27f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        overlay.addView(TextView(this).apply {
            text = "На сервере Teleportal нет файла этой серии."
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(190, 205, 225))
            setPadding(0, 14, 0, 24)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        overlay.addView(TextView(this).apply {
            text = "← Назад"
            textSize = 19f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(20, 205, 235))
            isFocusable = true
            isFocusableInTouchMode = true
            setPadding(28, 18, 28, 18)
            setOnClickListener { finish() }
            requestFocus()
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { gravity = Gravity.CENTER })
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        finish()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(unavailableCheck)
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
