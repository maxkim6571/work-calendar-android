package com.taehyeon.workcalendar

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * v1.2.9 출근 알람 소리 · 진동 재생기 (다단계 폴백).
 *
 *  - 삼성 One UI 등에서 `RingtoneManager.getDefaultUri(TYPE_ALARM)` 이 돌려주는 가상 설정 URI
 *    (`content://settings/system/alarm_alert`)를 MediaPlayer 가 열지 못해 "소리를 재생하지 못했어요"
 *    토스트가 뜨던 문제를 해결합니다.
 *  - [CommuteAlarmSoundPolicy.buildCandidates] 가 만든 후보(선택한 알람음·음악 → 실제 기본 알람음 URI →
 *    기본 알람음 설정 URI → 기본 벨소리 → 기본 알림음 → 앱 내장 알람음)를 순서대로 시도합니다.
 *  - 각 후보 URI 는 ① `MediaPlayer`(USAGE_ALARM · isLooping) → ② `RingtoneManager.getRingtone()`(USAGE_ALARM ·
 *    API 28+ isLooping) 양쪽으로 시도합니다. 프레임워크 Ringtone 은 가상 설정 URI 도 직접 해석합니다.
 *  - 마지막 후보인 앱 내장 알람음(`res/raw/default_commute_alarm.wav`)도 실패하면 `ToneGenerator` 비프음
 *    루프로 최후까지 소리를 냅니다. 그래도 안 되면 무음(진동만)으로 폴백합니다.
 *  - 미리듣기에서는 진동 없이 소리만 재생합니다.
 */
class CommuteAlarmSoundPlayer(private val context: Context) {

    private var mediaPlayer: MediaPlayer? = null
    private var ringtone: Ringtone? = null
    private var toneGenerator: ToneGenerator? = null
    private var vibrator: Vibrator? = null
    private var lastOutcome: CommuteAlarmSoundPolicy.Outcome<Unit>? = null
    private var bundledRawUri: String = ""

    /** 실제 울림 · 미리듣기 시작. [vibrate]를 false로 주면 진동 없이 소리만 재생합니다. */
    fun start(
        settings: CommuteAlarmSettings,
        vibrate: Boolean = settings.vibrate
    ): CommuteAlarmSoundPolicy.Outcome<Unit> {
        stop()
        bundledRawUri = bundledRawUriString()
        val candidates = buildCandidates(settings)
        val outcome = CommuteAlarmSoundPolicy.playWithCandidates(settings, candidates) { uri ->
            if (uri == bundledRawUri) startBundled(uri) else startUri(uri)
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
        mediaPlayer?.isPlaying == true || ringtone?.isPlaying == true || toneGenerator != null
    } catch (e: Exception) {
        false
    }

    // ── 후보 URI 해석 (RingtoneManager) ──────────────────────────────

    private fun buildCandidates(settings: CommuteAlarmSettings): List<CommuteAlarmSoundPolicy.Candidate> {
        // v1.3.9: "기본 벨소리·기본 알림음" 상징 URI를 골랐으면 실제 기본음 URI로 먼저 재생을 시도합니다.
        // (MediaPlayer 가 settings URI 를 직접 열지 못하는 기기에서도 실제 소리가 나게)
        val chosen = resolvedChosenSettings(settings)
        val actualAlarm = safeUriString {
            RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)?.toString()
        }
        val defaultAlarm = safeUriString {
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.toString()
        }
        val ringtoneUri = safeUriString {
            RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)?.toString()
        } ?: safeUriString { RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)?.toString() }
        val notificationUri = safeUriString {
            RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_NOTIFICATION)?.toString()
        } ?: safeUriString { RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)?.toString() }
        return CommuteAlarmSoundPolicy.buildCandidates(
            settings = chosen,
            actualAlarmUri = actualAlarm,
            defaultAlarmUri = defaultAlarm,
            actualRingtoneUri = ringtoneUri,
            actualNotificationUri = notificationUri,
            bundledRawUri = bundledRawUri
        )
    }

    private fun safeUriString(block: () -> String?): String? {
        return try {
            block()
        } catch (e: Exception) {
            null
        }
    }

    /** custom 모드에서 고른 URI가 시스템 기본 소리 상징 URI면 실제 기본음 URI로 바꿔 돌려줍니다. */
    private fun resolvedChosenSettings(settings: CommuteAlarmSettings): CommuteAlarmSettings {
        if (CommuteAlarmSoundPolicy.effectiveMode(settings) != CommuteAlarmSoundPolicy.MODE_CUSTOM) return settings
        val kind = CommuteAlarmSoundPolicy.defaultSoundKind(settings.soundUri) ?: return settings
        val actual = safeUriString {
            RingtoneManager.getActualDefaultRingtoneUri(context, defaultRingtoneType(kind))?.toString()
        }
        if (actual.isNullOrBlank()) return settings
        return settings.copy(soundUri = actual)
    }

    /** 앱 내장 알람음 URI (`android.resource://<package>/<raw id>`). */
    private fun bundledRawUriString(): String {
        return try {
            Uri.parse("android.resource://${context.packageName}/${R.raw.default_commute_alarm}").toString()
        } catch (e: Exception) {
            ""
        }
    }

    // ── 후보 1개 재생: MediaPlayer → Ringtone ─────────────────────────

    private fun startUri(uriString: String) {
        val uri = Uri.parse(uriString)
        try {
            startMediaPlayer(uri)
            return
        } catch (e: Exception) {
            // MediaPlayer 가 열지 못한 URI(가상 설정 URI 등) → 프레임워크 Ringtone 으로 한 번 더 시도합니다.
        }
        startRingtone(uri)
    }

    /** 최후 보루: 앱 내장 알람음 → 그래도 실패하면 ToneGenerator 비프음 루프. */
    private fun startBundled(uriString: String) {
        val uri = Uri.parse(uriString)
        try {
            startMediaPlayer(uri)
            return
        } catch (e: Exception) {
        }
        try {
            startRingtone(uri)
            return
        } catch (e: Exception) {
        }
        startToneLoop()
    }

    private fun startMediaPlayer(uri: Uri) {
        releaseMediaPlayer()
        releaseRingtone()
        releaseTone()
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

    private fun startRingtone(uri: Uri) {
        releaseMediaPlayer()
        releaseRingtone()
        releaseTone()
        val r = RingtoneManager.getRingtone(context.applicationContext, uri)
            ?: throw IllegalStateException("ringtone is null")
        try {
            r.audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        } catch (_: Exception) {
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                r.isLooping = true
            } catch (_: Exception) {
            }
        }
        try {
            r.play()
        } catch (e: Exception) {
            try {
                r.stop()
            } catch (_: Exception) {
            }
            throw e
        }
        // 재생이 시작되지 않았으면 실패로 보고 다음 후보로 넘어갑니다(겹침 방지).
        val playing = try {
            r.isPlaying
        } catch (_: Exception) {
            false
        }
        if (!playing) {
            try {
                r.stop()
            } catch (_: Exception) {
            }
            throw IllegalStateException("ringtone not playing")
        }
        ringtone = r
    }

    /** ToneGenerator 비프음 루프 — 오디오 장치가 살아 있으면 마지막까지 소리를 보장합니다. */
    private fun startToneLoop() {
        releaseMediaPlayer()
        releaseRingtone()
        releaseTone()
        val tg = ToneGenerator(AudioManager.STREAM_ALARM, TONE_VOLUME)
        tg.startTone(ToneGenerator.TONE_PROP_BEEP2)
        toneGenerator = tg
    }

    // ── 진동 ────────────────────────────────────────────────────────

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

    private fun releaseMediaPlayer() {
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

    private fun releaseRingtone() {
        val r = ringtone
        ringtone = null
        if (r != null) {
            try {
                if (r.isPlaying) r.stop()
            } catch (_: Exception) {
            }
        }
    }

    private fun releaseTone() {
        val tg = toneGenerator
        toneGenerator = null
        if (tg != null) {
            try {
                tg.stopTone()
            } catch (_: Exception) {
            }
            try {
                tg.release()
            } catch (_: Exception) {
            }
        }
    }

    /** 소리 · 진동을 즉시 멈춥니다. */
    fun stop() {
        releaseMediaPlayer()
        releaseRingtone()
        releaseTone()
        val v = vibrator
        vibrator = null
        if (v != null) {
            try {
                v.cancel()
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        private const val TONE_VOLUME = 85
    }
}

/** v1.3.9: 시스템 기본 소리 종류 → RingtoneManager 타입 상수. */
internal fun defaultRingtoneType(kind: CommuteAlarmSoundPolicy.DefaultSoundKind): Int = when (kind) {
    CommuteAlarmSoundPolicy.DefaultSoundKind.RINGTONE -> RingtoneManager.TYPE_RINGTONE
    CommuteAlarmSoundPolicy.DefaultSoundKind.NOTIFICATION -> RingtoneManager.TYPE_NOTIFICATION
    CommuteAlarmSoundPolicy.DefaultSoundKind.ALARM -> RingtoneManager.TYPE_ALARM
}
