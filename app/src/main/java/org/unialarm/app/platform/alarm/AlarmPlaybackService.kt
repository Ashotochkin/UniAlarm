package org.unialarm.app.platform.alarm

import android.app.Notification
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.unialarm.app.R
import org.unialarm.app.UniAlarmApplication
import org.unialarm.app.domain.alarm.AlarmPhase
import org.unialarm.app.domain.alarm.NativeAlarm

class AlarmPlaybackService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val services get() = application as UniAlarmApplication
    private val manager by lazy { getSystemService(NotificationManager::class.java) }
    private var watch: Job? = null
    private var player: MediaPlayer? = null
    private var vibrating: Vibrator? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.native_alarm_channel), NotificationManager.IMPORTANCE_HIGH)
                .apply { setSound(null, null) },
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (watch != null) return START_NOT_STICKY
        val reference = AlarmIntents.reference(intent)
        if (reference == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        // This is a private service started by the validated exact-alarm receiver. Promote it
        // immediately, then wait for the persistent state before producing sound.
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(reference), serviceType)
        } catch (_: RuntimeException) {
            services.alarmPlaybackFailed.value = true
            stopSelf(startId)
            return START_NOT_STICKY
        }
        watch = scope.launch {
            services.nativeAlarms.alarms
                .map { alarms -> alarms.firstOrNull { it.phase == AlarmPhase.RINGING } }
                .distinctUntilChanged()
                .collectLatest { alarm ->
                    stopPlayback()
                    if (alarm == null) {
                        stopSelf()
                        return@collectLatest
                    }
                    if (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                        PackageManager.PERMISSION_GRANTED
                    ) {
                        manager.notify(NOTIFICATION_ID, notification(alarm.key to alarm.revision))
                    }
                    play(alarm)
                    delay(MAX_RING_MS)
                    services.nativeAlarms.cancel(alarm.key, alarm.revision)
                }
        }
        return START_NOT_STICKY
    }

    private fun notification(reference: Pair<String, String>): Notification {
        val (key, revision) = reference
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(getString(if (key == "test") R.string.native_test_title else R.string.native_alarm_title))
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, AlarmRingingActivity::class.java).setData(AlarmIntents.uri("ring", key, revision)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        builder.setContentIntent(open)
        if (Build.VERSION.SDK_INT < 34 || manager.canUseFullScreenIntent()) builder.setFullScreenIntent(open, true)
        for ((action, label) in listOf(
            AlarmIntents.STOP to R.string.native_stop,
            AlarmIntents.SNOOZE to R.string.native_snooze,
        )) {
            val pending = PendingIntent.getBroadcast(
                this, 0, AlarmIntents.receiver(this, action, key, revision),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.addAction(Notification.Action.Builder(null, getString(label), pending).build())
        }
        return builder.build()
    }

    private fun play(alarm: NativeAlarm) {
        services.alarmPlaybackFailed.value = false
        val fallback = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        val custom = alarm.sound.ringtoneUri?.let(Uri::parse)
        startPlayer(alarm, listOfNotNull(custom, fallback).distinct())
        if (alarm.sound.vibrate) {
            vibrating = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(VibratorManager::class.java).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Vibrator::class.java)
            }
            vibrating?.takeIf(Vibrator::hasVibrator)?.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0, 500, 400), 0),
            )
        }
    }

    private fun startPlayer(alarm: NativeAlarm, sounds: List<Uri>) {
        val sound = sounds.firstOrNull()
        if (sound == null) {
            services.alarmPlaybackFailed.value = true
            return
        }
        val current = MediaPlayer()
        player = current
        try {
            current.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            )
            current.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
            current.setDataSource(this, sound)
            current.isLooping = true
            current.setVolume(alarm.sound.volume, alarm.sound.volume)
            current.setOnPreparedListener {
                if (player === it) {
                    try {
                        it.start()
                        services.alarmPlaying.value = it.isPlaying
                    } catch (_: IllegalStateException) {
                        replacePlayer(it, alarm, sounds.drop(1))
                    }
                }
            }
            current.setOnErrorListener { failed, _, _ ->
                replacePlayer(failed, alarm, sounds.drop(1))
                true
            }
            current.prepareAsync()
        } catch (_: Exception) {
            replacePlayer(current, alarm, sounds.drop(1))
        }
    }

    private fun replacePlayer(failed: MediaPlayer, alarm: NativeAlarm, remaining: List<Uri>) {
        if (player !== failed) return
        player = null
        services.alarmPlaying.value = false
        failed.release()
        startPlayer(alarm, remaining)
    }

    private fun stopPlayback() {
        val previous = player
        player = null
        services.alarmPlaying.value = false
        previous?.release()
        vibrating?.cancel()
        vibrating = null
    }

    override fun onDestroy() {
        scope.cancel()
        stopPlayback()
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL_ID = "ringing_alarms"
        const val NOTIFICATION_ID = 101
        const val MAX_RING_MS = 10 * 60 * 1_000L
    }
}
