package com.example.glasslyrics

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val help = TextView(this).apply {
            text = "1. Tap the button and allow Glass Lyrics.\n" +
                "2. Long-press your home screen and add the Glass Lyrics widget.\n" +
                "3. Play a song."
            textSize = 16f
            setPadding(48, 48, 48, 24)
        }
        val button = Button(this).apply {
            text = "Allow notification access"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(help)
            addView(button)
        })
    }
}
