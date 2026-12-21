package ua.teleportal.tv

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private val bg = Color.rgb(8, 12, 25)
    private val panel = Color.rgb(20, 31, 53)
    private val accent = Color.rgb(20, 205, 235)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        val page = ScrollView(this).apply { isFillViewport = true }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(44, 36, 44, 32)
            setBackgroundColor(bg)
        }
        page.addView(root)
        setContentView(page)

        root.addView(TextView(this).apply {
            text = "TELEPORTAL TV"
            textSize = 32f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.06f
            gravity = Gravity.CENTER
        })
        root.addView(TextView(this).apply {
            text = "ТВОЙ МИР РАЗВЛЕЧЕНИЙ"
            textSize = 14f
            setTextColor(accent)
            letterSpacing = 0.16f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 6, 0, 28)
        })
        val grid = GridLayout(this).apply { columnCount = 2; useDefaultMargins = false }
        addHomeCard(grid, "ЭФИР", "Прямые телеканалы") {
            startActivity(Intent(this, LiveActivity::class.java))
        }
        addHomeCard(grid, "ШОУ", "Передачи, сезоны и серии") {
            startActivity(Intent(this, ShowsActivity::class.java))
        }
        root.addView(grid)
        root.isFocusableInTouchMode = true
        root.requestFocus()
    }

    private fun addHomeCard(parent: GridLayout, title: String, subtitle: String, action: () -> Unit) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(20, 24, 20, 24)
            setBackgroundColor(panel)
            isFocusable = true
            isFocusableInTouchMode = true
            setOnFocusChangeListener { v, focused ->
                v.setBackgroundColor(if (focused) accent else panel)
                for (i in 0 until (v as LinearLayout).childCount) {
                    (v.getChildAt(i) as? TextView)?.setTextColor(if (focused) Color.BLACK else Color.WHITE)
                }
            }
            setOnClickListener { action() }
        }
        card.addView(TextView(this).apply {
            text = title
            textSize = 26f
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        })
        card.addView(TextView(this).apply {
            text = subtitle
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(190, 205, 225))
            setPadding(0, 12, 0, 0)
        })
        val lp = GridLayout.LayoutParams(
            GridLayout.spec(GridLayout.UNDEFINED, 1f),
            GridLayout.spec(GridLayout.UNDEFINED, 1f)
        ).apply { width = 250; height = 250; setMargins(10, 10, 10, 10) }
        parent.addView(card, lp)
    }
}
