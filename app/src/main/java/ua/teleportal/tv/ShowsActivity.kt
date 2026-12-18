package ua.teleportal.tv

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class ShowsActivity : Activity() {
    private val bg = Color.rgb(16, 19, 27)
    private val panel = Color.rgb(27, 36, 52)
    private val accent = Color.rgb(86, 180, 255)

    private data class Genre(val title: String, val slug: String, val count: Int)

    private val genres = listOf(
        Genre("Реалити", "realiti", 35),
        Genre("Юмор", "gumor", 19),
        Genre("Игры", "igry", 19),
        Genre("Семья и социальные истории", "simya-ta-sotsialni-istoriyi", 16),
        Genre("Отношения и знакомства", "stosunky-ta-znaiomstvo", 14),
        Genre("Кулинарные шоу", "kulinarni-shou", 11),
        Genre("Расследования", "rozsliduvannya", 11),
        Genre("Викторины", "viktoriny", 10),
        Genre("Ток-шоу", "tokshou", 9),
        Genre("Приключения", "prygody", 9),
        Genre("Путешествия", "podorozhi", 9),
        Genre("Мода и трансформации", "moda-ta-transformatsiyi", 5),
        Genre("Талант-шоу", "talant-shou", 5),
        Genre("Мистика", "mistyka", 2),
        Genre("Документальные циклы", "dokumentalni-tsykly", 2),
        Genre("Спецпроекты", "spetsproyekty", 2)
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg

        val page = ScrollView(this).apply { isFillViewport = true }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 24, 36, 28)
            setBackgroundColor(bg)
        }
        page.addView(root)
        setContentView(page)

        root.addView(TextView(this).apply {
            text = "TELEPORTAL  TV  •  ШОУ"
            textSize = 27f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        })
        root.addView(TextView(this).apply {
            text = "Каталог шоу • жанры и передачи"
            textSize = 16f
            setTextColor(Color.LTGRAY)
            setPadding(0, 8, 0, 18)
        })

        addButton(root, "Все шоу • 104 передачи") {
            openPage("https://teleportal.ua/ru/show")
        }
        root.addView(TextView(this).apply {
            text = "ЖАНРЫ"
            textSize = 15f
            setTextColor(accent)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 20, 0, 10)
        })

        genres.forEach { genre ->
            addButton(root, "${genre.title}  •  ${genre.count}") {
                openPage("https://teleportal.ua/ru/show/${genre.slug}")
            }
        }
        root.addView(TextView(this).apply {
            text = "Категории открываются на официальном Teleportal. Для возврата нажмите Назад на пульте."
            textSize = 13f
            setTextColor(Color.LTGRAY)
            setPadding(0, 14, 0, 0)
        })
        root.isFocusableInTouchMode = true
        root.requestFocus()
    }

    private fun addButton(parent: LinearLayout, title: String, action: () -> Unit) {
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
        lp.bottomMargin = 7
        parent.addView(button, lp)
    }

    private fun openPage(url: String) {
        startActivity(Intent(this, ChannelWebActivity::class.java).putExtra(ChannelWebActivity.EXTRA_URL, url))
    }
}
