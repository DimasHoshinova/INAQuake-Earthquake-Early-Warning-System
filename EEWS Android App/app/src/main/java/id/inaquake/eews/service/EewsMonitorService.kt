package id.inaquake.eews.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import id.inaquake.eews.MainActivity
import id.inaquake.eews.audio.EewsAlertPlayer
import id.inaquake.eews.data.BmkgClient
import id.inaquake.eews.model.AlertLevel
import id.inaquake.eews.model.INDONESIAN_CITIES
import id.inaquake.eews.seismic.SeismicEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class EewsMonitorService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null
    private var lastAlertId: String? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(FOREGROUND_NOTIF_ID, buildStatusNotification("Memantau BMKG InaTEWS secara real-time"))
        if (monitorJob == null) {
            monitorJob = serviceScope.launch {
                while (isActive) {
                    runCatching {
                        val snap = BmkgClient.fetchSnapshot(includeCatalog = false, emptyList())
                        val felt = snap.latestFelt
                        if (felt != null) {
                            if (lastAlertId == null) {
                                lastAlertId = felt.id
                            } else if (lastAlertId != felt.id &&
                                System.currentTimeMillis() - felt.originTimeMs <= 5 * 60 * 1000L
                            ) {
                                lastAlertId = felt.id
                                val prefs = getSharedPreferences("inaquake_prefs", Context.MODE_PRIVATE)
                                val cityName = prefs.getString("selected_city", INDONESIAN_CITIES.first().name) ?: INDONESIAN_CITIES.first().name
                                val savedLat = prefs.getFloat("selected_lat", INDONESIAN_CITIES.first().latitude.toFloat()).toDouble()
                                val savedLon = prefs.getFloat("selected_lon", INDONESIAN_CITIES.first().longitude.toFloat()).toDouble()
                                val city = id.inaquake.eews.model.UserLocation(cityName, savedLat, savedLon)
                                val est = SeismicEngine.calculateEstimate(felt, city)
                                postQuakeNotification(
                                    title = "PERINGATAN GEMPA M${String.format("%.1f", felt.magnitude)}",
                                    body = "${felt.place} • Est. di ${city.name}: MMI ${est.mmiRoman}"
                                )
                                EewsAlertPlayer.playAlert(
                                    this@EewsMonitorService,
                                    if (est.alertLevel == AlertLevel.NORMAL && felt.magnitude >= 5.0) {
                                        AlertLevel.ADVISORY
                                    } else {
                                        est.alertLevel
                                    }
                                )
                            }
                        }
                    }
                    delay(15_000L)
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_STATUS,
                    "InaQuake Monitor Status",
                    NotificationManager.IMPORTANCE_LOW
                )
            )
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ALERT,
                    "Peringatan Dini Gempa & Tsunami",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    enableVibration(true)
                }
            )
        }
    }

    private fun buildStatusNotification(text: String): Notification {
        val pending = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_STATUS)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("InaQuake EEWS Aktif")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(pending)
            .build()
    }

    private fun postQuakeNotification(title: String, body: String) {
        val pending = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ALERT)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        getSystemService(NotificationManager::class.java).notify(ALERT_NOTIF_ID, notif)
    }

    companion object {
        private const val CHANNEL_STATUS = "inaquake_monitor_status"
        private const val CHANNEL_ALERT = "inaquake_quake_alert"
        private const val FOREGROUND_NOTIF_ID = 1001
        private const val ALERT_NOTIF_ID = 1002
    }
}
