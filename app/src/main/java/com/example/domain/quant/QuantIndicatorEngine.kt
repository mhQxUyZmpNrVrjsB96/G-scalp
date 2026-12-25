package com.example.domain.quant

import com.example.domain.model.AnalysisReport
import com.example.domain.model.Candle
import com.example.domain.model.ChartPoint
import com.example.domain.model.DataStatus
import com.example.domain.model.IndicatorMetric
import com.example.domain.model.MarketBundle
import com.example.domain.model.MarketStudySnapshot
import com.example.domain.model.OrderBookSnapshot
import com.example.domain.model.ProbValidationStatus
import com.example.domain.model.ProbabilityEstimate
import com.example.domain.model.QuantModelParams
import com.example.domain.model.SignalDirection
import com.example.domain.model.Timeframe
import com.example.domain.model.TrackingStatus
import com.example.domain.model.TradeLevels
import com.example.domain.model.TrafficLight
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sign

data class SgOutput(
    val value: Double,
    val velocity: Double,
    val acceleration: Double
)

data class AdxOutput(
    val adx: Double,
    val plusDi: Double,
    val minusDi: Double
)

data class RegOutput(
    val slope: Double,
    val intercept: Double
)

data class TrackingEvaluationResult(
    val newStatus: TrackingStatus,
    val tp1Hit: Boolean,
    val tp2Hit: Boolean,
    val tp3Hit: Boolean,
    val slHit: Boolean,
    val ambiguous: Boolean,
    val lastCheckedPrice: Double,
    val eventNote: String
)

object QuantIndicatorEngine {

    const val MODEL_VERSION = "qscalp-1.0-adv2"
    const val PROB_MODEL_VERSION = "oos-walkforward-v1"

    fun analyze(
        bundle: MarketBundle,
        timeframe: Timeframe,
        params: QuantModelParams = QuantModelParams(),
        nowUtcMs: Long = System.currentTimeMillis()
    ): AnalysisReport {
        val primaryCandles = if (timeframe == Timeframe.M1) bundle.candles1m else bundle.candles5m
        val secondaryCandles = if (timeframe == Timeframe.M1) bundle.candles5m else bundle.candles1m
        val primaryStatus = if (timeframe == Timeframe.M1) bundle.candles1mStatus else bundle.candles5mStatus
        val secondaryStatus = if (timeframe == Timeframe.M1) bundle.candles5mStatus else bundle.candles1mStatus

        val refPrice = bundle.ticker.lastPrice.takeIf { it > 0.0 }
            ?: primaryCandles.lastOrNull()?.close
            ?: 0.0

        val minRequired = maxOf(params.regLen, params.atrLen * 2, params.adxLen * 2, params.volLen + 2)
        if (primaryCandles.size < minRequired || primaryStatus == DataStatus.MISSING || primaryStatus == DataStatus.INVALID) {
            return buildInvalidReport(
                bundle = bundle,
                timeframe = timeframe,
                nowUtcMs = nowUtcMs,
                refPrice = refPrice,
                reason = "Dati OHLCV ${timeframe.code} insufficienti o non validi su Kraken Derivatives (${primaryCandles.size} candele)."
            )
        }

        val closes = primaryCandles.map { it.close }
        val medianPrice = rollingMedian(closes, params.medianLen)
        val sgSeries = computeSgSeries(closes, params.sgLen)
        val sgLatest = sgSeries.last()
        val atrSeries = computeWilderAtrSeries(primaryCandles, params.atrLen)
        val atr = atrSeries.last().coerceAtLeast(bundle.contractSpec.tickSize)
        val reg = rollingLinearRegression(closes, params.regLen)
        val slopeNorm = reg.slope / atr
        val adxOut = computeWilderAdx(primaryCandles, params.adxLen, params.adxSmooth)
        val rvol = computeRvolCompletedBars(primaryCandles, params.volLen)
        val vwap = computeVwap(primaryCandles)
        val vwapDistNorm = (closes.last() - vwap) / atr

        val deltaProxySmooth = computeDeltaProxyEma5(primaryCandles, bundle.contractSpec.tickSize)

        // Core Pine Script Q-Scalp 1.0 scores [-1, +1]
        val trendScoreCore = clamp(slopeNorm / 0.30, -1.0, 1.0)
        val sgScoreCore = clamp((sgLatest.velocity / atr) / 0.15, -1.0, 1.0)
        val deltaScoreCore = clamp(deltaProxySmooth / 0.35, -1.0, 1.0)
        val rvolScoreCore = clamp((rvol - 1.0) / 1.5, -1.0, 1.0) * sign(deltaProxySmooth)
        val vwapScoreCore = clamp(vwapDistNorm / 0.50, -1.0, 1.0)

        val coreQuantScore = 0.25 * trendScoreCore +
            0.25 * sgScoreCore +
            0.20 * deltaScoreCore +
            0.15 * rvolScoreCore +
            0.15 * vwapScoreCore

        // Secondary timeframe trend confirmation (5m context)
        val secondaryAlignedBull: Boolean?
        val secondaryAlignedBear: Boolean?
        val secondarySlopeNorm: Double?
        if (secondaryCandles.size >= params.regLen + params.atrLen) {
            val secCloses = secondaryCandles.map { it.close }
            val secAtr = computeWilderAtrSeries(secondaryCandles, params.atrLen).last().coerceAtLeast(bundle.contractSpec.tickSize)
            val secSlope = rollingLinearRegression(secCloses, params.regLen).slope / secAtr
            secondarySlopeNorm = secSlope
            secondaryAlignedBull = secSlope > 0.05
            secondaryAlignedBear = secSlope < -0.05
        } else {
            secondarySlopeNorm = null
            secondaryAlignedBull = null
            secondaryAlignedBear = null
        }

        // Real CVD vs Proxy
        val realCvdRatio = computeRealCvdRatio(bundle.trades)
        val cvdIsReal = realCvdRatio != null
        val effectiveDelta = realCvdRatio ?: deltaProxySmooth

        // Order Book Imbalance (OBI)
        val obi = computeObi(bundle.orderBook, depth = 10)

        // Volume Profile POC
        val poc = computeVolumeProfilePoc(primaryCandles)
        val pocDistNorm = if (poc > 0.0) (closes.last() - poc) / atr else 0.0

        // Funding & Open Interest directional bias
        val funding = bundle.ticker.fundingRate
        val openInterest = bundle.ticker.openInterest

        // Advanced Weighted Scoring (0-100) with explicit availability & weight renormalization
        data class Component(val name: String, val weight: Double, val bull01: Double?, val bear01: Double?)

        val sgBull01 = toUnitScore(sgScoreCore, bullish = true)
        val sgBear01 = toUnitScore(sgScoreCore, bullish = false)

        val regAdxScale = clamp(adxOut.adx / 35.0, 0.25, 1.0)
        val regimeAlignBoostBull = if (secondaryAlignedBull == true) 1.0 else if (secondaryAlignedBull == false) 0.4 else 0.75
        val regimeAlignBoostBear = if (secondaryAlignedBear == true) 1.0 else if (secondaryAlignedBear == false) 0.4 else 0.75
        val regBull01 = clamp(toUnitScore(trendScoreCore, true) * regAdxScale * regimeAlignBoostBull, 0.0, 1.0)
        val regBear01 = clamp(toUnitScore(trendScoreCore, false) * regAdxScale * regimeAlignBoostBear, 0.0, 1.0)

        val cvdVolScale = clamp(rvol / 1.5, 0.2, 1.0)
        val cvdBull01 = clamp(toUnitScore(clamp(effectiveDelta / 0.35, -1.0, 1.0), true) * cvdVolScale, 0.0, 1.0)
        val cvdBear01 = clamp(toUnitScore(clamp(effectiveDelta / 0.35, -1.0, 1.0), false) * cvdVolScale, 0.0, 1.0)

        val obiBull01 = obi?.let { clamp(0.5 + it * 1.25, 0.0, 1.0) }
        val obiBear01 = obi?.let { clamp(0.5 - it * 1.25, 0.0, 1.0) }

        val vwapPocCombined = clamp((vwapDistNorm / 0.60) * 0.6 + (pocDistNorm / 0.80) * 0.4, -1.0, 1.0)
        val vwapPocBull01 = toUnitScore(vwapPocCombined, true)
        val vwapPocBear01 = toUnitScore(vwapPocCombined, false)

        val fundingOiBull01: Double?
        val fundingOiBear01: Double?
        if (funding != null && openInterest != null && openInterest > 0.0) {
            // Moderate positive or neutral funding supports trend without extreme crowding
            val fBias = clamp(-funding * 400.0, -0.5, 0.5)
            fundingOiBull01 = clamp(0.55 + fBias, 0.1, 1.0)
            fundingOiBear01 = clamp(0.55 - fBias, 0.1, 1.0)
        } else {
            fundingOiBull01 = null
            fundingOiBear01 = null
        }

        val components = listOf(
            Component("Savitzky-Golay", 0.20, sgBull01, sgBear01),
            Component("Regressione & Regime", 0.20, regBull01, regBear01),
            Component("CVD & Volume", 0.20, cvdBull01, cvdBear01),
            Component("Order Book Imbalance", 0.20, obiBull01, obiBear01),
            Component("VWAP & Volume Profile", 0.10, vwapPocBull01, vwapPocBear01),
            Component("Funding & Open Interest", 0.10, fundingOiBull01, fundingOiBear01)
        )

        val availableWeight = components.filter { it.bull01 != null }.sumOf { it.weight }
        val coveragePct = (availableWeight * 100.0).toInt().coerceIn(0, 100)

        val quantScoreLong = if (availableWeight > 0.0) {
            ((components.sumOf { (it.bull01 ?: 0.0) * it.weight } / availableWeight) * 100.0).toInt().coerceIn(0, 100)
        } else 0

        val quantScoreShort = if (availableWeight > 0.0) {
            ((components.sumOf { (it.bear01 ?: 0.0) * it.weight } / availableWeight) * 100.0).toInt().coerceIn(0, 100)
        } else 0

        val spreadOk = bundle.ticker.spreadPct == null || bundle.ticker.spreadPct <= params.maxSpreadPct
        val feedFresh = bundle.ticker.status == DataStatus.VALID && primaryStatus == DataStatus.VALID

        val coreLongReady = coreQuantScore > params.coreScoreThreshold &&
            slopeNorm > 0.10 &&
            sgLatest.velocity > 0.0 &&
            sgLatest.acceleration > 0.0 &&
            adxOut.adx > params.adxMin &&
            rvol >= params.rvolMin &&
            closes.last() > vwap

        val coreShortReady = coreQuantScore < -params.coreScoreThreshold &&
            slopeNorm < -0.10 &&
            sgLatest.velocity < 0.0 &&
            sgLatest.acceleration < 0.0 &&
            adxOut.adx > params.adxMin &&
            rvol >= params.rvolMin &&
            closes.last() < vwap

        val advLongReady = quantScoreLong >= params.advScoreThreshold &&
            (quantScoreLong - quantScoreShort) >= params.advMinDiff &&
            (secondaryAlignedBull != false)

        val advShortReady = quantScoreShort >= params.advScoreThreshold &&
            (quantScoreShort - quantScoreLong) >= params.advMinDiff &&
            (secondaryAlignedBear != false)

        val coverageOk = coveragePct >= params.minCoveragePct

        val direction: SignalDirection
        val trafficLight: TrafficLight

        when {
            !feedFresh -> {
                direction = SignalDirection.INVALID
                trafficLight = TrafficLight.RED
            }
            !spreadOk || !coverageOk -> {
                direction = SignalDirection.ATTENDERE
                trafficLight = TrafficLight.RED
            }
            advLongReady && coreLongReady -> {
                direction = SignalDirection.LONG
                trafficLight = TrafficLight.GREEN
            }
            advShortReady && coreShortReady -> {
                direction = SignalDirection.SHORT
                trafficLight = TrafficLight.GREEN
            }
            (quantScoreLong >= 65 && quantScoreLong - quantScoreShort >= 10) ||
                (quantScoreShort >= 65 && quantScoreShort - quantScoreLong >= 10) -> {
                direction = SignalDirection.ATTENDERE
                trafficLight = TrafficLight.YELLOW
            }
            else -> {
                direction = SignalDirection.ATTENDERE
                trafficLight = if (adxOut.adx < params.adxMin) TrafficLight.RED else TrafficLight.YELLOW
            }
        }

        val overallQuality = when {
            primaryStatus == DataStatus.STALE || bundle.ticker.status == DataStatus.STALE -> DataStatus.STALE
            !cvdIsReal || secondaryStatus != DataStatus.VALID || obi == null -> DataStatus.PROXY
            else -> DataStatus.VALID
        }

        val levels = if (direction != SignalDirection.INVALID) {
            val isProjected = direction == SignalDirection.ATTENDERE
            val isLongLevels = when (direction) {
                SignalDirection.LONG -> true
                SignalDirection.SHORT -> false
                else -> quantScoreLong >= quantScoreShort
            }
            buildAdaptiveStructureLevels(
                entry = refPrice,
                atr = atr,
                tickSize = bundle.contractSpec.tickSize,
                isLong = isLongLevels,
                primaryCandles = primaryCandles,
                secondaryCandles = secondaryCandles,
                orderBook = bundle.orderBook,
                spreadPct = bundle.ticker.spreadPct,
                vwap = vwap,
                poc = poc,
                adx = adxOut.adx,
                rvol = rvol,
                isBiasProjection = isProjected
            )
        } else null

        val probEstimate = estimateOutOfSampleProbabilities(
            candles = primaryCandles,
            params = params,
            direction = direction
        )

        val metrics = buildMetricsList(
            bundle = bundle,
            timeframe = timeframe,
            params = params,
            medianPrice = medianPrice,
            sgLatest = sgLatest,
            atr = atr,
            slopeNorm = slopeNorm,
            secondarySlopeNorm = secondarySlopeNorm,
            adxOut = adxOut,
            rvol = rvol,
            vwap = vwap,
            vwapDistNorm = vwapDistNorm,
            deltaProxy = deltaProxySmooth,
            realCvdRatio = realCvdRatio,
            obi = obi,
            poc = poc
        )

        val chartPoints = primaryCandles.takeLast(36).mapIndexed { idx, c ->
            val offset = primaryCandles.size - min(36, primaryCandles.size) + idx
            ChartPoint(
                timestampMs = c.timestampMs,
                price = c.close,
                sgValue = sgSeries[offset].value,
                volume = c.volume
            )
        }

        val (summaryIt, reasonsFor, reasonsAgainst, risks, missingNotes) = buildExplanations(
            bundle = bundle,
            timeframe = timeframe,
            direction = direction,
            trafficLight = trafficLight,
            quantScoreLong = quantScoreLong,
            quantScoreShort = quantScoreShort,
            coveragePct = coveragePct,
            adx = adxOut.adx,
            rvol = rvol,
            slopeNorm = slopeNorm,
            sg = sgLatest,
            obi = obi,
            cvdIsReal = cvdIsReal,
            secondaryAlignedBull = secondaryAlignedBull,
            secondaryAlignedBear = secondaryAlignedBear,
            params = params
        )

        return AnalysisReport(
            ticker = bundle.contractSpec.ticker,
            contractId = bundle.contractSpec.contractId,
            timeframe = timeframe,
            generatedAtUtcMs = nowUtcMs,
            feedTimestampUtcMs = bundle.ticker.timestampMs,
            connectionHealthy = bundle.connectionHealthy,
            referencePrice = refPrice,
            change24hPct = bundle.ticker.change24hPct,
            spreadPct = bundle.ticker.spreadPct,
            trafficLight = trafficLight,
            direction = direction,
            quantScoreLong = quantScoreLong,
            quantScoreShort = quantScoreShort,
            coreQuantScore = coreQuantScore,
            dataCoveragePct = coveragePct,
            overallDataQuality = overallQuality,
            modelVersion = MODEL_VERSION,
            levels = levels,
            probability = probEstimate,
            metrics = metrics,
            chartPoints = chartPoints,
            summaryIt = summaryIt,
            reasonsFor = reasonsFor,
            reasonsAgainst = reasonsAgainst,
            risks = risks,
            missingOrProxyNotes = missingNotes,
            marketSnapshot = buildStudySnapshot(bundle, obi)
        )
    }

    private fun buildInvalidReport(
        bundle: MarketBundle,
        timeframe: Timeframe,
        nowUtcMs: Long,
        refPrice: Double,
        reason: String
    ): AnalysisReport {
        return AnalysisReport(
            ticker = bundle.contractSpec.ticker,
            contractId = bundle.contractSpec.contractId,
            timeframe = timeframe,
            generatedAtUtcMs = nowUtcMs,
            feedTimestampUtcMs = bundle.ticker.timestampMs,
            connectionHealthy = false,
            referencePrice = refPrice,
            change24hPct = bundle.ticker.change24hPct,
            spreadPct = bundle.ticker.spreadPct,
            trafficLight = TrafficLight.RED,
            direction = SignalDirection.INVALID,
            quantScoreLong = 0,
            quantScoreShort = 0,
            coreQuantScore = 0.0,
            dataCoveragePct = 0,
            overallDataQuality = DataStatus.INVALID,
            modelVersion = MODEL_VERSION,
            levels = null,
            probability = ProbabilityEstimate(
                probTp1 = null,
                probTp2 = null,
                probTp3 = null,
                probSl = null,
                validationStatus = ProbValidationStatus.UNVALIDATED_ND,
                sampleCount = 0,
                samplePeriod = "N/D",
                modelVersion = PROB_MODEL_VERSION,
                reasonIfNd = "Analisi non valida per dati insufficienti o feed obsoleto."
            ),
            metrics = emptyList(),
            chartPoints = emptyList(),
            summaryIt = "ANALISI NON VALIDA: $reason Nessun livello operativo calcolato per sicurezza.",
            reasonsFor = emptyList(),
            reasonsAgainst = listOf(reason),
            risks = bundle.feedIssues.ifEmpty { listOf(reason) },
            missingOrProxyNotes = bundle.feedIssues,
            marketSnapshot = buildStudySnapshot(bundle, computeObi(bundle.orderBook, depth = 10))
        )
    }

    private fun buildStudySnapshot(
        bundle: MarketBundle,
        obi: Double?
    ): MarketStudySnapshot {
        val ob = bundle.orderBook
        val bids = ob?.bids.orEmpty()
        val asks = ob?.asks.orEmpty()
        val buyCount = bundle.trades.count { it.side == "buy" }
        val sellCount = bundle.trades.count { it.side == "sell" }
        return MarketStudySnapshot(
            displayName = bundle.contractSpec.displayName,
            quoteCurrency = bundle.contractSpec.quoteCurrency,
            tickSize = bundle.contractSpec.tickSize,
            contractSize = bundle.contractSpec.contractSize,
            tradeable = bundle.contractSpec.tradeable,
            bid = bundle.ticker.bid,
            ask = bundle.ticker.ask,
            spreadPct = bundle.ticker.spreadPct,
            markPrice = bundle.ticker.markPrice,
            indexPrice = bundle.ticker.indexPrice,
            fundingRate = bundle.ticker.fundingRate,
            openInterest = bundle.ticker.openInterest,
            vol24h = bundle.ticker.vol24h,
            tickerStatus = bundle.ticker.status,
            orderBookStatus = ob?.status ?: DataStatus.MISSING,
            obi = obi,
            topBids = bids.take(5),
            topAsks = asks.take(5),
            totalBidDepth = bids.take(10).sumOf { it.size },
            totalAskDepth = asks.take(10).sumOf { it.size },
            tradesStatus = bundle.tradesStatus,
            tradesCount = bundle.trades.size,
            buyTradesCount = buyCount,
            sellTradesCount = sellCount,
            candles1mCount = bundle.candles1m.size,
            candles5mCount = bundle.candles5m.size,
            candles1mStatus = bundle.candles1mStatus,
            candles5mStatus = bundle.candles5mStatus,
            feedIssues = bundle.feedIssues
        )
    }

    private data class PriceAnchor(val price: Double, val label: String, val priority: Int)
    private data class VolumeProfileLevels(val poc: Double, val vah: Double, val valLow: Double)
    private data class FloorPivots(
        val pivot: Double,
        val r1: Double,
        val r2: Double,
        val r3: Double,
        val s1: Double,
        val s2: Double,
        val s3: Double
    )

    private fun buildAdaptiveStructureLevels(
        entry: Double,
        atr: Double,
        tickSize: Double,
        isLong: Boolean,
        primaryCandles: List<Candle>,
        secondaryCandles: List<Candle>,
        orderBook: OrderBookSnapshot?,
        spreadPct: Double?,
        vwap: Double,
        poc: Double,
        adx: Double,
        rvol: Double,
        isBiasProjection: Boolean
    ): TradeLevels {
        val dir = if (isLong) 1.0 else -1.0
        val safeAtr = atr.coerceAtLeast(tickSize * 2.0)
        val spreadAbs = ((spreadPct ?: 0.04) / 100.0) * entry
        val volatilityBump = if (adx >= 28.0 || rvol >= 1.5) 0.10 * safeAtr else 0.0
        val stopBuffer = 0.25 * safeAtr + spreadAbs + volatilityBump

        val minSlDist = max(0.85 * safeAtr, max(spreadAbs * 3.0, tickSize * 4.0))
        val maxSlDist = min(2.60 * safeAtr, entry * 0.025).coerceAtLeast(minSlDist + tickSize * 2.0)

        // --- 1. STOP LOSS: Swing structure + L2 Liquidity Wall + ATR/Spread buffer ---
        val swingWindow = primaryCandles.takeLast(45)
        val secSwingWindow = secondaryCandles.takeLast(24)

        val structuralSlCandidates = mutableListOf<PriceAnchor>()
        if (isLong) {
            detectSwingLows(swingWindow).filter { it < entry }.forEach {
                structuralSlCandidates.add(PriceAnchor(it - stopBuffer, "Swing Low 1m + ATR", priority = 2))
            }
            detectSwingLows(secSwingWindow).filter { it < entry }.forEach {
                structuralSlCandidates.add(PriceAnchor(it - stopBuffer, "Swing Low HTF + ATR", priority = 3))
            }
            val recentLow = swingWindow.takeLast(12).minOfOrNull { it.low }
            if (recentLow != null && recentLow < entry) {
                structuralSlCandidates.add(PriceAnchor(recentLow - stopBuffer, "Minimo locale + ATR", priority = 1))
            }
            findOrderBookWall(orderBook, entry, wantBelow = true, atr = safeAtr)?.let { wall ->
                structuralSlCandidates.add(PriceAnchor(wall - 0.18 * safeAtr - spreadAbs, "Muro Bid L2 + buffer", priority = 4))
            }
        } else {
            detectSwingHighs(swingWindow).filter { it > entry }.forEach {
                structuralSlCandidates.add(PriceAnchor(it + stopBuffer, "Swing High 1m + ATR", priority = 2))
            }
            detectSwingHighs(secSwingWindow).filter { it > entry }.forEach {
                structuralSlCandidates.add(PriceAnchor(it + stopBuffer, "Swing High HTF + ATR", priority = 3))
            }
            val recentHigh = swingWindow.takeLast(12).maxOfOrNull { it.high }
            if (recentHigh != null && recentHigh > entry) {
                structuralSlCandidates.add(PriceAnchor(recentHigh + stopBuffer, "Massimo locale + ATR", priority = 1))
            }
            findOrderBookWall(orderBook, entry, wantBelow = false, atr = safeAtr)?.let { wall ->
                structuralSlCandidates.add(PriceAnchor(wall + 0.18 * safeAtr + spreadAbs, "Muro Ask L2 + buffer", priority = 4))
            }
        }

        val validSlAnchors = structuralSlCandidates.filter { cand ->
            val dist = abs(entry - cand.price)
            dist in minSlDist..maxSlDist
        }

        val chosenSl = validSlAnchors
            .sortedWith(compareByDescending<PriceAnchor> { it.priority }.thenBy { abs(entry - it.price) })
            .firstOrNull()
            ?: run {
                val fallbackDist = (1.30 * safeAtr + volatilityBump).coerceIn(minSlDist, maxSlDist)
                PriceAnchor(entry - dir * fallbackDist, "ATR volatilità + spread", priority = 0)
            }

        val sl = roundToTick(chosenSl.price, tickSize)
        val riskDist = abs(entry - sl).coerceAtLeast(tickSize * 2.0)

        // --- 2. TAKE PROFIT 1 / 2 / 3: Confluence of Swings, Pivots, VP (POC/VAH/VAL), VWAP, L2 Walls, Fibonacci ---
        val vp = computeVolumeProfileLevels(primaryCandles.takeLast(80))
        val pivots = computeFloorPivots(primaryCandles.takeLast(96))
        val targetCandidates = mutableListOf<PriceAnchor>()

        fun addIfAhead(rawPrice: Double, label: String, priority: Int, frontRunFactor: Double = 0.06) {
            val isAhead = if (isLong) rawPrice > entry else rawPrice < entry
            if (!isAhead || rawPrice <= 0.0) return
            val dist = abs(rawPrice - entry)
            val frontRun = min(dist * 0.08, safeAtr * frontRunFactor)
            val adjusted = if (isLong) rawPrice - frontRun else rawPrice + frontRun
            if ((isLong && adjusted > entry) || (!isLong && adjusted < entry)) {
                targetCandidates.add(PriceAnchor(adjusted, label, priority))
            }
        }

        // Order Book opposing liquidity walls (highest fill priority)
        findOrderBookWall(orderBook, entry, wantBelow = !isLong, atr = safeAtr)?.let { wall ->
            addIfAhead(wall, if (isLong) "Muro Ask L2" else "Muro Bid L2", priority = 5, frontRunFactor = 0.12)
        }

        // Structural swings
        val swingHighs = detectSwingHighs(primaryCandles.takeLast(60)) + detectSwingHighs(secondaryCandles.takeLast(30))
        val swingLows = detectSwingLows(primaryCandles.takeLast(60)) + detectSwingLows(secondaryCandles.takeLast(30))
        if (isLong) {
            swingHighs.forEach { addIfAhead(it, "Swing High", priority = 4, frontRunFactor = 0.08) }
        } else {
            swingLows.forEach { addIfAhead(it, "Swing Low", priority = 4, frontRunFactor = 0.08) }
        }

        // Classic Floor Pivots
        if (pivots != null) {
            addIfAhead(pivots.pivot, "Pivot P", priority = 3)
            if (isLong) {
                addIfAhead(pivots.r1, "Pivot R1", priority = 4)
                addIfAhead(pivots.r2, "Pivot R2", priority = 4)
                addIfAhead(pivots.r3, "Pivot R3", priority = 3)
            } else {
                addIfAhead(pivots.s1, "Pivot S1", priority = 4)
                addIfAhead(pivots.s2, "Pivot S2", priority = 4)
                addIfAhead(pivots.s3, "Pivot S3", priority = 3)
            }
        }

        // Volume Profile & VWAP magnets
        addIfAhead(poc, "Volume POC", priority = 4)
        addIfAhead(vp.vah, "Val. Area High", priority = 3)
        addIfAhead(vp.valLow, "Val. Area Low", priority = 3)
        addIfAhead(vwap, "VWAP", priority = 3)

        // Fibonacci extensions from recent impulse leg (or risk leg fallback)
        val legLow = swingWindow.takeLast(24).minOfOrNull { it.low } ?: (entry - riskDist)
        val legHigh = swingWindow.takeLast(24).maxOfOrNull { it.high } ?: (entry + riskDist)
        val impulseRange = max(legHigh - legLow, riskDist)
        addIfAhead(entry + dir * impulseRange * 0.618, "Fib 0.618", priority = 2, frontRunFactor = 0.0)
        addIfAhead(entry + dir * impulseRange * 1.272, "Fib 1.272", priority = 3, frontRunFactor = 0.0)
        addIfAhead(entry + dir * impulseRange * 1.618, "Fib 1.618", priority = 3, frontRunFactor = 0.0)
        addIfAhead(entry + dir * impulseRange * 2.618, "Fib 2.618", priority = 2, frontRunFactor = 0.0)

        val sortedTargets = targetCandidates.sortedBy { abs(it.price - entry) }

        fun pickTarget(minDist: Double, maxDist: Double, fallbackDist: Double, fallbackLabel: String): PriceAnchor {
            val inBand = sortedTargets.filter {
                val d = abs(it.price - entry)
                d in minDist..maxDist
            }
            if (inBand.isNotEmpty()) {
                return inBand.sortedWith(
                    compareByDescending<PriceAnchor> { it.priority }.thenBy { abs(it.price - entry) }
                ).first()
            }
            return PriceAnchor(entry + dir * fallbackDist, fallbackLabel, priority = 0)
        }

        val runnerMult = if (adx >= 25.0) 3.10 else if (adx < 20.0) 2.40 else 2.80

        val tp1Anchor = pickTarget(
            minDist = max(1.15 * riskDist, spreadAbs * 4.0),
            maxDist = max(1.85 * riskDist, 2.2 * safeAtr),
            fallbackDist = max(1.30 * riskDist, 1.45 * safeAtr),
            fallbackLabel = "R:R 1.3 · ATR"
        )
        val tp1 = roundToTick(tp1Anchor.price, tickSize)
        val tp1Dist = abs(tp1 - entry)

        val tp2Min = max(tp1Dist + max(0.55 * riskDist, 0.55 * safeAtr), 1.95 * riskDist)
        val tp2Anchor = pickTarget(
            minDist = tp2Min,
            maxDist = max(tp2Min + 1.4 * riskDist, 3.8 * safeAtr),
            fallbackDist = max(2.15 * riskDist, tp1Dist + 0.85 * safeAtr),
            fallbackLabel = "R:R 2.2 · Struttura"
        )
        val tp2 = roundToTick(tp2Anchor.price, tickSize)
        val tp2Dist = abs(tp2 - entry)

        val tp3Min = max(tp2Dist + max(0.60 * riskDist, 0.65 * safeAtr), runnerMult * riskDist)
        val tp3Anchor = pickTarget(
            minDist = tp3Min,
            maxDist = max(tp3Min + 2.2 * riskDist, 6.0 * safeAtr),
            fallbackDist = max(runnerMult * riskDist, tp2Dist + 1.0 * safeAtr),
            fallbackLabel = if (adx >= 25.0) "Estensione Trend" else "Fib 1.618"
        )
        val tp3 = roundToTick(tp3Anchor.price, tickSize)

        val zonePad = 0.12 * safeAtr
        val zoneLow = roundToTick(entry - zonePad, tickSize)
        val zoneHigh = roundToTick(entry + zonePad, tickSize)

        val slPct = (abs(entry - sl) / entry) * 100.0
        val tp1Pct = (abs(tp1 - entry) / entry) * 100.0
        val tp2Pct = (abs(tp2 - entry) / entry) * 100.0
        val tp3Pct = (abs(tp3 - entry) / entry) * 100.0

        val inv = if (isLong) {
            "Chiusura sotto SL (${formatPrice(sl)}, ${chosenSl.label}) o perdita netta del VWAP (${formatPrice(vwap)})."
        } else {
            "Chiusura sopra SL (${formatPrice(sl)}, ${chosenSl.label}) o recupero netto sopra VWAP (${formatPrice(vwap)})."
        }
        val modeTag = if (isBiasProjection) "Stima automatica su bias ${if (isLong) "LONG" else "SHORT"} (segnale non ancora confermato)." else "Livelli esecutivi automatici calcolati su struttura reale."
        val rationale = "$modeTag SL: ${chosenSl.label} · TP1: ${tp1Anchor.label} · TP2: ${tp2Anchor.label} · TP3: ${tp3Anchor.label} · ATR(${formatPrice(safeAtr)})."

        return TradeLevels(
            entryPrice = roundToTick(entry, tickSize),
            entryZoneLow = min(zoneLow, zoneHigh),
            entryZoneHigh = max(zoneLow, zoneHigh),
            stopLoss = sl,
            tp1 = tp1,
            tp2 = tp2,
            tp3 = tp3,
            slDistancePct = slPct,
            tp1DistancePct = tp1Pct,
            tp2DistancePct = tp2Pct,
            tp3DistancePct = tp3Pct,
            rrTp1 = abs(tp1 - entry) / riskDist,
            rrTp2 = abs(tp2 - entry) / riskDist,
            rrTp3 = abs(tp3 - entry) / riskDist,
            entryAtr = safeAtr,
            tickSize = tickSize,
            invalidationCondition = inv,
            levelRationale = rationale,
            slMethod = chosenSl.label,
            tp1Method = tp1Anchor.label,
            tp2Method = tp2Anchor.label,
            tp3Method = tp3Anchor.label,
            isBiasProjection = isBiasProjection,
            projectionDirection = if (isLong) SignalDirection.LONG else SignalDirection.SHORT
        )
    }

    private fun detectSwingLows(candles: List<Candle>, wings: Int = 2): List<Double> {
        if (candles.size < wings * 2 + 1) return emptyList()
        val lows = mutableListOf<Double>()
        for (i in wings until candles.size - wings) {
            val center = candles[i].low
            val isSwing = (i - wings..i + wings).all { idx -> idx == i || center <= candles[idx].low }
            if (isSwing) lows.add(center)
        }
        return lows
    }

    private fun detectSwingHighs(candles: List<Candle>, wings: Int = 2): List<Double> {
        if (candles.size < wings * 2 + 1) return emptyList()
        val highs = mutableListOf<Double>()
        for (i in wings until candles.size - wings) {
            val center = candles[i].high
            val isSwing = (i - wings..i + wings).all { idx -> idx == i || center >= candles[idx].high }
            if (isSwing) highs.add(center)
        }
        return highs
    }

    private fun computeFloorPivots(candles: List<Candle>): FloorPivots? {
        if (candles.size < 10) return null
        val h = candles.maxOf { it.high }
        val l = candles.minOf { it.low }
        val c = candles.last().close
        val range = h - l
        if (range <= 0.0) return null
        val p = (h + l + c) / 3.0
        return FloorPivots(
            pivot = p,
            r1 = 2.0 * p - l,
            r2 = p + range,
            r3 = h + 2.0 * (p - l),
            s1 = 2.0 * p - h,
            s2 = p - range,
            s3 = l - 2.0 * (h - p)
        )
    }

    private fun computeVolumeProfileLevels(candles: List<Candle>, bins: Int = 24): VolumeProfileLevels {
        if (candles.isEmpty()) return VolumeProfileLevels(0.0, 0.0, 0.0)
        val minLow = candles.minOf { it.low }
        val maxHigh = candles.maxOf { it.high }
        val span = maxHigh - minLow
        if (span <= 0.0) {
            val p = candles.last().close
            return VolumeProfileLevels(p, p, p)
        }
        val step = span / bins
        val bucketVol = DoubleArray(bins)
        for (c in candles) {
            val hlc3 = (c.high + c.low + c.close) / 3.0
            val idx = ((hlc3 - minLow) / step).toInt().coerceIn(0, bins - 1)
            bucketVol[idx] += c.volume
        }
        val totalVol = bucketVol.sum()
        val pocIdx = bucketVol.indices.maxByOrNull { bucketVol[it] } ?: 0
        var lowIdx = pocIdx
        var highIdx = pocIdx
        var accVol = bucketVol[pocIdx]
        val targetVol = totalVol * 0.70
        while (accVol < targetVol && (lowIdx > 0 || highIdx < bins - 1)) {
            val nextLowVol = if (lowIdx > 0) bucketVol[lowIdx - 1] else -1.0
            val nextHighVol = if (highIdx < bins - 1) bucketVol[highIdx + 1] else -1.0
            if (nextHighVol >= nextLowVol && highIdx < bins - 1) {
                highIdx++
                accVol += bucketVol[highIdx]
            } else if (lowIdx > 0) {
                lowIdx--
                accVol += bucketVol[lowIdx]
            } else {
                break
            }
        }
        return VolumeProfileLevels(
            poc = minLow + (pocIdx + 0.5) * step,
            vah = minLow + (highIdx + 1.0) * step,
            valLow = minLow + lowIdx * step
        )
    }

    private fun findOrderBookWall(
        orderBook: OrderBookSnapshot?,
        entry: Double,
        wantBelow: Boolean,
        atr: Double
    ): Double? {
        if (orderBook == null || orderBook.status != DataStatus.VALID) return null
        val levels = (if (wantBelow) orderBook.bids else orderBook.asks)
            .take(20)
            .filter { if (wantBelow) it.price < entry else it.price > entry }
        if (levels.size < 3) return null
        val sizes = levels.map { it.size }.sorted()
        val medianSize = sizes[sizes.size / 2].coerceAtLeast(1e-8)
        val wall = levels
            .filter { it.size >= medianSize * 2.1 && abs(it.price - entry) <= atr * 4.0 }
            .maxByOrNull { it.size }
        return wall?.price
    }

    /**
     * Strict out-of-sample walk-forward probability estimator.
     * Never invents probabilities: returns UNVALIDATED_ND unless >= 30 comparable
     * out-of-sample signals exist in the chronologically separated test slice.
     */
    fun estimateOutOfSampleProbabilities(
        candles: List<Candle>,
        params: QuantModelParams,
        direction: SignalDirection
    ): ProbabilityEstimate {
        if (direction != SignalDirection.LONG && direction != SignalDirection.SHORT) {
            return ProbabilityEstimate(
                probTp1 = null,
                probTp2 = null,
                probTp3 = null,
                probSl = null,
                validationStatus = ProbValidationStatus.UNVALIDATED_ND,
                sampleCount = 0,
                samplePeriod = "N/D",
                modelVersion = PROB_MODEL_VERSION,
                reasonIfNd = "Nessun setup direzionale attivo (stato ${direction.name})."
            )
        }

        val warmup = maxOf(params.regLen, params.atrLen * 2, params.volLen + 2)
        if (candles.size < warmup + 60) {
            return ProbabilityEstimate(
                probTp1 = null,
                probTp2 = null,
                probTp3 = null,
                probSl = null,
                validationStatus = ProbValidationStatus.UNVALIDATED_ND,
                sampleCount = 0,
                samplePeriod = "${candles.size} barre",
                modelVersion = PROB_MODEL_VERSION,
                reasonIfNd = "Storico live (${candles.size} barre) insufficiente per validazione out-of-sample (minimo 30 segnali comparabili nel test fold)."
            )
        }

        val splitIdx = warmup + ((candles.size - warmup) / 2)
        val atrSeries = computeWilderAtrSeries(candles, params.atrLen)
        val closes = candles.map { it.close }
        val sgSeries = computeSgSeries(closes, params.sgLen)

        var oosCases = 0
        var tp1Hits = 0
        var tp2Hits = 0
        var tp3Hits = 0
        var slHits = 0
        var cooldownUntil = splitIdx

        val wantLong = direction == SignalDirection.LONG

        for (i in splitIdx until candles.size - 5) {
            if (i < cooldownUntil) continue
            val windowCandles = candles.subList(0, i + 1)
            val windowCloses = closes.subList(0, i + 1)
            val atr = atrSeries[i].coerceAtLeast(1e-8)
            val slopeNorm = rollingLinearRegression(windowCloses, params.regLen).slope / atr
            val sg = sgSeries[i]
            val rvol = computeRvolCompletedBars(windowCandles, params.volLen)
            val vwap = computeVwap(windowCandles)
            val matches = if (wantLong) {
                slopeNorm > 0.10 && sg.velocity > 0.0 && sg.acceleration > 0.0 && rvol >= params.rvolMin && closes[i] > vwap
            } else {
                slopeNorm < -0.10 && sg.velocity < 0.0 && sg.acceleration < 0.0 && rvol >= params.rvolMin && closes[i] < vwap
            }
            if (!matches) continue

            val entry = closes[i]
            val dir = if (wantLong) 1.0 else -1.0
            val sl = entry - dir * params.kSl * atr
            val tp1 = entry + dir * params.kTp1 * atr
            val tp2 = entry + dir * params.kTp2 * atr
            val tp3 = entry + dir * params.kTp3 * atr

            var hitTp1 = false
            var hitTp2 = false
            var hitTp3 = false
            var hitSl = false
            var ambiguous = false

            for (j in (i + 1) until min(candles.size, i + 31)) {
                val c = candles[j]
                val barHitSl = if (wantLong) c.low <= sl else c.high >= sl
                val barHitTp1 = if (wantLong) c.high >= tp1 else c.low <= tp1
                val barHitTp2 = if (wantLong) c.high >= tp2 else c.low <= tp2
                val barHitTp3 = if (wantLong) c.high >= tp3 else c.low <= tp3

                if (barHitSl && (barHitTp1 || barHitTp2 || barHitTp3)) {
                    ambiguous = true
                    break
                }
                if (barHitSl) {
                    hitSl = true
                    break
                }
                if (barHitTp1) hitTp1 = true
                if (barHitTp2) hitTp2 = true
                if (barHitTp3) {
                    hitTp3 = true
                    break
                }
            }

            if (!ambiguous && (hitSl || hitTp1)) {
                oosCases++
                if (hitTp1) tp1Hits++
                if (hitTp2) tp2Hits++
                if (hitTp3) tp3Hits++
                if (hitSl) slHits++
                cooldownUntil = i + params.cooldownBars
            }
        }

        if (oosCases < 30) {
            return ProbabilityEstimate(
                probTp1 = null,
                probTp2 = null,
                probTp3 = null,
                probSl = null,
                validationStatus = ProbValidationStatus.UNVALIDATED_ND,
                sampleCount = oosCases,
                samplePeriod = "Ultime ${candles.size - splitIdx} barre OOS",
                modelVersion = PROB_MODEL_VERSION,
                reasonIfNd = "Campione out-of-sample insufficiente ($oosCases/30 casi comparabili): probabilità non stimate (N/D)."
            )
        }

        val denom = oosCases.toDouble()
        return ProbabilityEstimate(
            probTp1 = (tp1Hits / denom) * 100.0,
            probTp2 = (tp2Hits / denom) * 100.0,
            probTp3 = (tp3Hits / denom) * 100.0,
            probSl = (slHits / denom) * 100.0,
            validationStatus = ProbValidationStatus.VALIDATED,
            sampleCount = oosCases,
            samplePeriod = "Ultime ${candles.size - splitIdx} barre OOS",
            modelVersion = PROB_MODEL_VERSION,
            reasonIfNd = ""
        )
    }

    /**
     * Evaluates virtual tracking of an immutable saved PredictionRecord against
     * subsequent completed/live OHLC candles. Marks AMBIGUOUS if TP & SL touch
     * within the same candle without granular tick ordering.
     */
    fun evaluatePredictionAgainstCandles(
        direction: SignalDirection,
        stopLoss: Double,
        tp1: Double,
        tp2: Double,
        tp3: Double,
        createdAtMs: Long,
        expiryEpochMs: Long,
        initialStatus: TrackingStatus,
        initialTp1Hit: Boolean,
        initialTp2Hit: Boolean,
        initialTp3Hit: Boolean,
        initialSlHit: Boolean,
        candlesAfterCreation: List<Candle>,
        nowMs: Long
    ): TrackingEvaluationResult {
        if (initialStatus.isTerminal) {
            return TrackingEvaluationResult(
                newStatus = initialStatus,
                tp1Hit = initialTp1Hit,
                tp2Hit = initialTp2Hit,
                tp3Hit = initialTp3Hit,
                slHit = initialSlHit,
                ambiguous = initialStatus == TrackingStatus.AMBIGUOUS,
                lastCheckedPrice = candlesAfterCreation.lastOrNull()?.close ?: 0.0,
                eventNote = "Stato terminale bloccato (${initialStatus.labelIt})"
            )
        }
        if (direction != SignalDirection.LONG && direction != SignalDirection.SHORT) {
            return TrackingEvaluationResult(
                newStatus = TrackingStatus.INVALIDATED,
                tp1Hit = false,
                tp2Hit = false,
                tp3Hit = false,
                slHit = false,
                ambiguous = false,
                lastCheckedPrice = candlesAfterCreation.lastOrNull()?.close ?: 0.0,
                eventNote = "Segnale non direzionale"
            )
        }

        val relevant = candlesAfterCreation.filter { it.timestampMs >= createdAtMs }
        val lastPrice = relevant.lastOrNull()?.close ?: candlesAfterCreation.lastOrNull()?.close ?: 0.0
        val isLong = direction == SignalDirection.LONG

        var tp1Hit = initialTp1Hit
        var tp2Hit = initialTp2Hit
        var tp3Hit = initialTp3Hit
        var slHit = initialSlHit

        for (c in relevant) {
            val hitSl = if (isLong) c.low <= stopLoss else c.high >= stopLoss
            val hitTp1 = if (isLong) c.high >= tp1 else c.low <= tp1
            val hitTp2 = if (isLong) c.high >= tp2 else c.low <= tp2
            val hitTp3 = if (isLong) c.high >= tp3 else c.low <= tp3

            // Same-candle ambiguity guard: if SL and an unreached target both touch inside the same OHLC bar
            if (hitSl && ((!tp1Hit && hitTp1) || (!tp2Hit && hitTp2) || (!tp3Hit && hitTp3))) {
                return TrackingEvaluationResult(
                    newStatus = TrackingStatus.AMBIGUOUS,
                    tp1Hit = tp1Hit,
                    tp2Hit = tp2Hit,
                    tp3Hit = tp3Hit,
                    slHit = false,
                    ambiguous = true,
                    lastCheckedPrice = c.close,
                    eventNote = "AMBIGUOUS: TP e SL toccati nella stessa candela OHLC"
                )
            }

            if (hitSl) {
                slHit = true
                return TrackingEvaluationResult(
                    newStatus = TrackingStatus.STOP_HIT,
                    tp1Hit = tp1Hit,
                    tp2Hit = tp2Hit,
                    tp3Hit = tp3Hit,
                    slHit = true,
                    ambiguous = false,
                    lastCheckedPrice = stopLoss,
                    eventNote = "Stop Loss raggiunto a ${formatPrice(stopLoss)}"
                )
            }

            if (hitTp1) tp1Hit = true
            if (hitTp2) tp2Hit = true
            if (hitTp3) {
                tp3Hit = true
                return TrackingEvaluationResult(
                    newStatus = TrackingStatus.TARGET_3_HIT,
                    tp1Hit = true,
                    tp2Hit = true,
                    tp3Hit = true,
                    slHit = false,
                    ambiguous = false,
                    lastCheckedPrice = tp3,
                    eventNote = "TP3 raggiunto a ${formatPrice(tp3)}"
                )
            }
        }

        if (nowMs >= expiryEpochMs) {
            return TrackingEvaluationResult(
                newStatus = TrackingStatus.EXPIRED,
                tp1Hit = tp1Hit,
                tp2Hit = tp2Hit,
                tp3Hit = tp3Hit,
                slHit = false,
                ambiguous = false,
                lastCheckedPrice = lastPrice,
                eventNote = "Orizzonte temporale scaduto"
            )
        }

        val currentStatus = when {
            tp2Hit -> TrackingStatus.TARGET_2_HIT
            tp1Hit -> TrackingStatus.TARGET_1_HIT
            relevant.isNotEmpty() -> TrackingStatus.ACTIVE
            else -> TrackingStatus.WATCHING
        }

        val note = when (currentStatus) {
            TrackingStatus.TARGET_2_HIT -> "TP2 raggiunto, monitoraggio verso TP3"
            TrackingStatus.TARGET_1_HIT -> "TP1 raggiunto, monitoraggio verso TP2"
            TrackingStatus.ACTIVE -> "Tracking virtuale attivo (${formatPrice(lastPrice)})"
            else -> "In attesa di nuove candele"
        }

        return TrackingEvaluationResult(
            newStatus = currentStatus,
            tp1Hit = tp1Hit,
            tp2Hit = tp2Hit,
            tp3Hit = tp3Hit,
            slHit = false,
            ambiguous = false,
            lastCheckedPrice = lastPrice,
            eventNote = note
        )
    }

    // --- Deterministic Quantitative Math Functions ---

    fun rollingMedian(values: List<Double>, len: Int): Double {
        if (values.isEmpty()) return 0.0
        val slice = values.takeLast(len).sorted()
        val mid = slice.size / 2
        return if (slice.size % 2 == 1) slice[mid] else (slice[mid - 1] + slice[mid]) / 2.0
    }

    /**
     * Causal trailing quadratic Savitzky-Golay filter.
     * Fits y(x) = c0 + c1*x + c2*x^2 by ordinary least squares over x in [-(len-1)..0].
     * Zero look-ahead bias: uses only past and current points.
     */
    fun computeSgSeries(values: List<Double>, len: Int): List<SgOutput> {
        if (values.isEmpty()) return emptyList()
        val n = len.coerceAtLeast(3)
        // Precompute normal matrix for x = -(n-1)..0
        var s0 = 0.0
        var s1 = 0.0
        var s2 = 0.0
        var s3 = 0.0
        var s4 = 0.0
        for (k in 0 until n) {
            val x = (k - (n - 1)).toDouble()
            val x2 = x * x
            s0 += 1.0
            s1 += x
            s2 += x2
            s3 += x2 * x
            s4 += x2 * x2
        }
        val m = arrayOf(
            doubleArrayOf(s0, s1, s2),
            doubleArrayOf(s1, s2, s3),
            doubleArrayOf(s2, s3, s4)
        )
        val inv = invert3x3(m)

        return values.indices.map { idx ->
            if (idx < n - 1) {
                SgOutput(values[idx], 0.0, 0.0)
            } else {
                var b0 = 0.0
                var b1 = 0.0
                var b2 = 0.0
                for (k in 0 until n) {
                    val x = (k - (n - 1)).toDouble()
                    val y = values[idx - (n - 1) + k]
                    b0 += y
                    b1 += x * y
                    b2 += x * x * y
                }
                val c0 = inv[0][0] * b0 + inv[0][1] * b1 + inv[0][2] * b2
                val c1 = inv[1][0] * b0 + inv[1][1] * b1 + inv[1][2] * b2
                val c2 = inv[2][0] * b0 + inv[2][1] * b1 + inv[2][2] * b2
                // At x = 0: value = c0, dy/dx = c1, d2y/dx2 = 2 * c2
                SgOutput(value = c0, velocity = c1, acceleration = 2.0 * c2)
            }
        }
    }

    fun computeWilderAtrSeries(candles: List<Candle>, len: Int): List<Double> {
        if (candles.isEmpty()) return emptyList()
        val trs = DoubleArray(candles.size)
        trs[0] = candles[0].high - candles[0].low
        for (i in 1 until candles.size) {
            val h = candles[i].high
            val l = candles[i].low
            val prevC = candles[i - 1].close
            trs[i] = maxOf(h - l, abs(h - prevC), abs(l - prevC))
        }
        val atr = MutableList(candles.size) { 0.0 }
        val period = len.coerceAtLeast(1)
        var running = 0.0
        for (i in candles.indices) {
            if (i < period) {
                running += trs[i]
                atr[i] = running / (i + 1)
            } else if (i == period) {
                running = ((running / period) * (period - 1) + trs[i]) / period
                atr[i] = running
            } else {
                running = (running * (period - 1) + trs[i]) / period
                atr[i] = running
            }
        }
        return atr
    }

    fun rollingLinearRegression(values: List<Double>, len: Int): RegOutput {
        val window = values.takeLast(len)
        val n = window.size
        if (n < 2) return RegOutput(0.0, values.lastOrNull() ?: 0.0)
        val meanX = (n - 1) / 2.0
        val meanY = window.average()
        var num = 0.0
        var den = 0.0
        for (i in 0 until n) {
            val dx = i - meanX
            num += dx * (window[i] - meanY)
            den += dx * dx
        }
        val slope = if (den > 0.0) num / den else 0.0
        val intercept = meanY - slope * meanX
        return RegOutput(slope, intercept)
    }

    fun computeWilderAdx(candles: List<Candle>, adxLen: Int, smoothLen: Int): AdxOutput {
        if (candles.size < adxLen + 2) return AdxOutput(0.0, 0.0, 0.0)
        val n = candles.size
        val tr = DoubleArray(n)
        val plusDm = DoubleArray(n)
        val minusDm = DoubleArray(n)
        for (i in 1 until n) {
            val upMove = candles[i].high - candles[i - 1].high
            val downMove = candles[i - 1].low - candles[i].low
            plusDm[i] = if (upMove > downMove && upMove > 0.0) upMove else 0.0
            minusDm[i] = if (downMove > upMove && downMove > 0.0) downMove else 0.0
            tr[i] = maxOf(
                candles[i].high - candles[i].low,
                abs(candles[i].high - candles[i - 1].close),
                abs(candles[i].low - candles[i - 1].close)
            )
        }
        var trSmooth = tr.slice(1..adxLen).sum()
        var pDmSmooth = plusDm.slice(1..adxLen).sum()
        var mDmSmooth = minusDm.slice(1..adxLen).sum()
        val dxList = mutableListOf<Double>()
        var lastPdi = 0.0
        var lastMdi = 0.0

        for (i in (adxLen + 1) until n) {
            trSmooth = trSmooth - (trSmooth / adxLen) + tr[i]
            pDmSmooth = pDmSmooth - (pDmSmooth / adxLen) + plusDm[i]
            mDmSmooth = mDmSmooth - (mDmSmooth / adxLen) + minusDm[i]
            val pdi = if (trSmooth > 0.0) 100.0 * pDmSmooth / trSmooth else 0.0
            val mdi = if (trSmooth > 0.0) 100.0 * mDmSmooth / trSmooth else 0.0
            val sumDi = pdi + mdi
            val dx = if (sumDi > 0.0) 100.0 * abs(pdi - mdi) / sumDi else 0.0
            dxList.add(dx)
            lastPdi = pdi
            lastMdi = mdi
        }
        if (dxList.isEmpty()) return AdxOutput(0.0, lastPdi, lastMdi)
        val initial = dxList.take(smoothLen).average()
        var adx = initial
        for (k in smoothLen until dxList.size) {
            adx = ((adx * (smoothLen - 1)) + dxList[k]) / smoothLen
        }
        return AdxOutput(adx, lastPdi, lastMdi)
    }

    /**
     * Computes RVOL strictly on completed bars so an open/incomplete candle never distorts RVOL.
     */
    fun computeRvolCompletedBars(candles: List<Candle>, volLen: Int): Double {
        if (candles.size < 3) return 1.0
        // Exclude last (potentially incomplete) bar; use candles[size - 2] as latest completed bar
        val completedEnd = candles.size - 1
        val latestCompletedVol = candles[completedEnd - 1].volume
        val baseStart = max(0, completedEnd - 1 - volLen)
        val baselineSlice = candles.subList(baseStart, completedEnd - 1)
        val avgVol = baselineSlice.map { it.volume }.average()
        return if (avgVol > 0.0) latestCompletedVol / avgVol else 1.0
    }

    fun computeVwap(candles: List<Candle>): Double {
        var pv = 0.0
        var v = 0.0
        for (c in candles) {
            val hlc3 = (c.high + c.low + c.close) / 3.0
            pv += hlc3 * c.volume
            v += c.volume
        }
        return if (v > 0.0) pv / v else candles.lastOrNull()?.close ?: 0.0
    }

    fun computeDeltaProxyEma5(candles: List<Candle>, tickSize: Double): Double {
        val alpha = 2.0 / (5.0 + 1.0)
        var ema = 0.0
        var initialized = false
        for (c in candles) {
            val range = max(c.high - c.low, tickSize)
            val rawProxy = if (c.volume > 0.0) {
                ((2.0 * c.close - c.high - c.low) / range)
            } else 0.0
            val clamped = clamp(rawProxy, -1.0, 1.0)
            ema = if (!initialized) {
                initialized = true
                clamped
            } else {
                alpha * clamped + (1.0 - alpha) * ema
            }
        }
        return ema
    }

    private fun computeRealCvdRatio(trades: List<com.example.domain.model.MarketTrade>): Double? {
        val labeled = trades.filter { it.side == "buy" || it.side == "sell" }
        if (labeled.size < 10) return null
        var buyVol = 0.0
        var sellVol = 0.0
        for (t in labeled) {
            if (t.side == "buy") buyVol += t.size else sellVol += t.size
        }
        val total = buyVol + sellVol
        return if (total > 0.0) (buyVol - sellVol) / total else null
    }

    fun computeObi(orderBook: OrderBookSnapshot?, depth: Int = 10): Double? {
        if (orderBook == null || orderBook.status != DataStatus.VALID) return null
        val bidVol = orderBook.bids.take(depth).sumOf { it.size }
        val askVol = orderBook.asks.take(depth).sumOf { it.size }
        val total = bidVol + askVol
        return if (total > 0.0) (bidVol - askVol) / total else null
    }

    private fun computeVolumeProfilePoc(candles: List<Candle>, bins: Int = 24): Double {
        if (candles.isEmpty()) return 0.0
        val minLow = candles.minOf { it.low }
        val maxHigh = candles.maxOf { it.high }
        val span = maxHigh - minLow
        if (span <= 0.0) return candles.last().close
        val step = span / bins
        val bucketVol = DoubleArray(bins)
        for (c in candles) {
            val hlc3 = (c.high + c.low + c.close) / 3.0
            val idx = ((hlc3 - minLow) / step).toInt().coerceIn(0, bins - 1)
            bucketVol[idx] += c.volume
        }
        val maxIdx = bucketVol.indices.maxByOrNull { bucketVol[it] } ?: 0
        return minLow + (maxIdx + 0.5) * step
    }

    private fun buildMetricsList(
        bundle: MarketBundle,
        timeframe: Timeframe,
        params: QuantModelParams,
        medianPrice: Double,
        sgLatest: SgOutput,
        atr: Double,
        slopeNorm: Double,
        secondarySlopeNorm: Double?,
        adxOut: AdxOutput,
        rvol: Double,
        vwap: Double,
        vwapDistNorm: Double,
        deltaProxy: Double,
        realCvdRatio: Double?,
        obi: Double?,
        poc: Double
    ): List<IndicatorMetric> {
        val tf = timeframe.code
        val secTf = if (timeframe == Timeframe.M1) "5m" else "1m"
        return listOf(
            IndicatorMetric(
                name = "Savitzky-Golay (v / a)",
                valueDisplay = "${formatSigned(sgLatest.velocity)} / ${formatSigned(sgLatest.acceleration)}",
                numericValue = sgLatest.velocity,
                source = "Kraken OHLCV",
                timeframe = tf,
                parameters = "len=${params.sgLen}, deg=2, trailing",
                formulaVersion = "sg-causal-1.0",
                status = bundle.candles1mStatus,
                isProxy = false
            ),
            IndicatorMetric(
                name = "Linear Reg Slope / ATR",
                valueDisplay = formatSigned(slopeNorm),
                numericValue = slopeNorm,
                source = "Kraken OHLCV",
                timeframe = tf,
                parameters = "len=${params.regLen}, atr=${params.atrLen}",
                formulaVersion = "linreg-norm-1.0",
                status = DataStatus.VALID,
                isProxy = false
            ),
            IndicatorMetric(
                name = "Contesto $secTf Slope",
                valueDisplay = secondarySlopeNorm?.let { formatSigned(it) } ?: "N/D",
                numericValue = secondarySlopeNorm,
                source = "Kraken OHLCV",
                timeframe = secTf,
                parameters = "len=${params.regLen}",
                formulaVersion = "linreg-norm-1.0",
                status = if (secondarySlopeNorm != null) DataStatus.VALID else DataStatus.MISSING,
                isProxy = false
            ),
            IndicatorMetric(
                name = "ADX / +DI / -DI",
                valueDisplay = "${format1(adxOut.adx)} (${format1(adxOut.plusDi)} / ${format1(adxOut.minusDi)})",
                numericValue = adxOut.adx,
                source = "Kraken OHLCV",
                timeframe = tf,
                parameters = "len=${params.adxLen}, smooth=${params.adxSmooth}",
                formulaVersion = "wilder-adx-1.0",
                status = DataStatus.VALID,
                isProxy = false
            ),
            IndicatorMetric(
                name = "ATR Wilder & Mediana(${params.medianLen})",
                valueDisplay = "${formatPrice(atr)} | Med ${formatPrice(medianPrice)}",
                numericValue = atr,
                source = "Kraken OHLCV",
                timeframe = tf,
                parameters = "atr=${params.atrLen}, med=${params.medianLen}",
                formulaVersion = "wilder-atr-1.0",
                status = DataStatus.VALID,
                isProxy = false
            ),
            IndicatorMetric(
                name = "RVOL (Barre Complete)",
                valueDisplay = "${format2(rvol)}x",
                numericValue = rvol,
                source = "Kraken OHLCV",
                timeframe = tf,
                parameters = "volLen=${params.volLen}, excludeCurrent=true",
                formulaVersion = "rvol-completed-1.0",
                status = DataStatus.VALID,
                isProxy = false
            ),
            IndicatorMetric(
                name = "VWAP & Distanza ATR",
                valueDisplay = "${formatPrice(vwap)} (${formatSigned(vwapDistNorm)} ATR)",
                numericValue = vwapDistNorm,
                source = "Kraken OHLCV",
                timeframe = tf,
                parameters = "hlc3-session",
                formulaVersion = "vwap-1.0",
                status = DataStatus.VALID,
                isProxy = false
            ),
            IndicatorMetric(
                name = if (realCvdRatio != null) "CVD Reale (Trade)" else "Delta Proxy EMA5",
                valueDisplay = formatSigned(realCvdRatio ?: deltaProxy),
                numericValue = realCvdRatio ?: deltaProxy,
                source = if (realCvdRatio != null) "Kraken History Trades" else "Kraken OHLCV (PROXY)",
                timeframe = tf,
                parameters = if (realCvdRatio != null) "aggressorSide" else "ema5((2C-H-L)/(H-L))",
                formulaVersion = if (realCvdRatio != null) "cvd-real-1.0" else "delta-proxy-1.0",
                status = if (realCvdRatio != null) DataStatus.VALID else DataStatus.PROXY,
                isProxy = realCvdRatio == null
            ),
            IndicatorMetric(
                name = "Order Book Imbalance (OBI)",
                valueDisplay = obi?.let { formatSigned(it) } ?: "N/D",
                numericValue = obi,
                source = "Kraken L2 OrderBook",
                timeframe = "live",
                parameters = "depth=10",
                formulaVersion = "obi-l2-1.0",
                status = if (obi != null) DataStatus.VALID else DataStatus.MISSING,
                isProxy = false
            ),
            IndicatorMetric(
                name = "Volume Profile POC",
                valueDisplay = formatPrice(poc),
                numericValue = poc,
                source = "Kraken OHLCV",
                timeframe = tf,
                parameters = "bins=24",
                formulaVersion = "vp-poc-1.0",
                status = DataStatus.VALID,
                isProxy = false
            ),
            IndicatorMetric(
                name = "Funding & Open Interest",
                valueDisplay = if (bundle.ticker.fundingRate != null) {
                    "${String.format(Locale.US, "%.4f%%", bundle.ticker.fundingRate * 100.0)} | OI ${formatCompact(bundle.ticker.openInterest)}"
                } else "N/D",
                numericValue = bundle.ticker.fundingRate,
                source = "Kraken Tickers",
                timeframe = "live",
                parameters = bundle.contractSpec.contractId,
                formulaVersion = "perp-meta-1.0",
                status = if (bundle.ticker.fundingRate != null) DataStatus.VALID else DataStatus.MISSING,
                isProxy = false
            )
        )
    }

    private data class ExplanationBundle(
        val summaryIt: String,
        val reasonsFor: List<String>,
        val reasonsAgainst: List<String>,
        val risks: List<String>,
        val missingNotes: List<String>
    )

    private fun buildExplanations(
        bundle: MarketBundle,
        timeframe: Timeframe,
        direction: SignalDirection,
        trafficLight: TrafficLight,
        quantScoreLong: Int,
        quantScoreShort: Int,
        coveragePct: Int,
        adx: Double,
        rvol: Double,
        slopeNorm: Double,
        sg: SgOutput,
        obi: Double?,
        cvdIsReal: Boolean,
        secondaryAlignedBull: Boolean?,
        secondaryAlignedBear: Boolean?,
        params: QuantModelParams
    ): ExplanationBundle {
        val reasonsFor = mutableListOf<String>()
        val reasonsAgainst = mutableListOf<String>()
        val risks = mutableListOf<String>()
        val missingNotes = mutableListOf<String>()

        if (slopeNorm > 0.10) reasonsFor.add("Regressione lineare ${timeframe.code} positiva (${formatSigned(slopeNorm)} ATR)")
        else if (slopeNorm < -0.10) reasonsFor.add("Regressione lineare ${timeframe.code} negativa (${formatSigned(slopeNorm)} ATR)")
        else reasonsAgainst.add("Pendenza laterale insufficiente (${formatSigned(slopeNorm)} ATR)")

        if (sg.velocity > 0 && sg.acceleration > 0) reasonsFor.add("Savitzky-Golay in accelerazione rialzista")
        else if (sg.velocity < 0 && sg.acceleration < 0) reasonsFor.add("Savitzky-Golay in accelerazione ribassista")
        else reasonsAgainst.add("Velocità e accelerazione Savitzky-Golay non concordi")

        if (adx > params.adxMin) reasonsFor.add("Regime direzionale attivo (ADX ${format1(adx)} > ${params.adxMin.toInt()})")
        else reasonsAgainst.add("Mercato in congestione (ADX ${format1(adx)} <= ${params.adxMin.toInt()})")

        if (rvol >= params.rvolMin) reasonsFor.add("Volume relativo adeguato su barre complete (RVOL ${format2(rvol)}x)")
        else reasonsAgainst.add("Volume relativo debole (RVOL ${format2(rvol)}x < ${params.rvolMin})")

        if (obi != null) {
            if (obi > 0.10) reasonsFor.add("Squilibrio book L2 favorevole ai compratori (OBI ${formatSigned(obi)})")
            else if (obi < -0.10) reasonsFor.add("Squilibrio book L2 favorevole ai venditori (OBI ${formatSigned(obi)})")
        } else {
            missingNotes.add("Order book L2 mancante (OBI escluso e pesi rinormalizzati)")
        }

        if (!cvdIsReal) {
            missingNotes.add("CVD etichettato PROXY da candele OHLCV (side aggressor insufficiente nei trade)")
        }
        if (secondaryAlignedBull == false && quantScoreLong > quantScoreShort) {
            reasonsAgainst.add("Contesto multi-timeframe non ancora allineato al rialzo")
        } else if (secondaryAlignedBear == false && quantScoreShort > quantScoreLong) {
            reasonsAgainst.add("Contesto multi-timeframe non ancora allineato al ribasso")
        }

        bundle.ticker.spreadPct?.let { spread ->
            if (spread > params.maxSpreadPct) {
                risks.add("Spread bid-ask elevato (${String.format(Locale.US, "%.3f%%", spread)} > ${params.maxSpreadPct}%)")
            }
        }
        if (coveragePct < params.minCoveragePct) {
            risks.add("Copertura dati insufficiente ($coveragePct% < ${params.minCoveragePct}%)")
        }
        risks.addAll(bundle.feedIssues)
        if (risks.isEmpty()) {
            risks.add("Volatilità intraday crypto: rispettare rigorosamente SL e tick size Kraken (${bundle.contractSpec.tickSize}).")
        }

        val ticker = bundle.contractSpec.ticker
        val summaryIt = when (direction) {
            SignalDirection.LONG ->
                "Convergenza quantitativa rialzista su $ticker (${timeframe.code}): Score LONG $quantScoreLong/100 vs SHORT $quantScoreShort/100, copertura $coveragePct%. Semaforo VERDE."
            SignalDirection.SHORT ->
                "Convergenza quantitativa ribassista su $ticker (${timeframe.code}): Score SHORT $quantScoreShort/100 vs LONG $quantScoreLong/100, copertura $coveragePct%. Semaforo VERDE."
            SignalDirection.ATTENDERE ->
                "Nessuna convergenza completa su $ticker (${timeframe.code}): LONG $quantScoreLong/100, SHORT $quantScoreShort/100 (soglia ${params.advScoreThreshold}, diff >= ${params.advMinDiff}). Meglio ATTENDERE conferme."
            SignalDirection.INVALID ->
                "Dati Kraken non validi o obsoleti per $ticker. Analisi sospesa."
        }

        return ExplanationBundle(summaryIt, reasonsFor, reasonsAgainst, risks, missingNotes)
    }

    private fun invert3x3(m: Array<DoubleArray>): Array<DoubleArray> {
        val a = m[0][0]; val b = m[0][1]; val c = m[0][2]
        val d = m[1][0]; val e = m[1][1]; val f = m[1][2]
        val g = m[2][0]; val h = m[2][1]; val i = m[2][2]
        val det = a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g)
        if (abs(det) < 1e-12) {
            return Array(3) { r -> DoubleArray(3) { col -> if (r == col) 1.0 else 0.0 } }
        }
        val invDet = 1.0 / det
        return arrayOf(
            doubleArrayOf((e * i - f * h) * invDet, (c * h - b * i) * invDet, (b * f - c * e) * invDet),
            doubleArrayOf((f * g - d * i) * invDet, (a * i - c * g) * invDet, (c * d - a * f) * invDet),
            doubleArrayOf((d * h - e * g) * invDet, (b * g - a * h) * invDet, (a * e - b * d) * invDet)
        )
    }

    private fun toUnitScore(signed: Double, bullish: Boolean): Double {
        val directional = if (bullish) signed else -signed
        return clamp((directional + 1.0) / 2.0, 0.0, 1.0)
    }

    fun roundToTick(price: Double, tickSize: Double): Double {
        if (tickSize <= 0.0) return price
        return (price / tickSize).roundToLong() * tickSize
    }

    fun clamp(v: Double, minVal: Double, maxVal: Double): Double = max(minVal, min(maxVal, v))

    fun formatPrice(v: Double): String = when {
        v >= 1000.0 -> String.format(Locale.US, "$%,.2f", v)
        v >= 1.0 -> String.format(Locale.US, "$%.2f", v)
        v >= 0.01 -> String.format(Locale.US, "$%.4f", v)
        v >= 0.0001 -> String.format(Locale.US, "$%.6f", v)
        v > 0.0 -> String.format(Locale.US, "$%.8f", v)
        else -> "$0.00"
    }

    private fun formatSigned(v: Double): String =
        String.format(Locale.US, "%+.2f", v)

    private fun format1(v: Double): String = String.format(Locale.US, "%.1f", v)
    private fun format2(v: Double): String = String.format(Locale.US, "%.2f", v)
    fun formatCompact(v: Double?): String {
        if (v == null) return "N/D"
        return when {
            v >= 1_000_000_000 -> String.format(Locale.US, "%.2fB", v / 1_000_000_000.0)
            v >= 1_000_000 -> String.format(Locale.US, "%.2fM", v / 1_000_000.0)
            v >= 1_000 -> String.format(Locale.US, "%.1fK", v / 1_000.0)
            else -> String.format(Locale.US, "%.0f", v)
        }
    }
}
