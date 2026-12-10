package com.example.glasslyrics

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.view.View
import android.widget.RemoteViews

class MusicListenerService : NotificationListenerService() {

    private val handler = Handler(Looper.getMainLooper())
    private val tickRunnable = Runnable { tick() }
    private var controller: MediaController? = null
    private var trackKey = ""
    private var lastIdx = -2

    private val sessionManager by lazy { getSystemService(MEDIA_SESSION_SERVICE) as MediaSessionManager }
    private val listenerComponent by lazy { ComponentName(this, MusicListenerService::class.java) }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = loadTrack()
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            syncState(state)
            tick()
            LyricsState.onChanged?.invoke()
        }
    }

    private val sessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { pick(it) }

    override fun onListenerConnected() {
        LyricsState.onSettingsChanged = { renderNow() }
        sessionManager.addOnActiveSessionsChangedListener(sessionsListener, listenerComponent)
        pick(sessionManager.getActiveSessions(listenerComponent))
    }

    override fun onListenerDisconnected() {
        LyricsState.onSettingsChanged = null
        sessionManager.removeOnActiveSessionsChangedListener(sessionsListener)
        controller?.unregisterCallback(callback)
        handler.removeCallbacks(tickRunnable)
    }

    private fun pick(list: List<MediaController>?) {
        controller?.unregisterCallback(callback)
        controller = list?.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: list?.firstOrNull()
        controller?.registerCallback(callback, handler)
        loadTrack()
    }

    private fun syncState(s: PlaybackState?) {
        val st = LyricsState
        st.playing = s?.state == PlaybackState.STATE_PLAYING
        st.basePos = s?.position ?: 0L
        st.baseTime = s?.lastPositionUpdateTime ?: SystemClock.elapsedRealtime()
        st.speed = s?.playbackSpeed ?: 1f
    }

    private fun loadTrack() {
        val st = LyricsState
        val m = controller?.metadata
        if (m == null) {
            st.title = ""; st.artist = ""; st.art = null
            st.lines = emptyList(); st.loading = false; st.version++
            trackKey = ""; lastIdx = -2
            syncState(controller?.playbackState)
            tick()
            st.onChanged?.invoke()
            return
        }
        val newTitle = m.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
        val newArtist = m.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: m.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: ""
        st.title = newTitle
        st.artist = newArtist
        st.art = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: m.getBitmap(MediaMetadata.METADATA_KEY_ART)

        val key = "$newArtist|$newTitle"
        if (key != trackKey) {
            trackKey = key
            st.lines = emptyList()
            st.loading = true
            st.version++
            lastIdx = -2
            Thread {
                val fetched = LyricsRepo.fetch(newArtist, newTitle)
                handler.post {
                    if (trackKey == key) {
                        st.lines = fetched
                        st.loading = false
                        st.version++
                        lastIdx = -2
                        tick()
                        st.onChanged?.invoke()
                    }
                }
            }.start()
        }
        syncState(controller?.playbackState)
        tick()
        st.onChanged?.invoke()
    }

    private fun tick() {
        handler.removeCallbacks(tickRunnable)
        val st = LyricsState
        val pos = st.position()
        val idx = st.indexAt(pos)
        val changed = idx != lastIdx
        lastIdx = idx

        render(idx, changed && idx >= 0)
        if (changed && idx >= 0) {
            // small "jump" effect: draw the new line big, then settle back
            handler.postDelayed({ if (lastIdx == idx) render(idx, false) }, 220)
        }

        if (st.playing && idx + 1 < st.lines.size) {
            val wait = (st.lines[idx + 1].timeMs - pos).coerceIn(200L, 5000L)
            handler.postDelayed(tickRunnable, wait)
        }
    }

    private fun renderNow() {
        val st = LyricsState
        render(st.indexAt(st.position()), false)
    }

    private fun buildLyrics(idx: Int, pop: Boolean, color: Int): CharSequence {
        val st = LyricsState
        if (st.lines.isEmpty()) {
            val msg = when {
                st.title.isEmpty() -> "Play a song to see lyrics"
                st.loading -> "Loading lyrics…"
                else -> "No synced lyrics found"
            }
            return SpannableString(msg).apply {
                setSpan(ForegroundColorSpan(color), 0, msg.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        val sb = SpannableStringBuilder()
        val from = maxOf(0, idx - 1)
        val to = minOf(st.lines.size - 1, maxOf(idx, 0) + 5)
        for (i in from..to) {
            val text = st.lines[i].text.ifBlank { "♪" }
            val start = sb.length
            sb.append(text)
            val end = sb.length
            val alpha = when {
                i == idx -> 255
                i < idx -> 70
                i == idx + 1 -> 150
                else -> 95
            }
            sb.setSpan(ForegroundColorSpan(Color.argb(alpha, r, g, b)), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (i == idx) {
                sb.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(RelativeSizeSpan(if (pop) 1.3f else 1.15f), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            if (i < to) sb.append("\n")
        }
        return sb
    }

    private fun render(idx: Int, pop: Boolean) {
        val st = LyricsState
        val color = Prefs.color(this)
        val onlyLyrics = Prefs.onlyLyrics(this)

        val views = RemoteViews(packageName, R.layout.widget_lyrics)
        views.setViewVisibility(R.id.header, if (onlyLyrics) View.GONE else View.VISIBLE)
        views.setTextViewText(R.id.title, st.title.ifEmpty { "Glass Lyrics" })
        views.setTextViewText(R.id.artist, st.artist)
        views.setTextViewText(R.id.lyric, buildLyrics(idx, pop, color))
        val cover = st.art
        if (cover != null) {
            views.setImageViewBitmap(R.id.art, Bitmap.createScaledBitmap(cover, 128, 128, true))
        } else {
            views.setImageViewResource(R.id.art, android.R.drawable.ic_media_play)
        }
        AppWidgetManager.getInstance(this)
            .updateAppWidget(ComponentName(this, LyricWidget::class.java), views)
    }

    override fun onDestroy() {
        handler.removeCallbacks(tickRunnable)
        LyricsState.onSettingsChanged = null
        super.onDestroy()
    }
}
