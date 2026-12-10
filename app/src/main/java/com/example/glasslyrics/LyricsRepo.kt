package com.example.glasslyrics

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object LyricsRepo {
    data class Line(val timeMs: Long, val text: String)

    private val timeTag = Regex("""\[(\d+):(\d+(?:\.\d+)?)](.*)""")

    /** Fetches time-synced lyrics from LRCLIB (free). Must run off the main thread. */
    fun fetch(artist: String, title: String): List<Line> {
        return try {
            val a = URLEncoder.encode(artist, "UTF-8")
            val t = URLEncoder.encode(title, "UTF-8")
            val conn = URL("https://lrclib.net/api/get?artist_name=$a&track_name=$t")
                .openConnection() as HttpURLConnection
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("User-Agent", "GlassLyrics/0.1")
            if (conn.responseCode != 200) return emptyList()
            val body = conn.inputStream.bufferedReader().readText()
            parse(JSONObject(body).optString("syncedLyrics", ""))
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun parse(lrc: String): List<Line> =
        lrc.lines().mapNotNull { raw ->
            val m = timeTag.matchEntire(raw.trim()) ?: return@mapNotNull null
            val ms = ((m.groupValues[1].toLong() * 60 + m.groupValues[2].toDouble()) * 1000).toLong()
            Line(ms, m.groupValues[3].trim())
        }.sortedBy { it.timeMs }
}
