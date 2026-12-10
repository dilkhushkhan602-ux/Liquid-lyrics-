package com.example.glasslyrics

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews

class LyricWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.widget_lyrics)
        views.setTextViewText(R.id.lyric, "Play a song to see lyrics")
        manager.updateAppWidget(ids, views)
        // If the music service is already running, let it redraw right away.
        LyricsState.onSettingsChanged?.invoke()
    }
}
