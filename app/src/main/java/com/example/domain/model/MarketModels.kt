package com.example.domain.model

object TickerNormalizer {
    fun normalizeQuery(raw: String): String {
        val cleaned = raw.trim().uppercase()
            .removeSuffix("-PERP")
            .removeSuffix("/USD")
            .removeSuffix("USD")
            .removePrefix("PF_")
            .removePrefix("PI_")
        return if (cleaned == "XBT") "BTC" else cleaned
    }

    fun tickerFromContractSymbol(contractSymbol: String): String {
        val upper = contractSymbol.trim().uppercase()
        val body = upper
            .removePrefix("PF_")
            .removePrefix("PI_")
            .removeSuffix("USD")
            .removeSuffix("EUR")
        return if (body == "XBT") "BTC" else body
    }

    fun isSanitizedFirestoreSymbol(raw: String): Boolean {
        val s = raw.trim().uppercase()
        return s.length in 1..20 && s.matches(Regex("^[A-Z0-9_\\-]+$"))
    }
}

enum class Timeframe(val code: String, val label: String, val seconds: Long) {
    M1("1m", "1m", 60L),
    M5("5m", "5m", 300L);

    companion object {
        fun fromCode(code: String): Timeframe =
            entries.firstOrNull { it.code == code } ?: M1
    }
}

enum class DataStatus {
    VALID,
    PROXY,
    STALE,
    MISSING,
    INVALID
}

enum class TrafficLight {
    GREEN,
    YELLOW,
    RED
}

enum class SignalDirection {
    LONG,
    SHORT,
    ATTENDERE,
    INVALID
}

enum class TrackingStatus(val isTerminal: Boolean, val labelIt: String) {
    WATCHING(false, "In attesa"),
    ACTIVE(false, "Attiva"),
    TARGET_1_HIT(false, "TP1 Raggiunto"),
    TARGET_2_HIT(false, "TP2 Raggiunto"),
    TARGET_3_HIT(true, "TP3 Raggiunto"),
    STOP_HIT(true, "SL Colpito"),
    EXPIRED(true, "Scaduta"),
    AMBIGUOUS(true, "Ambigua"),
    INVALIDATED(true, "Invalidata");

    companion object {
        fun fromRaw(raw: String): TrackingStatus =
            entries.firstOrNull { it.name == raw } ?: WATCHING
    }
}

enum class ProbValidationStatus {
    UNVALIDATED_ND,
    VALIDATED;

    companion object {
        fun fromRaw(raw: String): ProbValidationStatus =
            entries.firstOrNull { it.name == raw } ?: UNVALIDATED_ND
    }
}

data class Candle(
    val timestampMs: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double
)

data class MarketTrade(
    val timestampMs: Long,
    val price: Double,
    val size: Double,
    val side: String? // "buy", "sell", or null
)

data class OrderBookLevel(
    val price: Double,
    val size: Double
)

data class OrderBookSnapshot(
    val timestampMs: Long,
    val bids: List<OrderBookLevel>,
    val asks: List<OrderBookLevel>,
    val status: DataStatus
)

data class ContractSpec(
    val ticker: String,
    val displayName: String,
    val contractId: String,
    val tickSize: Double,
    val contractSize: Double,
    val quoteCurrency: String,
    val tradeable: Boolean,
    val lastPrice: Double? = null,
    val change24hPct: Double? = null,
    val vol24h: Double? = null
)

data class MarketTickerSnapshot(
    val contractId: String,
    val lastPrice: Double,
    val bid: Double?,
    val ask: Double?,
    val spreadPct: Double?,
    val markPrice: Double?,
    val indexPrice: Double?,
    val fundingRate: Double?,
    val openInterest: Double?,
    val vol24h: Double?,
    val change24hPct: Double?,
    val timestampMs: Long,
    val status: DataStatus
)

data class MarketBundle(
    val contractSpec: ContractSpec,
    val ticker: MarketTickerSnapshot,
    val candles1m: List<Candle>,
    val candles5m: List<Candle>,
    val orderBook: OrderBookSnapshot?,
    val trades: List<MarketTrade>,
    val candles1mStatus: DataStatus,
    val candles5mStatus: DataStatus,
    val tradesStatus: DataStatus,
    val fetchedAtMs: Long,
    val connectionHealthy: Boolean,
    val feedIssues: List<String>
) {
    val tickerSymbol: String get() = contractSpec.ticker
}

data class IndicatorMetric(
    val name: String,
    val valueDisplay: String,
    val numericValue: Double?,
    val source: String,
    val timeframe: String,
    val parameters: String,
    val formulaVersion: String,
    val status: DataStatus,
    val isProxy: Boolean
)

data class TradeLevels(
    val entryPrice: Double,
    val entryZoneLow: Double,
    val entryZoneHigh: Double,
    val stopLoss: Double,
    val tp1: Double,
    val tp2: Double,
    val tp3: Double,
    val slDistancePct: Double,
    val tp1DistancePct: Double,
    val tp2DistancePct: Double,
    val tp3DistancePct: Double,
    val rrTp1: Double,
    val rrTp2: Double,
    val rrTp3: Double,
    val entryAtr: Double,
    val tickSize: Double,
    val invalidationCondition: String,
    val levelRationale: String,
    val slMethod: String = "Swing + ATR",
    val tp1Method: String = "Resistenza + R:R",
    val tp2Method: String = "Pivot / Swing",
    val tp3Method: String = "Fib 1.618",
    val isBiasProjection: Boolean = false,
    val projectionDirection: SignalDirection = SignalDirection.ATTENDERE
)

data class ProbabilityEstimate(
    val probTp1: Double?,
    val probTp2: Double?,
    val probTp3: Double?,
    val probSl: Double?,
    val validationStatus: ProbValidationStatus,
    val sampleCount: Int,
    val samplePeriod: String,
    val modelVersion: String,
    val reasonIfNd: String
)

data class QuantModelParams(
    val medianLen: Int = 5,
    val sgLen: Int = 9,
    val regLen: Int = 20,
    val atrLen: Int = 14,
    val adxLen: Int = 14,
    val adxSmooth: Int = 14,
    val adxMin: Double = 18.0,
    val volLen: Int = 20,
    val rvolMin: Double = 0.8,
    val coreScoreThreshold: Double = 0.45,
    val advScoreThreshold: Int = 75,
    val advMinDiff: Int = 15,
    val minCoveragePct: Int = 80,
    val maxSpreadPct: Double = 0.15,
    val kSl: Double = 1.2,
    val kTp1: Double = 1.8,
    val kTp2: Double = 2.6,
    val kTp3: Double = 3.5,
    val cooldownBars: Int = 3
)

data class ChartPoint(
    val timestampMs: Long,
    val price: Double,
    val sgValue: Double,
    val volume: Double
)

data class MarketStudySnapshot(
    val displayName: String,
    val quoteCurrency: String,
    val tickSize: Double,
    val contractSize: Double,
    val tradeable: Boolean,
    val bid: Double?,
    val ask: Double?,
    val spreadPct: Double?,
    val markPrice: Double?,
    val indexPrice: Double?,
    val fundingRate: Double?,
    val openInterest: Double?,
    val vol24h: Double?,
    val tickerStatus: DataStatus,
    val orderBookStatus: DataStatus,
    val obi: Double?,
    val topBids: List<OrderBookLevel>,
    val topAsks: List<OrderBookLevel>,
    val totalBidDepth: Double,
    val totalAskDepth: Double,
    val tradesStatus: DataStatus,
    val tradesCount: Int,
    val buyTradesCount: Int,
    val sellTradesCount: Int,
    val candles1mCount: Int,
    val candles5mCount: Int,
    val candles1mStatus: DataStatus,
    val candles5mStatus: DataStatus,
    val feedIssues: List<String>
)

data class AnalysisReport(
    val ticker: String,
    val contractId: String,
    val timeframe: Timeframe,
    val generatedAtUtcMs: Long,
    val feedTimestampUtcMs: Long,
    val connectionHealthy: Boolean,
    val referencePrice: Double,
    val change24hPct: Double?,
    val spreadPct: Double?,
    val trafficLight: TrafficLight,
    val direction: SignalDirection,
    val quantScoreLong: Int,
    val quantScoreShort: Int,
    val coreQuantScore: Double,
    val dataCoveragePct: Int,
    val overallDataQuality: DataStatus,
    val modelVersion: String,
    val levels: TradeLevels?,
    val probability: ProbabilityEstimate,
    val metrics: List<IndicatorMetric>,
    val chartPoints: List<ChartPoint>,
    val summaryIt: String,
    val reasonsFor: List<String>,
    val reasonsAgainst: List<String>,
    val risks: List<String>,
    val missingOrProxyNotes: List<String>,
    val marketSnapshot: MarketStudySnapshot? = null
)
