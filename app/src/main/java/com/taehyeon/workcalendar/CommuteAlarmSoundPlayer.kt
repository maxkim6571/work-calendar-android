package com.taehyeon.workcalendar

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * v1.2.8 출근 알람 소리 · 진동 재생기.
 *
 *  - 선택한 알람음 · 음악 파일 URI를 `MediaPlayer`(USAGE_ALARM · isLooping)로 재생하고,
 *    재생에 실패하면 [CommuteAlarmSoundPolicy.playWithFallback] 정책대로 기본 알람음으로 자동 폴백합니다.
 *  - 미리듣기에서는 진동 없이 소리만 재생합니다.
 */
class CommuteAlarmSoundPlayer(private val context: Context) {

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var lastOutcome: CommuteAlarmSoundPolicy.Outcome<Unit>? = null

    /** 실제 울림 · 미리듣기 시작. [vibrate]를 false로 주면 진동 없이 소리만 재생합니다. */
    fun start(
        settings: CommuteAlarmSettings,
        vibrate: Boolean = settings.vibrate
    ): CommuteAlarmSoundPolicy.Outcome<Unit> {
        stop()
        val defaultUri = defaultAlarmUri()
        val outcome = CommuteAlarmSoundPolicy.playWithFallback(settings, defaultUri) { uri ->
            startMediaPlayer(Uri.parse(uri))
            Unit
        }
        lastOutcome = outcome
        val silentMode = CommuteAlarmSoundPolicy.isSilent(settings)
        // 무음(진동만) 모드 + 진동 OFF → 완전 무음. 소리 폴백까지 실패하면 알람을 놓치지 않도록 진동이라도 켭니다.
        val failedToSilent = outcome.source == CommuteAlarmSoundPolicy.Source.SILENT && outcome.fallbackUsed && !silentMode
        val shouldVibrate = if (silentMode) vibrate else (vibrate || failedToSilent)
        if (shouldVibrate) startVibration()
        return outcome
    }

    fun lastOutcome(): CommuteAlarmSoundPolicy.Outcome<Unit>? = lastOutcome

    fun isPlaying(): Boolean = try {
        mediaPlayer?.isPlaying == true
    } catch (e: Exception) {
        false
    }

    private fun defaultAlarmUri(): String? {
        return try {
            val alarm = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            val ring = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            (alarm ?: ring)?.toString()
        } catch (e: Exception) {
            null
        }
    }

    private fun startMediaPlayer(uri: Uri) {
        releasePlayer()
        val app = context.applicationContext
        val mp = MediaPlayer()
        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            mp.setWakeMode(app, PowerManager.PARTIAL_WAKE_LOCK)
            mp.setDataSource(app, uri)
            mp.isLooping = true
            mp.setOnErrorListener { _, _, _ -> true }
            mp.prepare()
            mp.start()
            mediaPlayer = mp
        } catch (e: Exception) {
            try {
                mp.release()
            } catch (_: Exception) {
            }
            throw e
        }
    }

    private fun startVibration() {
        try {
            val v: Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(VibratorManager::class.java)
                vm?.defaultVibrator ?: return
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
            }
            if (!v.hasVibrator()) return
            val pattern = longArrayOf(0L, 800L, 600L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(pattern, 0)
            }
            vibrator = v
        } catch (_: Exception) {
        }
    }

    private fun releasePlayer() {
        val mp = mediaPlayer
        mediaPlayer = null
        if (mp != null) {
            try {
                if (mp.isPlaying) mp.stop()
            } catch (_: Exception) {
            }
            try {
                mp.release()
            } catch (_: Exception) {
            }
        }
    }

    /** 소리 · 진동을 즉시 멈춥니다. */
    fun stop() {
        releasePlayer()
        val v = vibrator
        vibrator = null
        if (v != null) {
            try {
                v.cancel()
            } catch (_: Exception) {
            }
        }
    }
}
