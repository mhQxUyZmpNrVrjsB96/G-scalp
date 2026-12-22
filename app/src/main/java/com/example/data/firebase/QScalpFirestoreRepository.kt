package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.domain.model.AnalysisReport
import com.example.domain.model.SignalDirection
import com.example.domain.model.TrackingStatus
import com.example.domain.quant.TrackingEvaluationResult
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class QScalpFirestoreRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("Utente non autenticato con Google.")
        if (expectedUserId != null) {
            check(uid == expectedUserId) { "Utente cambiato; scrittura bloccata." }
        }
        return uid
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    val toLog = fsError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(
        userId: String,
        email: String?,
        displayName: String?,
        photoUrl: String?
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val profile = UserProfile(
                    userId = uid,
                    email = email?.takeIf { it.isNotBlank() },
                    displayName = displayName?.takeIf { it.isNotBlank() } ?: "Trader",
                    photoUrl = photoUrl?.takeIf { it.isNotBlank() }
                )
                docRef.set(profile.toCreateMap()).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateUserSettings(
        userId: String,
        preferredTimeframe: String,
        defaultAsset: String,
        autoSave: Boolean,
        kSl: Double,
        kTp1: Double,
        kTp2: Double,
        kTp3: Double
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid)
            docRef.update(
                mapOf(
                    "preferredTimeframe" to if (preferredTimeframe == "5m") "5m" else "1m",
                    "defaultAsset" to defaultAsset,
                    "autoSave" to autoSave,
                    "kSl" to kSl.coerceIn(0.5, 5.0),
                    "kTp1" to kTp1.coerceIn(0.5, 10.0),
                    "kTp2" to kTp2.coerceIn(0.5, 15.0),
                    "kTp3" to kTp3.coerceIn(0.5, 20.0),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateFavoriteTickers(
        userId: String,
        tickers: List<String>
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val sanitized = tickers
                .map { it.trim().uppercase() }
                .filter { it.length in 1..20 && it.matches(Regex("^[A-Z0-9_\\-]+$")) }
                .distinct()
                .take(UserProfile.MAX_FAVORITES)
            db.collection("users").document(uid)
                .update(
                    mapOf(
                        "favoriteTickers" to sanitized,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateNotificationSettings(
        userId: String,
        enabled: Boolean,
        scope: NotificationScope
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            db.collection("users").document(uid)
                .update(
                    mapOf(
                        "notificationsEnabled" to enabled,
                        "notificationScope" to scope.code,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateFcmToken(
        userId: String,
        token: String
    ): Result<Unit> {
        val path = "users/$userId"
        val cleanToken = token.trim().take(4096)
        if (cleanToken.isBlank()) return Result.success(Unit)
        return try {
            val uid = requireUserId(userId)
            db.collection("users").document(uid)
                .update(
                    mapOf(
                        "fcmToken" to cleanToken,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observePredictions(userId: String): Flow<List<PredictionRecord>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/predictions"
        emitAll(
            db.collection("users").document(uid).collection("predictions")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        PredictionRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    val toLog = fsError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun savePrediction(userId: String, report: AnalysisReport): Result<String> {
        var docPath = "users/$userId/predictions"
        return try {
            val uid = requireUserId(userId)
            require(report.referencePrice > 0.0) { "Prezzo di riferimento non valido" }
            val collectionRef = db.collection("users").document(uid).collection("predictions")
            val docRef = collectionRef.document()
            docPath = docRef.path

            val levels = report.levels
            val isDirectional = report.direction == SignalDirection.LONG || report.direction == SignalDirection.SHORT
            val initialTracking = if (isDirectional) TrackingStatus.WATCHING else TrackingStatus.INVALIDATED
            val expiryMs = report.generatedAtUtcMs + (if (report.timeframe.code == "1m") 45L * 60_000L else 180L * 60_000L)

            val indicatorSummary = report.metrics.take(4).joinToString(" | ") { "${it.name}: ${it.valueDisplay}" }
            val risksText = report.risks.joinToString(" • ").ifBlank { "Nessun rischio critico rilevato." }

            val record = PredictionRecord(
                userId = uid,
                symbol = report.ticker.uppercase().take(20),
                contractId = report.contractId,
                timeframe = report.timeframe.code,
                direction = report.direction.name,
                trafficLight = report.trafficLight.name,
                referencePrice = report.referencePrice,
                entryPrice = levels?.entryPrice ?: report.referencePrice,
                stopLoss = levels?.stopLoss ?: 0.0,
                tp1 = levels?.tp1 ?: 0.0,
                tp2 = levels?.tp2 ?: 0.0,
                tp3 = levels?.tp3 ?: 0.0,
                quantScoreLong = report.quantScoreLong.toLong(),
                quantScoreShort = report.quantScoreShort.toLong(),
                dataCoverage = report.dataCoveragePct.toLong(),
                dataQuality = report.overallDataQuality.name,
                modelVersion = report.modelVersion,
                probValidationStatus = report.probability.validationStatus.name,
                probTp1 = report.probability.probTp1,
                probTp2 = report.probability.probTp2,
                probTp3 = report.probability.probTp3,
                probSl = report.probability.probSl,
                explanation = report.summaryIt,
                risks = risksText,
                indicatorSummary = indicatorSummary.ifBlank { "Kraken Derivatives ${report.timeframe.code}" },
                trackingStatus = initialTracking.name,
                tp1Hit = false,
                tp2Hit = false,
                tp3Hit = false,
                slHit = false,
                ambiguous = false,
                lastCheckedPrice = report.referencePrice,
                lastEventNote = if (isDirectional) "Snapshot salvato · Tracking virtuale attivo" else "Analisi salvata (${report.direction.name})",
                expiryEpochMs = expiryMs
            )

            docRef.set(record.toCreateMap()).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updatePredictionTracking(
        userId: String,
        predictionId: String,
        eval: TrackingEvaluationResult
    ): Result<Unit> {
        val path = "users/$userId/predictions/$predictionId"
        return try {
            val uid = requireUserId(userId)
            require(predictionId.isNotBlank()) { "ID previsione non valido" }
            val docRef = db.collection("users").document(uid)
                .collection("predictions").document(predictionId)
            docRef.update(
                mapOf(
                    "trackingStatus" to eval.newStatus.name,
                    "tp1Hit" to eval.tp1Hit,
                    "tp2Hit" to eval.tp2Hit,
                    "tp3Hit" to eval.tp3Hit,
                    "slHit" to eval.slHit,
                    "ambiguous" to eval.ambiguous,
                    "lastCheckedPrice" to eval.lastCheckedPrice.coerceAtLeast(0.0),
                    "lastEventNote" to eval.eventNote.take(500),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePrediction(userId: String, predictionId: String): Result<Unit> {
        val path = "users/$userId/predictions/$predictionId"
        return try {
            val uid = requireUserId(userId)
            require(predictionId.isNotBlank()) { "ID previsione non valido" }
            db.collection("users").document(uid)
                .collection("predictions").document(predictionId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
