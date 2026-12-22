package com.example.data.firebase

import androidx.annotation.Keep
import com.example.domain.model.DataStatus
import com.example.domain.model.ProbValidationStatus
import com.example.domain.model.QuantModelParams
import com.example.domain.model.SignalDirection
import com.example.domain.model.TickerNormalizer
import com.example.domain.model.Timeframe
import com.example.domain.model.TrackingStatus
import com.example.domain.model.TrafficLight
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class NotificationScope(val code: String, val label: String) {
    FAVORITES("FAVORITES", "Solo preferite"),
    ALL("ALL", "Tutte le crypto");

    companion object {
        fun fromCode(raw: String?): NotificationScope =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: FAVORITES
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String? = null,
    val displayName: String = "Trader",
    val photoUrl: String? = null,
    val preferredTimeframe: String = "1m",
    val defaultAsset: String = "BTC",
    val favoriteTickers: List<String> = DEFAULT_FAVORITES,
    val notificationsEnabled: Boolean = true,
    val notificationScope: String = NotificationScope.FAVORITES.code,
    val fcmToken: String? = null,
    val autoSave: Boolean = false,
    val kSl: Double = 1.2,
    val kTp1: Double = 1.8,
    val kTp2: Double = 2.6,
    val kTp3: Double = 3.5,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun normalizedFavorites(): List<String> =
        favoriteTickers
            .map { TickerNormalizer.normalizeQuery(it) }
            .filter { TickerNormalizer.isSanitizedFirestoreSymbol(it) }
            .distinct()
            .take(MAX_FAVORITES)
            .ifEmpty { DEFAULT_FAVORITES }

    fun parsedNotificationScope(): NotificationScope = NotificationScope.fromCode(notificationScope)

    fun toModelParams(): QuantModelParams = QuantModelParams(
        kSl = kSl.coerceIn(0.5, 5.0),
        kTp1 = kTp1.coerceIn(0.5, 10.0),
        kTp2 = kTp2.coerceIn(0.5, 15.0),
        kTp3 = kTp3.coerceIn(0.5, 20.0)
    )

    fun toCreateMap(): Map<String, Any> {
        val raw = mapOf(
            "userId" to userId,
            "email" to email?.take(254),
            "displayName" to displayName.ifBlank { "Trader" }.take(100),
            "photoUrl" to photoUrl?.take(512),
            "preferredTimeframe" to if (preferredTimeframe == "5m") "5m" else "1m",
            "defaultAsset" to defaultAsset.trim().uppercase().take(20).ifBlank { "BTC" },
            "favoriteTickers" to normalizedFavorites(),
            "notificationsEnabled" to notificationsEnabled,
            "notificationScope" to parsedNotificationScope().code,
            "fcmToken" to fcmToken?.take(4096),
            "autoSave" to autoSave,
            "kSl" to kSl.coerceIn(0.5, 5.0),
            "kTp1" to kTp1.coerceIn(0.5, 10.0),
            "kTp2" to kTp2.coerceIn(0.5, 15.0),
            "kTp3" to kTp3.coerceIn(0.5, 20.0),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }

    companion object {
        const val MAX_FAVORITES = 30
        val DEFAULT_FAVORITES = listOf("BTC", "ETH", "SOL")
    }
}

@Keep
@IgnoreExtraProperties
data class PredictionRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val symbol: String = "BTC",
    val contractId: String = "PF_XBTUSD",
    val timeframe: String = "1m",
    val direction: String = "ATTENDERE",
    val trafficLight: String = "YELLOW",
    val referencePrice: Double = 0.0,
    val entryPrice: Double = 0.0,
    val stopLoss: Double = 0.0,
    val tp1: Double = 0.0,
    val tp2: Double = 0.0,
    val tp3: Double = 0.0,
    val quantScoreLong: Long = 0L,
    val quantScoreShort: Long = 0L,
    val dataCoverage: Long = 0L,
    val dataQuality: String = "VALID",
    val modelVersion: String = "qscalp-1.0-adv2",
    val probValidationStatus: String = "UNVALIDATED_ND",
    val probTp1: Double? = null,
    val probTp2: Double? = null,
    val probTp3: Double? = null,
    val probSl: Double? = null,
    val explanation: String = "",
    val risks: String = "",
    val indicatorSummary: String = "",
    val trackingStatus: String = "WATCHING",
    val tp1Hit: Boolean = false,
    val tp2Hit: Boolean = false,
    val tp3Hit: Boolean = false,
    val slHit: Boolean = false,
    val ambiguous: Boolean = false,
    val lastCheckedPrice: Double? = null,
    val lastEventNote: String? = null,
    val expiryEpochMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun parsedSymbol(): String = TickerNormalizer.normalizeQuery(symbol).ifBlank { "BTC" }
    fun parsedTimeframe(): Timeframe = Timeframe.fromCode(timeframe)
    fun parsedDirection(): SignalDirection =
        SignalDirection.entries.firstOrNull { it.name == direction } ?: SignalDirection.ATTENDERE
    fun parsedTrafficLight(): TrafficLight =
        TrafficLight.entries.firstOrNull { it.name == trafficLight } ?: TrafficLight.YELLOW
    fun parsedDataQuality(): DataStatus =
        DataStatus.entries.firstOrNull { it.name == dataQuality } ?: DataStatus.VALID
    fun parsedTrackingStatus(): TrackingStatus = TrackingStatus.fromRaw(trackingStatus)
    fun parsedProbStatus(): ProbValidationStatus = ProbValidationStatus.fromRaw(probValidationStatus)

    fun toCreateMap(): Map<String, Any> {
        val raw = mapOf(
            "userId" to userId,
            "symbol" to symbol,
            "contractId" to contractId.take(32),
            "timeframe" to timeframe,
            "direction" to direction,
            "trafficLight" to trafficLight,
            "referencePrice" to referencePrice,
            "entryPrice" to entryPrice,
            "stopLoss" to stopLoss,
            "tp1" to tp1,
            "tp2" to tp2,
            "tp3" to tp3,
            "quantScoreLong" to quantScoreLong.coerceIn(0L, 100L),
            "quantScoreShort" to quantScoreShort.coerceIn(0L, 100L),
            "dataCoverage" to dataCoverage.coerceIn(0L, 100L),
            "dataQuality" to dataQuality,
            "modelVersion" to modelVersion.take(40),
            "probValidationStatus" to probValidationStatus,
            "probTp1" to probTp1?.coerceIn(0.0, 100.0),
            "probTp2" to probTp2?.coerceIn(0.0, 100.0),
            "probTp3" to probTp3?.coerceIn(0.0, 100.0),
            "probSl" to probSl?.coerceIn(0.0, 100.0),
            "explanation" to explanation.take(2000),
            "risks" to risks.take(1500),
            "indicatorSummary" to indicatorSummary.take(1500),
            "trackingStatus" to trackingStatus,
            "tp1Hit" to tp1Hit,
            "tp2Hit" to tp2Hit,
            "tp3Hit" to tp3Hit,
            "slHit" to slHit,
            "ambiguous" to ambiguous,
            "lastCheckedPrice" to lastCheckedPrice,
            "lastEventNote" to lastEventNote?.take(500),
            "expiryEpochMs" to expiryEpochMs.coerceAtLeast(1L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}

data class AssetBreakdown(
    val label: String,
    val total: Int,
    val closed: Int,
    val wins: Int,
    val winRatePct: Double
)

data class PerformanceStats(
    val totalPredictions: Int,
    val closedCount: Int,
    val openCount: Int,
    val ambiguousCount: Int,
    val winRatePct: Double,
    val tp1HitPct: Double,
    val tp2HitPct: Double,
    val tp3HitPct: Double,
    val slHitPct: Double,
    val byAsset: List<AssetBreakdown>,
    val byDirection: List<AssetBreakdown>,
    val byTimeframe: List<AssetBreakdown>,
    val winRateDefinition: String = "Vincente = TP1 raggiunto prima dello Stop Loss. Aperte e Ambigue escluse dal denominatore."
)

object PerformanceAnalyticsEngine {
    fun compute(records: List<PredictionRecord>): PerformanceStats {
        val directional = records.filter {
            val d = it.parsedDirection()
            d == SignalDirection.LONG || d == SignalDirection.SHORT
        }
        val ambiguousCount = directional.count { it.parsedTrackingStatus() == TrackingStatus.AMBIGUOUS || it.ambiguous }
        val openCount = directional.count { !it.parsedTrackingStatus().isTerminal }
        val closed = directional.filter {
            val st = it.parsedTrackingStatus()
            st.isTerminal && st != TrackingStatus.AMBIGUOUS && st != TrackingStatus.INVALIDATED && st != TrackingStatus.EXPIRED
        } + directional.filter {
            val st = it.parsedTrackingStatus()
            // TARGET_1_HIT and TARGET_2_HIT with tp1Hit already confirmed can be closed-eligible once expired or hit TP3,
            // but strictly include concluded directional outcomes (TP1 reached before SL, or SL hit)
            (st == TrackingStatus.TARGET_1_HIT || st == TrackingStatus.TARGET_2_HIT || st == TrackingStatus.EXPIRED) && it.tp1Hit
        }
        val distinctClosed = closed.distinctBy { it.id.ifBlank { "${it.symbol}_${it.createdAt}" } }
        val denom = distinctClosed.size.toDouble()

        val wins = distinctClosed.count { it.tp1Hit && !it.slHit }
        val tp1Count = distinctClosed.count { it.tp1Hit }
        val tp2Count = distinctClosed.count { it.tp2Hit }
        val tp3Count = distinctClosed.count { it.tp3Hit }
        val slCount = distinctClosed.count { it.slHit && !it.tp1Hit }

        fun breakdown(groupKey: (PredictionRecord) -> String, keys: List<String>): List<AssetBreakdown> {
            return keys.map { k ->
                val allGroup = directional.filter { groupKey(it) == k }
                val closedGroup = distinctClosed.filter { groupKey(it) == k }
                val w = closedGroup.count { it.tp1Hit && !it.slHit }
                val wr = if (closedGroup.isNotEmpty()) (w.toDouble() / closedGroup.size) * 100.0 else 0.0
                AssetBreakdown(k, allGroup.size, closedGroup.size, w, wr)
            }
        }

        val assetKeys = directional
            .map { it.symbol.uppercase() }
            .distinct()
            .sortedByDescending { sym -> directional.count { it.symbol.equals(sym, ignoreCase = true) } }
            .ifEmpty { listOf("BTC", "ETH", "SOL") }

        return PerformanceStats(
            totalPredictions = records.size,
            closedCount = distinctClosed.size,
            openCount = openCount,
            ambiguousCount = ambiguousCount,
            winRatePct = if (denom > 0.0) (wins / denom) * 100.0 else 0.0,
            tp1HitPct = if (denom > 0.0) (tp1Count / denom) * 100.0 else 0.0,
            tp2HitPct = if (denom > 0.0) (tp2Count / denom) * 100.0 else 0.0,
            tp3HitPct = if (denom > 0.0) (tp3Count / denom) * 100.0 else 0.0,
            slHitPct = if (denom > 0.0) (slCount / denom) * 100.0 else 0.0,
            byAsset = breakdown({ it.symbol.uppercase() }, assetKeys),
            byDirection = breakdown({ it.direction }, listOf("LONG", "SHORT")),
            byTimeframe = breakdown({ it.timeframe }, listOf("1m", "5m"))
        )
    }
}
