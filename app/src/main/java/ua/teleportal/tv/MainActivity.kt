package ua.teleportal.tv

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private val bg = Color.rgb(16, 19, 27)
    private val panel = Color.rgb(27, 36, 52)
    private val accent = Color.rgb(86, 180, 255)
    private lateinit var root: LinearLayout
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        buildHome()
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

        val brand = TextView(this).apply {
            text = "TELEPORTAL  TV"
            textSize = 30f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        root.addView(brand)

        status = TextView(this).apply {
            text = "Ваш телевизионный каталог"
            textSize = 16f
            setTextColor(Color.LTGRAY)
            setPadding(0, 8, 0, 24)
        }
        root.addView(status)

        addSectionTitle("РАЗДЕЛЫ")
        listOf("Прямой эфир", "Сериалы", "Шоу", "Фильмы", "Избранное", "История").forEachIndexed { index, title ->
            addMenuButton(title) {
                status.text = when (index) {
                    0 -> "Раздел прямого эфира выбран. Подключение каталога — следующий этап."
                    4 -> "Избранное появится в следующей версии."
                    5 -> "История просмотров появится в следующей версии."
                    else -> "Раздел «$title» выбран. Каталог будет подключён на следующем этапе."
                }
            }
        }

        addSectionTitle("СОСТОЯНИЕ")
        val note = TextView(this).apply {
            text = "Версия 0.1.0 • Android 9–10\nИнтерфейс-заготовка создан. Источники каталога и воспроизведение будут подключены после проверки доступного способа получения данных."
            textSize = 15f
            setTextColor(Color.rgb(190, 199, 212))
            setPadding(0, 8, 0, 18)
        }
        root.addView(note)
        root.isFocusableInTouchMode = true
        root.requestFocus()
    }

    private fun addSectionTitle(title: String) {
        root.addView(TextView(this).apply {
            text = title
            textSize = 13f
            setTextColor(accent)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 16, 0, 10)
        })
    }

    private fun addMenuButton(title: String, action: () -> Unit) {
        val button = Button(this).apply {
            text = title
            textSize = 18f
            isAllCaps = false
            gravity = Gravity.CENTER_VERTICAL
            setTextColor(Color.WHITE)
            setBackgroundTintList(android.content.res.ColorStateList.valueOf(panel))
            setOnFocusChangeListener { view, focused ->
                view.setBackgroundTintList(
                    android.content.res.ColorStateList.valueOf(if (focused) accent else panel)
                )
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
        root.addView(button, lp)
    }
}
