package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.firebase.NotificationScope
import com.example.domain.model.AnalysisReport
import com.example.domain.model.SignalDirection
import com.example.domain.model.TrafficLight
import com.example.domain.quant.QuantIndicatorEngine

object SignalNotificationHelper {
    const val CHANNEL_ID = "qscalp_favorable_setups"
    private const val CHANNEL_NAME = "Setup favorevoli Q-SCALP"
    private const val CHANNEL_DESC = "Avvisi in tempo reale quando il motore rileva un segnale VERDE o un movimento rilevante."
    private const val ALERT_COOLDOWN_MS = 10L * 60_000L
    private const val PREFS_NAME = "qscalp_notif_prefs"
    private const val KEY_ENABLED = "notif_enabled"
    private const val KEY_SCOPE = "notif_scope"
    private const val KEY_FAVORITES = "notif_favorites"

    private val lastAlertByKey = mutableMapOf<String, Long>()

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = CHANNEL_DESC
                    enableVibration(true)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun hasPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun cachePreferences(
        context: Context,
        enabled: Boolean,
        scope: NotificationScope,
        favoriteTickers: List<String>
    ) {
        val cleanFavs = favoriteTickers.map { it.trim().uppercase() }.filter { it.isNotBlank() }.toSet()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .putString(KEY_SCOPE, scope.code)
            .putStringSet(KEY_FAVORITES, cleanFavs)
            .apply()
    }

    fun shouldDisplayForSymbol(context: Context, symbol: String?): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_ENABLED, true)) return false
        val scope = NotificationScope.fromCode(prefs.getString(KEY_SCOPE, NotificationScope.FAVORITES.code))
        if (scope == NotificationScope.ALL || symbol.isNullOrBlank()) return true
        val favorites = prefs.getStringSet(KEY_FAVORITES, emptySet()) ?: emptySet()
        return favorites.isEmpty() || favorites.any { it.equals(symbol.trim(), ignoreCase = true) }
    }

    fun notifyIfFavorableSetup(
        context: Context,
        report: AnalysisReport,
        scope: NotificationScope = NotificationScope.FAVORITES,
        favoriteTickers: List<String> = emptyList(),
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val isFavorable = report.trafficLight == TrafficLight.GREEN &&
            (report.direction == SignalDirection.LONG || report.direction == SignalDirection.SHORT)
        if (!isFavorable) return false

        if (scope == NotificationScope.FAVORITES &&
            favoriteTickers.isNotEmpty() &&
            favoriteTickers.none { it.equals(report.ticker, ignoreCase = true) }
        ) {
            return false
        }

        if (!hasPermission(context)) return false

        val dedupKey = "${report.ticker}_${report.direction.name}_${report.timeframe.code}"
        val lastSent = lastAlertByKey[dedupKey] ?: 0L
        if (nowMs - lastSent < ALERT_COOLDOWN_MS) return false

        val score = if (report.direction == SignalDirection.LONG) report.quantScoreLong else report.quantScoreShort
        val levelsLine = report.levels?.let {
            "Entry ${QuantIndicatorEngine.formatPrice(it.entryPrice)} · SL ${QuantIndicatorEngine.formatPrice(it.stopLoss)} · TP1 ${QuantIndicatorEngine.formatPrice(it.tp1)}"
        } ?: "Prezzo ${QuantIndicatorEngine.formatPrice(report.referencePrice)}"

        val shown = showPushNotification(
            context = context,
            title = "Setup ${report.direction.name} · ${report.ticker} (${report.timeframe.code})",
            body = "Score $score/100 · $levelsLine",
            expandedText = "Semaforo VERDE su ${report.contractId} (Score $score/100, copertura ${report.dataCoveragePct}%).\n$levelsLine",
            notificationId = dedupKey.hashCode()
        )
        if (shown) {
            lastAlertByKey[dedupKey] = nowMs
        }
        return shown
    }

    fun showPushNotification(
        context: Context,
        title: String,
        body: String,
        expandedText: String = body,
        notificationId: Int = (title + body).hashCode()
    ): Boolean {
        if (!hasPermission(context)) return false
        ensureChannel(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pendingIntent = PendingIntent.getActivity(context, notificationId, openIntent, pendingFlags)

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
