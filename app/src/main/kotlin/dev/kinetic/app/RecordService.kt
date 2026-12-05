package dev.kinetic.app

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import dagger.hilt.android.AndroidEntryPoint
import dev.kinetic.analytics.Pace
import dev.kinetic.feature.log.RecPhase
import dev.kinetic.feature.log.RecordControl
import dev.kinetic.feature.log.RecordSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * GPS (and the barometer, for elevation) while you record an activity, as a location foreground service so it keeps
 * going with the screen off. Location is used only while this runs, never in the background otherwise, and it stays on
 * the phone. While recording it also pulls heart rate from Google Health every two minutes so the band's numbers show.
 */
@AndroidEntryPoint
class RecordService : Service(), LocationListener, SensorEventListener {
    @Inject lateinit var session: RecordSession
    @Inject lateinit var runner: SyncRunner

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var thread: HandlerThread? = null
    private var wake: PowerManager.WakeLock? = null
    private var listening = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.channel_record), NotificationManager.IMPORTANCE_LOW).apply {
            description = getString(R.string.channel_record_desc); setShowBadge(false)
        })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> session.pause()
            ACTION_RESUME -> session.resume()
            ACTION_STOP -> { shutdown(); return START_NOT_STICKY }
        }
        startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        if (!listening) begin()
        return START_STICKY
    }

    @SuppressLint("MissingPermission", "WakelockTimeout")
    private fun begin() {
        listening = true
        val t = HandlerThread("kinetic-gps").also { it.start() }; thread = t
        val lm = getSystemService(LocationManager::class.java)
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, t.looper)
        } catch (e: SecurityException) {
            session.onError("Location permission is off"); shutdown(); return
        } catch (e: IllegalArgumentException) {
            session.onError("This phone has no GPS"); shutdown(); return
        }
        val sm = getSystemService(SensorManager::class.java)
        val baro = sm.getDefaultSensor(Sensor.TYPE_PRESSURE)
        session.hasBarometer = baro != null
        baro?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL, android.os.Handler(t.looper)) }
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kinetic:record").apply { acquire(6 * 3_600_000L) }

        // The ongoing notification follows the recording.
        scope.launch {
            session.state.map { Triple(it.phase, (it.distanceM / 10).toInt(), it.accuracyM?.let { a -> a <= 20f }) }.distinctUntilChanged().collect {
                if (it.first == RecPhase.IDLE) return@collect
                getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification())
            }
        }
        // Heart rate from the band arrives through Google Health; pull it while recording.
        scope.launch {
            while (isActive) {
                delay(120_000)
                if (session.state.value.active) runCatching { runner.live("record") }
            }
        }
    }

    private fun shutdown() {
        if (listening) {
            runCatching { getSystemService(LocationManager::class.java).removeUpdates(this) }
            runCatching { getSystemService(SensorManager::class.java).unregisterListener(this) }
            thread?.quitSafely(); thread = null
            listening = false
        }
        wake?.let { if (it.isHeld) it.release() }; wake = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() { shutdown(); scope.cancel(); super.onDestroy() }

    override fun onLocationChanged(l: Location) {
        if (!l.hasAccuracy()) return
        val msl = if (android.os.Build.VERSION.SDK_INT >= 34 && l.hasMslAltitude()) l.mslAltitudeMeters else null
        val vAcc = if (android.os.Build.VERSION.SDK_INT >= 34 && l.hasMslAltitudeAccuracy()) l.mslAltitudeAccuracyMeters
            else if (l.hasVerticalAccuracy()) l.verticalAccuracyMeters else null
        session.onFix(l.time, l.latitude, l.longitude, if (l.hasAltitude()) l.altitude else null, l.accuracy, msl, vAcc)
    }

    override fun onProviderDisabled(provider: String) { session.onError("Location is turned off") }
    override fun onProviderEnabled(provider: String) { session.onError("") }

    override fun onSensorChanged(e: SensorEvent) {
        session.onPressureAltitude(SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, e.values[0]).toDouble())
    }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun notification(): Notification {
        val s = session.state.value
        val open = PendingIntent.getActivity(this, 10, Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, "record").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val b = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_record)
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(open)
            .setColor(0xFFE6CF9F.toInt())
        when (s.phase) {
            RecPhase.ACQUIRING, RecPhase.IDLE -> b.setContentTitle("Finding GPS").setContentText(if (s.gpsReady) "Ready when you are" else "Step outside for a clear view of the sky")
            RecPhase.RECORDING, RecPhase.PAUSED, RecPhase.SAVING -> {
                val dist = Pace.km(s.distanceM) + " km"
                val pace = if (s.sport.usesPace) Pace.paceOf(s.avgSpeedMps) + " /km" else Pace.speed(s.avgSpeedMps) + " km/h"
                b.setContentTitle(if (s.phase == RecPhase.PAUSED) "${s.sport.label} paused · $dist" else "${s.sport.verb} · $dist")
                    .setContentText("$pace avg" + if (s.autoPaused && s.phase == RecPhase.RECORDING) " · auto-paused" else "")
                if (s.phase == RecPhase.RECORDING) {
                    // The chronometer shows elapsed time without waking the app every second.
                    val now = System.currentTimeMillis()
                    b.setUsesChronometer(true).setShowWhen(true).setWhen(now - s.elapsedMs(now))
                    b.addAction(0, "Pause", svc(ACTION_PAUSE, 11))
                } else if (s.phase == RecPhase.PAUSED) {
                    b.addAction(0, "Resume", svc(ACTION_RESUME, 12))
                }
            }
        }
        return b.build()
    }

    private fun svc(action: String, code: Int) = PendingIntent.getService(this, code, Intent(this, RecordService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)

    companion object {
        const val CHANNEL = "record"
        const val NOTIFICATION_ID = 42
        const val ACTION_PAUSE = "dev.kinetic.app.record.PAUSE"
        const val ACTION_RESUME = "dev.kinetic.app.record.RESUME"
        const val ACTION_STOP = "dev.kinetic.app.record.STOP"
    }
}

/** Starts and stops [RecordService] for the Record screen. */
@Singleton
class ServiceRecordControl @Inject constructor(@dagger.hilt.android.qualifiers.ApplicationContext private val ctx: Context) : RecordControl {
    override fun startService() { ctx.startForegroundService(Intent(ctx, RecordService::class.java)) }
    override fun stopService() { ctx.startService(Intent(ctx, RecordService::class.java).setAction(RecordService.ACTION_STOP)) }
}
