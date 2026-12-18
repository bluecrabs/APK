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
                val doc = Jsoup.connect("https://teleportal.ua/ru/live-channels")
                    .userAgent("Mozilla/5.0 (Linux; Android 10; Android TV) AppleWebKit/537.36 Chrome/120 Safari/537.36")
                    .timeout(15000)
                    .followRedirects(true)
                    .get()
                val items = LinkedHashMap<String, String>()
                doc.select("a[href]").forEach { link ->
                    val href = link.absUrl("href")
                    val title = link.text().trim()
                    if (href.startsWith("https://teleportal.ua/ru/live/") &&
                        title.isNotBlank() && !href.endsWith("/ru/live-channels")) {
                        items.putIfAbsent(href, title)
                    }
                }
                main.post {
                    channelContainer.removeAllViews()
                    if (items.isEmpty()) {
                        status.text = "Каталог пока недоступен или сайт изменил разметку."
                        channelContainer.addView(TextView(this).apply {
                            text = "Не удалось получить список автоматически. Откройте официальный сайт ниже — доступность страниц зависит от региона и самого сервиса."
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
                    status.text = "Не удалось загрузить каталог: проверьте интернет."
                    channelContainer.removeAllViews()
                    channelContainer.addView(TextView(this).apply {
                        text = "Ошибка загрузки. Можно открыть сайт напрямую или повторить попытку."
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
