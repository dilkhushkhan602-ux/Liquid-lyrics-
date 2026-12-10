package com.example.glasslyrics

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.core.graphics.ColorUtils

class MainActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var root: LinearLayout
    private lateinit var artView: ImageView
    private lateinit var titleView: TextView
    private lateinit var artistView: TextView
    private lateinit var accessBtn: Button
    private lateinit var settingsPanel: LinearLayout
    private lateinit var swatchRow: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var lyricsBox: LinearLayout

    private val lineViews = mutableListOf<TextView>()
    private var shownVersion = -1
    private var curIdx = -2

    private val matchParent = ViewGroup.LayoutParams.MATCH_PARENT
    private val wrapContent = ViewGroup.LayoutParams.WRAP_CONTENT

    private val swatchColors = intArrayOf(
        Color.WHITE,
        0xFFFFD54F.toInt(),
        0xFFFF80AB.toInt(),
        0xFF80D8FF.toInt(),
        0xFFB9F6CA.toInt(),
        0xFFFFAB91.toInt()
    )

    private val loop = object : Runnable {
        override fun run() {
            updateHighlight()
            handler.postDelayed(this, 120)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(8))
        }

        // ---- header: album art, title, artist, settings button
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        artView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(0x33FFFFFF)
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(14).toFloat())
                }
            }
            clipToOutline = true
        }
        header.addView(artView, LinearLayout.LayoutParams(dp(64), dp(64)))

        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, dp(8), 0)
        }
        titleView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        artistView = TextView(this).apply {
            setTextColor(0xB3FFFFFF.toInt())
            textSize = 14f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        texts.addView(titleView)
        texts.addView(artistView)
        header.addView(texts, LinearLayout.LayoutParams(0, wrapContent, 1f))

        val gear = TextView(this).apply {
            text = "⚙"
            textSize = 26f
            setTextColor(Color.WHITE)
            setPadding(dp(10), dp(6), dp(6), dp(6))
            setOnClickListener {
                settingsPanel.visibility =
                    if (settingsPanel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
        }
        header.addView(gear)
        root.addView(header)

        // ---- permission button (hidden once access is allowed)
        accessBtn = Button(this).apply {
            text = "Allow notification access (needed for lyrics)"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        }
        root.addView(accessBtn)

        // ---- settings panel
        settingsPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                setColor(0x26FFFFFF)
                cornerRadius = dp(18).toFloat()
            }
        }
        settingsPanel.addView(TextView(this).apply {
            text = "Lyrics colour"
            setTextColor(Color.WHITE)
            textSize = 14f
        })
        swatchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(8))
        }
        settingsPanel.addView(swatchRow)
        settingsPanel.addView(Switch(this).apply {
            text = "Widget: only lyrics (hide album art & song info)"
            setTextColor(Color.WHITE)
            isChecked = Prefs.onlyLyrics(this@MainActivity)
            setOnCheckedChangeListener { _, checked ->
                Prefs.setOnlyLyrics(this@MainActivity, checked)
                LyricsState.onSettingsChanged?.invoke()
            }
        })
        root.addView(settingsPanel, LinearLayout.LayoutParams(matchParent, wrapContent).apply {
            topMargin = dp(12)
        })

        // ---- lyrics list
        lyricsBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(120), dp(36), dp(160))
        }
        scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(lyricsBox)
        }
        root.addView(scroll, LinearLayout.LayoutParams(matchParent, 0, 1f).apply {
            topMargin = dp(8)
        })

        setContentView(root)
        buildSwatches()
    }

    override fun onResume() {
        super.onResume()
        LyricsState.onChanged = { syncUi() }
        syncUi()
        handler.post(loop)
    }

    override fun onPause() {
        LyricsState.onChanged = null
        handler.removeCallbacks(loop)
        super.onPause()
    }

    private fun hasAccess(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            ?: return false
        return flat.contains(packageName)
    }

    private fun buildSwatches() {
        swatchRow.removeAllViews()
        val chosen = Prefs.color(this)
        for (c in swatchColors) {
            val v = View(this)
            v.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(c)
                if (c == chosen) setStroke(dp(4), 0xFF7C4DFF.toInt()) else setStroke(dp(2), 0x55FFFFFF)
            }
            v.setOnClickListener {
                Prefs.setColor(this, c)
                buildSwatches()
                applyLineColors()
                LyricsState.onSettingsChanged?.invoke()
            }
            swatchRow.addView(v, LinearLayout.LayoutParams(dp(38), dp(38)).apply {
                rightMargin = dp(12)
            })
        }
    }

    private fun applyLineColors() {
        if (lineViews.isEmpty()) {
            rebuildLines()
        } else {
            val c = Prefs.color(this)
            for (v in lineViews) v.setTextColor(c)
        }
    }

    private fun applyBackground(art: Bitmap?) {
        val base = if (art != null) {
            Bitmap.createScaledBitmap(art, 1, 1, true).getPixel(0, 0) or 0xFF000000.toInt()
        } else {
            0xFF3A2E5C.toInt()
        }
        val top = ColorUtils.blendARGB(base, Color.BLACK, 0.5f)
        val bottom = 0xFF0B0910.toInt()
        root.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom))
        window.statusBarColor = top
        window.navigationBarColor = bottom
    }

    private fun syncUi() {
        val st = LyricsState
        titleView.text = st.title.ifEmpty { "Glass Lyrics" }
        artistView.text = if (st.title.isEmpty()) "Play a song in any music app" else st.artist
        artView.setImageBitmap(st.art)
        artView.visibility = if (st.art != null) View.VISIBLE else View.GONE
        applyBackground(st.art)
        accessBtn.visibility = if (hasAccess()) View.GONE else View.VISIBLE
        if (shownVersion != st.version) rebuildLines()
    }

    private fun rebuildLines() {
        val st = LyricsState
        shownVersion = st.version
        curIdx = -2
        lyricsBox.removeAllViews()
        lineViews.clear()
        val color = Prefs.color(this)

        if (st.lines.isEmpty()) {
            val msg = when {
                st.title.isEmpty() -> "Play a song in any music app.\nIts lyrics will appear here."
                st.loading -> "Loading lyrics…"
                else -> "No synced lyrics found for this song."
            }
            lyricsBox.addView(TextView(this).apply {
                text = msg
                setTextColor(color)
                textSize = 20f
                alpha = 0.7f
            })
            return
        }

        for (line in st.lines) {
            val tv = TextView(this).apply {
                text = line.text.ifBlank { "♪" }
                setTextColor(color)
                textSize = 26f
                typeface = Typeface.DEFAULT_BOLD
                alpha = 0.4f
                setPadding(0, dp(10), 0, dp(10))
            }
            lyricsBox.addView(tv)
            lineViews.add(tv)
        }
        scroll.post { updateHighlight() }
    }

    private fun updateHighlight() {
        if (lineViews.isEmpty()) return
        val st = LyricsState
        val idx = st.indexAt(st.position())
        if (idx == curIdx) return
        curIdx = idx

        for (i in lineViews.indices) {
            val v = lineViews[i]
            val dimAlpha = if (i < idx) 0.3f else 0.45f
            if (i == idx) {
                // the current line "jumps": grows + lifts up, then bounces back
                v.pivotX = 0f
                v.pivotY = v.height / 2f
                v.animate().alpha(1f).scaleX(1.05f).scaleY(1.05f)
                    .translationY(-dp(8).toFloat())
                    .setDuration(140)
                    .setInterpolator(DecelerateInterpolator())
                    .withEndAction {
                        v.animate().scaleX(1f).scaleY(1f).translationY(0f)
                            .setDuration(300)
                            .setInterpolator(OvershootInterpolator(3f))
                            .start()
                    }.start()
            } else if (Math.abs(i - idx) > 4) {
                v.animate().cancel()
                v.alpha = dimAlpha
                v.scaleX = 1f
                v.scaleY = 1f
                v.translationY = 0f
            } else {
                v.animate().alpha(dimAlpha).scaleX(1f).scaleY(1f).translationY(0f)
                    .setDuration(220)
                    .setInterpolator(AccelerateDecelerateInterpolator())
                    .start()
            }
        }
        if (idx >= 0) centerOn(lineViews[idx])
    }

    private fun centerOn(v: View) {
        val target = v.top + v.height / 2 - scroll.height / 2
        scroll.smoothScrollTo(0, maxOf(0, target))
    }
}
