package com.example.glasslyrics

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.widget.RemoteViews

class MusicListenerService : NotificationListenerService() {

    private val handler = Handler(Looper.getMainLooper())
    private val tickRunnable = Runnable { tick() }
    private var controller: MediaController? = null
    private var lines: List<LyricsRepo.Line> = emptyList()
    private var trackKey = ""
    private var title = ""
    private var artist = ""
    private var art: Bitmap? = null

    private val sessionManager by lazy { getSystemService(MEDIA_SESSION_SERVICE) as MediaSessionManager }
    private val listenerComponent by lazy { ComponentName(this, MusicListenerService::class.java) }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = loadTrack()
        override fun onPlaybackStateChanged(state: PlaybackState?) = tick()
    }

    private val sessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { pick(it) }

    override fun onListenerConnected() {
        sessionManager.addOnActiveSessionsChangedListener(sessionsListener, listenerComponent)
        pick(sessionManager.getActiveSessions(listenerComponent))
    }

    override fun onListenerDisconnected() {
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

    private fun loadTrack() {
        val m = controller?.metadata
        if (m == null) {
            title = ""; artist = ""; art = null; lines = emptyList(); trackKey = ""
            tick()
            return
        }
        title = m.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
        artist = m.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: m.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: ""
        art = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: m.getBitmap(MediaMetadata.METADATA_KEY_ART)

        val key = "$artist|$title"
        if (key != trackKey) {
            trackKey = key
            lines = emptyList()
            Thread {
                val fetched = LyricsRepo.fetch(artist, title)
                handler.post {
                    if (trackKey == key) { lines = fetched; tick() }
                }
            }.start()
        }
        tick()
    }

    private fun currentPosition(s: PlaybackState?): Long {
        if (s == null) return 0
        if (s.state != PlaybackState.STATE_PLAYING) return s.position
        val elapsed = SystemClock.elapsedRealtime() - s.lastPositionUpdateTime
        return s.position + (elapsed * s.playbackSpeed).toLong()
    }

    private fun tick() {
        handler.removeCallbacks(tickRunnable)
        val state = controller?.playbackState
        val playing = state?.state == PlaybackState.STATE_PLAYING
        val pos = currentPosition(state)

        var idx = -1
        for (i in lines.indices) { if (lines[i].timeMs <= pos) idx = i else break }

        val text = when {
            lines.isEmpty() -> if (title.isEmpty()) "Play a song to see lyrics" else "No synced lyrics found"
            idx < 0 -> "♪"
            else -> lines[idx].text.ifBlank { "♪" }
        }
        render(text)

        if (playing && idx + 1 < lines.size) {
            val wait = (lines[idx + 1].timeMs - pos).coerceIn(200L, 5000L)
            handler.postDelayed(tickRunnable, wait)
        }
    }

    private fun render(lyric: String) {
        val views = RemoteViews(packageName, R.layout.widget_lyrics)
        views.setTextViewText(R.id.title, title.ifEmpty { "Glass Lyrics" })
        views.setTextViewText(R.id.artist, artist)
        views.setTextViewText(R.id.lyric, lyric)
        val cover = art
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
        super.onDestroy()
    }
}
