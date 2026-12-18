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
        status.text = "Загружаем публичный список страниц Teleportal…"
        channelContainer.removeAllViews()
        channelContainer.addView(TextView(this).apply {
            text = "Подождите, получаем каталог."
            setTextColor(Color.LTGRAY)
            textSize = 15f
        })
        io.execute {
            try {
                val sources = listOf(
                    "https://new-tp-ui.teleportal.ua/ru/live-channels",
                    "https://teleportal.ua/ru/live-channels"
                )
                val items = LinkedHashMap<String, String>()
                var lastError: Exception? = null

                for (source in sources) {
                    try {
                        val doc = Jsoup.connect(source)
                            .userAgent("Mozilla/5.0 (Linux; Android 10; Android TV) AppleWebKit/537.36 Chrome/120 Safari/537.36")
                            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                            .header("Accept-Language", "ru-RU,ru;q=0.9,uk;q=0.8,en;q=0.7")
                            .header("Referer", "https://teleportal.ua/")
                            .timeout(20000)
                            .followRedirects(true)
                            .get()

                        fun addCandidate(rawUrl: String, rawTitle: String) {
                            val href = rawUrl.trim()
                            val title = rawTitle.trim()
                            if (href.isBlank()) return
                            val absolute = when {
                                href.startsWith("http://") || href.startsWith("https://") -> href
                                href.startsWith("/") -> "https://new-tp-ui.teleportal.ua$href"
                                else -> return
                            }
                            val uri = android.net.Uri.parse(absolute)
                            val host = uri.host.orEmpty()
                            val path = uri.path.orEmpty()
                            if (!host.endsWith("teleportal.ua") ||
                                !path.matches(Regex("/(ru|ua)/live/[A-Za-z0-9._~-]+")) ||
                                path.endsWith("/live-channels")) return
                            val slug = path.substringAfterLast("/")
                            val label = title.ifBlank {
                                slug.split("-", "_").joinToString(" ") { part ->
                                    part.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                                }
                            }
                            if (label.isNotBlank()) items.putIfAbsent(absolute, label)
                        }

                        doc.select("a[href]").forEach { link ->
                            val title = link.text().trim()
                                .ifBlank { link.attr("aria-label").ifBlank { link.attr("title") } }
                                .ifBlank { link.selectFirst("img[alt]")?.attr("alt").orEmpty() }
                            addCandidate(link.absUrl("href"), title)
                        }

                        // Some versions render route data into inline JSON instead of ordinary anchors.
                        doc.select("script:not([src])").forEach { script ->
                            val body = script.data().ifBlank { script.html() }
                            Regex("""(?:https?:\\?/\\?/[^""']+)?\\?/(?:ru|ua)\\?/live\\?/([A-Za-z0-9._~-]+)""")
                                .findAll(body)
                                .forEach { match ->
                                    val slug = match.groupValues[1]
                                    addCandidate("/ru/live/$slug", "")
                                }
                        }

                        if (items.isNotEmpty()) break
                    } catch (e: Exception) {
                        lastError = e
                    }
                }

                main.post {
                    channelContainer.removeAllViews()
                    if (items.isEmpty()) {
                        status.text = if (lastError != null) {
                            "Не удалось загрузить каталог: ${lastError?.javaClass?.simpleName}"
                        } else {
                            "Сайт открылся, но список каналов не найден."
                        }
                        channelContainer.addView(TextView(this).apply {
                            text = "Попробуйте обновить список позже или открыть официальный сайт. Если сайт изменит структуру, парсер потребуется обновить."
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
            } catch (e: Exception) {
                main.post {
                    status.text = "Ошибка каталога: проверьте подключение к интернету."
                    channelContainer.removeAllViews()
                    channelContainer.addView(TextView(this).apply {
                        text = "Не удалось получить список. Можно открыть сайт напрямую или повторить попытку."
                        setTextColor(Color.LTGRAY)
                        textSize = 15f
                    })
                }
            }
        }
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
