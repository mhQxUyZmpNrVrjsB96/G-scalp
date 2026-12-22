package com.example.notifications

import android.util.Log
import com.example.R
import com.example.data.firebase.QScalpFirestoreRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class QScalpMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "Received refreshed FCM token")
        val uid = Firebase.auth.currentUser?.uid ?: return
        serviceScope.launch {
            runCatching {
                val dbId = applicationContext.getString(R.string.firestore_database_id)
                val repo = QScalpFirestoreRepository(FirebaseFirestore.getInstance(dbId))
                repo.updateFcmToken(uid, token)
            }.onFailure { err ->
                Log.w(TAG, "Could not sync refreshed FCM token to Firestore", err)
            }
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        val data = remoteMessage.data
        val symbol = data["symbol"]?.trim()?.uppercase()

        if (!SignalNotificationHelper.shouldDisplayForSymbol(applicationContext, symbol)) {
            Log.d(TAG, "Skipping push alert for $symbol due to user notification scope/toggle")
            return
        }

        val direction = data["direction"].orEmpty()
        val timeframe = data["timeframe"].orEmpty()
        val title = remoteMessage.notification?.title
            ?: data["title"]
            ?: buildString {
                append("Segnale Q-SCALP")
                if (!symbol.isNullOrBlank()) append(" · $symbol")
                if (direction.isNotBlank()) append(" ($direction)")
            }
        val body = remoteMessage.notification?.body
            ?: data["body"]
            ?: buildString {
                if (timeframe.isNotBlank()) append("TF $timeframe · ")
                append("Rilevato movimento rilevante su Kraken Derivatives.")
            }

        SignalNotificationHelper.showPushNotification(
            context = applicationContext,
            title = title,
            body = body,
            expandedText = body,
            notificationId = (symbol ?: title).hashCode()
        )
    }

    companion object {
        private const val TAG = "QScalpMessagingService"
        const val TOPIC_ALL_MARKETS = "qscalp_all"
        const val TOPIC_FAV_PREFIX = "qscalp_asset_"

        suspend fun fetchAndRegisterToken(
            repo: QScalpFirestoreRepository,
            userId: String
        ): String? {
            return try {
                val token = FirebaseMessaging.getInstance().token.await()
                if (token.isNotBlank()) {
                    repo.updateFcmToken(userId, token)
                    token
                } else null
            } catch (e: Exception) {
                Log.w(TAG, "FCM token retrieval unavailable on this device/build", e)
                null
            }
        }

        fun syncTopicSubscriptions(
            enabled: Boolean,
            scopeIsAll: Boolean,
            favoriteTickers: List<String>,
            previouslySubscribedFavs: Set<String>
        ): Set<String> {
            val messaging = runCatching { FirebaseMessaging.getInstance() }.getOrNull() ?: return emptySet()
            val cleanFavs = favoriteTickers
                .map { it.trim().uppercase().replace(Regex("[^A-Z0-9_-]"), "") }
                .filter { it.isNotBlank() }
                .toSet()

            if (!enabled) {
                messaging.unsubscribeFromTopic(TOPIC_ALL_MARKETS)
                (previouslySubscribedFavs + cleanFavs).forEach { ticker ->
                    messaging.unsubscribeFromTopic("$TOPIC_FAV_PREFIX$ticker")
                }
                return emptySet()
            }

            if (scopeIsAll) {
                messaging.subscribeToTopic(TOPIC_ALL_MARKETS)
                previouslySubscribedFavs.forEach { ticker ->
                    messaging.unsubscribeFromTopic("$TOPIC_FAV_PREFIX$ticker")
                }
                return emptySet()
            } else {
                messaging.unsubscribeFromTopic(TOPIC_ALL_MARKETS)
                (previouslySubscribedFavs - cleanFavs).forEach { removed ->
                    messaging.unsubscribeFromTopic("$TOPIC_FAV_PREFIX$removed")
                }
                cleanFavs.forEach { ticker ->
                    messaging.subscribeToTopic("$TOPIC_FAV_PREFIX$ticker")
                }
                return cleanFavs
            }
        }
    }
}
