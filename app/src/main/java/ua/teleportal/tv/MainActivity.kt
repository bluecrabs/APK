package ua.teleportal.tv

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONArray
import org.jsoup.Jsoup
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val bg = Color.rgb(16, 19, 27)
    private val panel = Color.rgb(27, 36, 52)
    private val accent = Color.rgb(86, 180, 255)
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var root: LinearLayout
    private lateinit var status: TextView
    private lateinit var urlInput: EditText
    private lateinit var channelContainer: LinearLayout
    private var catalogWebView: WebView? = null
    private var catalogFallbackTried = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        buildHome()
        loadLiveCatalog()
    }

    private fun buildHome() {
        val page = ScrollView(this).apply { isFillViewport = true }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(44, 28, 44, 32)
            setBackgroundColor(bg)
        }
        page.addView(root)
        setContentView(page)

        root.addView(TextView(this).apply {
            text = "TELEPORTAL  TV"
            textSize = 30f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        })

        status = TextView(this).apply {
            text = "Версия 0.2.0 • Каталог загружается…"
            textSize = 16f
            setTextColor(Color.LTGRAY)
            setPadding(0, 8, 0, 18)
        }
        root.addView(status)

        addSectionTitle("ПРЯМОЙ ЭФИР TELEPORTAL")
        channelContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(channelContainer)
        addMenuButton("Обновить список каналов") { loadLiveCatalog() }

        addSectionTitle("HLS-ПЛЕЕР")
        urlInput = EditText(this).apply {
            hint = "Вставьте свою HLS-ссылку (.m3u8)"
            setHintTextColor(Color.LTGRAY)
            setTextColor(Color.WHITE)
            textSize = 16f
            setSingleLine(true)
            setSelectAllOnFocus(true)
            isFocusable = true
            isFocusableInTouchMode = true
        }
        root.addView(urlInput, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        addMenuButton("Воспроизвести HLS-ссылку") {
            val url = urlInput.text.toString().trim()
            if (url.startsWith("https://") || url.startsWith("http://")) {
                openPlayer(url)
            } else {
                Toast.makeText(this, "Введите корректную http(s) HLS-ссылку", Toast.LENGTH_LONG).show()
                urlInput.requestFocus()
            }
        }
        addMenuButton("Проверить плеер на демо-видео") {
            openPlayer("https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8")
        }

        addSectionTitle("ОФИЦИАЛЬНЫЙ САЙТ")
        addMenuButton("Открыть Teleportal") {
            openChannelPage("https://teleportal.ua/ru/live-channels")
        }

        root.isFocusableInTouchMode = true
        root.requestFocus()
    }

    private fun loadLiveCatalog() {
        status.text = "Загружаем каталог Teleportal…"
        catalogFallbackTried = false
        channelContainer.removeAllViews()
        channelContainer.addView(TextView(this).apply {
            text = "Открываем страницу и считываем готовый каталог…"
            setTextColor(Color.LTGRAY)
            textSize = 15f
        })
        catalogWebView?.let { old ->
            (old.parent as? android.view.ViewGroup)?.removeView(old)
            old.stopLoading()
            old.destroy()
        }
        val browser = WebView(this).apply {
            visibility = View.INVISIBLE
            isFocusable = false
            isFocusableInTouchMode = false
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = false
            settings.userAgentString = "Mozilla/5.0 (Linux; Android 10; Android TV) AppleWebKit/537.36 Chrome/120 Safari/537.36"
            addJavascriptInterface(object {
                @JavascriptInterface
                fun onCatalog(json: String) {
                    main.post {
                        val items = LinkedHashMap<String, String>()
                        try {
                            val array = JSONArray(json)
                            for (i in 0 until array.length()) {
                                val item = array.optJSONObject(i) ?: continue
                                val url = item.optString("url").trim()
                                val uri = android.net.Uri.parse(url)
                                val host = uri.host.orEmpty()
                                val path = uri.path.orEmpty()
                                if (!host.endsWith("teleportal.ua") ||
                                    !path.matches(Regex("/(ru|ua)/live/[A-Za-z0-9._~-]+")) ||
                                    path.endsWith("/live-channels")) continue
                                val rawTitle = item.optString("title").replace(Regex("\\s+"), " ").trim()
                                val slug = path.substringAfterLast("/")
                                val title = rawTitle.ifBlank {
                                    slug.split("-", "_").joinToString(" ") { part ->
                                        part.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                                    }
                                }
                                if (title.isNotBlank()) items.putIfAbsent(url, title)
                            }
                        } catch (_: Exception) { }
                        channelContainer.removeAllViews()
                        if (items.isEmpty() && !catalogFallbackTried &&
                            catalogWebView?.url.orEmpty().contains("new-tp-ui.teleportal.ua")) {
                            catalogFallbackTried = true
                            status.text = "Проверяем альтернативный адрес каталога…"
                            catalogWebView?.loadUrl("https://teleportal.ua/ru/live-channels")
                            return@post
                        }
                        if (items.isEmpty()) {
                            status.text = "Страница открылась, но ссылки каталога не найдены."
                            channelContainer.addView(TextView(this@MainActivity).apply {
                                text = "Не удалось прочитать список из отображённой страницы. Нужен отдельный источник данных Teleportal."
                                setTextColor(Color.LTGRAY)
                                textSize = 15f
                            })
                        } else {
                            status.text = "Найдено страниц: ${items.size} • Android 9+"
                            items.forEach { (url, title) ->
                                addMenuButton(title, channelContainer) { openChannelPage(url) }
                            }
                        }
                    }
                }
            }, "TeleportalCatalog")
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    // Wait for the JavaScript-rendered catalogue before reading its links.
                    val script = """
                        (function() {
                          if (window.__tpCatalogPoll) clearInterval(window.__tpCatalogPoll);
                          let attempts = 0;
                          let sent = false;
                          function collect() {
                            if (sent) return;
                            attempts++;
                            const links = Array.from(document.querySelectorAll('a[href]'))
                              .map(a => ({
                                url: a.href,
                                title: (a.innerText || a.getAttribute('aria-label') ||
                                        a.getAttribute('title') ||
                                        (a.querySelector('img') && a.querySelector('img').alt) || '').trim()
                              }))
                              .filter(x => /teleportal\\.ua\\/(ru|ua)\\/live\\//i.test(x.url));
                            if (links.length > 0 || attempts >= 24) {
                              sent = true;
                              clearInterval(window.__tpCatalogPoll);
                              TeleportalCatalog.onCatalog(JSON.stringify(links));
                            }
                          }
                          collect();
                          window.__tpCatalogPoll = setInterval(collect, 500);
                        })();
                    """.trimIndent()
                    view.evaluateJavascript(script, null)
                }
            }
            loadUrl("https://new-tp-ui.teleportal.ua/ru/live-channels")
        }
        catalogWebView = browser
        root.addView(browser, LinearLayout.LayoutParams(1, 1))
    }

    private fun openChannelPage(url: String) {
        startActivity(Intent(this, ChannelWebActivity::class.java).putExtra(ChannelWebActivity.EXTRA_URL, url))
    }

    private fun openPlayer(url: String) {
        startActivity(Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_URL, url))
    }

    private fun addSectionTitle(title: String) {
        root.addView(TextView(this).apply {
            text = title
            textSize = 13f
            setTextColor(accent)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 18, 0, 10)
        })
    }

    private fun addMenuButton(title: String, parent: LinearLayout = root, action: () -> Unit) {
        val button = Button(this).apply {
            text = title
            textSize = 17f
            isAllCaps = false
            gravity = Gravity.CENTER_VERTICAL
            setTextColor(Color.WHITE)
            setBackgroundTintList(android.content.res.ColorStateList.valueOf(panel))
            setOnFocusChangeListener { view, focused ->
                view.setBackgroundTintList(android.content.res.ColorStateList.valueOf(if (focused) accent else panel))
                (view as Button).setTextColor(if (focused) Color.BLACK else Color.WHITE)
            }
            setOnClickListener { action() }
            isFocusable = true
            isFocusableInTouchMode = true
        }
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.bottomMargin = 8
        parent.addView(button, lp)
    }

    override fun onDestroy() {
        super.onDestroy()
        io.shutdown()
    }
}
