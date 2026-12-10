package com.example.glasslyrics

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock

/** Shared between the background service, the widget and the app screen. */
object LyricsState {
    var title = ""
    var artist = ""
    var art: Bitmap? = null
    var lines: List<LyricsRepo.Line> = emptyList()
    var loading = false
    var version = 0
    var playing = false
    var basePos = 0L
    var baseTime = 0L
    var speed = 1f
    var onChanged: (() -> Unit)? = null
    var onSettingsChanged: (() -> Unit)? = null

    fun position(): Long {
        if (!playing) return basePos
        return basePos + ((SystemClock.elapsedRealtime() - baseTime) * speed).toLong()
    }

    fun indexAt(pos: Long): Int {
        var idx = -1
        for (i in lines.indices) {
            if (lines[i].timeMs <= pos) idx = i else break
        }
        return idx
    }
}

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("glass", Context.MODE_PRIVATE)
    fun color(c: Context): Int = sp(c).getInt("color", Color.WHITE)
    fun setColor(c: Context, v: Int) = sp(c).edit().putInt("color", v).apply()
    fun onlyLyrics(c: Context): Boolean = sp(c).getBoolean("only", false)
    fun setOnlyLyrics(c: Context, v: Boolean) = sp(c).edit().putBoolean("only", v).apply()
}
