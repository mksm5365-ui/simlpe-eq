package com.example.simpleeq

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.widget.*

class MainActivity : Activity() {

    private val MIN = -25
    private val MAX = 25

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)

        val prefs = getSharedPreferences("eq", MODE_PRIVATE)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 96, 48, 48)
            setBackgroundColor(Color.parseColor("#05050D"))
        }

        fun switch(title: String, key: String) = Switch(this).apply {
            text = title
            textSize = 17f
            setTextColor(Color.WHITE)
            isChecked = prefs.getBoolean(key, true)
            setPadding(0, 16, 0, 16)
            setOnCheckedChangeListener { _, on ->
                prefs.edit().putBoolean(key, on).apply()
                EqService.instance?.refresh()
            }
        }
        root.addView(switch("Эквалайзер включён", "on"))
        root.addView(switch("Нормализация громкости", "norm"))

        for (b in EqService.FREQS.indices) {
            val f = EqService.FREQS[b]
            val name = if (f >= 1000) "${f / 1000} кГц" else "$f Гц"
            val label = TextView(this).apply {
                setTextColor(Color.parseColor("#C3C3EE"))
                setPadding(0, 36, 0, 0)
            }
            fun show(v: Int) { label.text = "$name: ${if (v > 0) "+" else ""}$v дБ" }
            val start = prefs.getInt("band$b", 0)
            show(start)
            val bar = SeekBar(this).apply {
                max = MAX - MIN
                progress = start - MIN
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                        val v = p + MIN
                        show(v)
                        if (!fromUser) return
                        prefs.edit().putInt("band$b", v).apply()
                        EqService.instance?.refresh()
                    }
                    override fun onStartTrackingTouch(s: SeekBar) {}
                    override fun onStopTrackingTouch(s: SeekBar) {}
                })
            }
            root.addView(label)
            root.addView(bar)
        }

        setContentView(ScrollView(this).apply { addView(root) })
        startForegroundService(Intent(this, EqService::class.java))
    }
}
