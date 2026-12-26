package com.example.simpleeq

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.media.audiofx.AudioEffect
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.IBinder

class EqService : Service() {

    companion object {
        val FREQS = intArrayOf(32, 64, 125, 250, 500, 1000, 2000, 4000, 8000, 12000, 16000, 18000)
        var instance: EqService? = null
    }

    private class Fx(val dp: DynamicsProcessing, val loud: LoudnessEnhancer)

    private val fxs = HashMap<Int, Fx>()
    private lateinit var prefs: SharedPreferences

    // Приложение с плеером сообщает свою аудиосессию -> цепляем эффекты
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val s = i.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1)
            if (s < 0) return
            if (i.action == AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION) attach(s)
            else release(s)
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = getSharedPreferences("eq", MODE_PRIVATE)

        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("eq", "Equalizer", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "eq")
            .setContentTitle("Эквалайзер работает")
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .build()
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(1, n)

        val f = IntentFilter().apply {
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, f, RECEIVER_EXPORTED)
        else registerReceiver(receiver, f)

        attach(0) // глобальный микс
    }

    private fun attach(session: Int) {
        if (fxs.containsKey(session)) return
        try {
            val cfg = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2,
                true, FREQS.size,   // pre-EQ: 12 полос
                false, 0,           // MBC не нужен
                false, 0,           // post-EQ не нужен
                true                // лимитер
            ).build()
            val dp = DynamicsProcessing(0, session, cfg).apply { enabled = true }
            val loud = LoudnessEnhancer(session).apply { enabled = true }
            val fx = Fx(dp, loud)
            fxs[session] = fx
            applyOne(fx)
        } catch (e: Exception) { /* система не разрешила эффект для этой сессии */ }
    }

    private fun release(session: Int) {
        fxs.remove(session)?.let { it.dp.release(); it.loud.release() }
    }

    private fun applyOne(fx: Fx) {
        val on = prefs.getBoolean("on", true)
        val norm = prefs.getBoolean("norm", true)
        try {
            for (b in FREQS.indices) {
                val gain = if (on) prefs.getInt("band$b", 0).toFloat() else 0f
                fx.dp.setPreEqBandAllChannelsTo(
                    b, DynamicsProcessing.EqBand(true, FREQS[b].toFloat(), gain)
                )
            }
            // Лимитер включён всегда: защита динамиков от перегрузки при больших подъёмах.
            // При нормализации порог ниже и звук добавляется через LoudnessEnhancer.
            val lim = DynamicsProcessing.Limiter(
                true, true, 0, 5f, 100f, 10f, if (norm) -6f else -1f, 0f
            )
            for (ch in 0 until fx.dp.channelCount) fx.dp.setLimiterByChannelIndex(ch, lim)
            fx.loud.setTargetGain(if (norm) 600 else 0)
        } catch (e: Exception) { }
    }

    fun refresh() = fxs.values.forEach { applyOne(it) }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onDestroy() {
        unregisterReceiver(receiver)
        fxs.keys.toList().forEach { release(it) }
        instance = null
        super.onDestroy()
    }
}
