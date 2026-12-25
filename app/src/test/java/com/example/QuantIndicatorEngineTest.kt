package com.example

import com.example.data.firebase.PerformanceAnalyticsEngine
import com.example.data.firebase.PredictionRecord
import com.example.domain.model.Candle
import com.example.domain.model.ContractSpec
import com.example.domain.model.DataStatus
import com.example.domain.model.MarketBundle
import com.example.domain.model.MarketTickerSnapshot
import com.example.domain.model.OrderBookLevel
import com.example.domain.model.OrderBookSnapshot
import com.example.domain.model.ProbValidationStatus
import com.example.domain.model.QuantModelParams
import com.example.domain.model.SignalDirection
import com.example.domain.model.TickerNormalizer
import com.example.domain.model.Timeframe
import com.example.domain.model.TrackingStatus
import com.example.domain.quant.QuantIndicatorEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuantIndicatorEngineTest {

    @Test
    fun `ticker normalizer handles standard tickers, perp suffixes and Kraken contract IDs`() {
        assertEquals("BTC", TickerNormalizer.normalizeQuery("xbt"))
        assertEquals("BTC", TickerNormalizer.normalizeQuery("PF_XBTUSD"))
        assertEquals("ETH", TickerNormalizer.normalizeQuery("ETH-PERP"))
        assertEquals("XRP", TickerNormalizer.normalizeQuery("PF_XRPUSD"))
        assertEquals("DOGE", TickerNormalizer.normalizeQuery("doge/usd"))
        assertEquals("1000PEPE", TickerNormalizer.tickerFromContractSymbol("PF_1000PEPEUSD"))
        assertTrue(TickerNormalizer.isSanitizedFirestoreSymbol("1000PEPE"))
    }

    @Test
    fun `rvol excludes incomplete last candle`() {
        val candles = (0 until 22).map { idx ->
            val vol = when (idx) {
                20 -> 200.0 // last completed bar = 2.0x average of bars 0..19 (100.0)
                21 -> 99999.0 // current incomplete bar should be ignored
                else -> 100.0
            }
            Candle(idx * 60_000L, 100.0, 101.0, 99.0, 100.5, vol)
        }
        val rvol = QuantIndicatorEngine.computeRvolCompletedBars(candles, 20)
        assertEquals(2.0, rvol, 0.001)
    }

    @Test
    fun `savitzky golay causal trailing detects upward acceleration without lookahead`() {
        val accelerating = (0 until 25).map { i -> 100.0 + 0.5 * i + 0.08 * i * i }
        val sg = QuantIndicatorEngine.computeSgSeries(accelerating, 9)
        val latest = sg.last()
        assertTrue("Velocity should be positive", latest.velocity > 0.0)
        assertTrue("Acceleration should be positive", latest.acceleration > 0.0)
    }

    @Test
    fun `same candle TP and SL hit is marked AMBIGUOUS`() {
        val baseTime = 1_000_000L
        val candles = listOf(
            Candle(baseTime + 60_000L, 100.0, 103.0, 97.0, 100.0, 50.0)
        )
        val eval = QuantIndicatorEngine.evaluatePredictionAgainstCandles(
            direction = SignalDirection.LONG,
            stopLoss = 98.0,
            tp1 = 102.0,
            tp2 = 104.0,
            tp3 = 106.0,
            createdAtMs = baseTime,
            expiryEpochMs = baseTime + 3_600_000L,
            initialStatus = TrackingStatus.WATCHING,
            initialTp1Hit = false,
            initialTp2Hit = false,
            initialTp3Hit = false,
            initialSlHit = false,
            candlesAfterCreation = candles,
            nowMs = baseTime + 120_000L
        )
        assertEquals(TrackingStatus.AMBIGUOUS, eval.newStatus)
        assertTrue(eval.ambiguous)
    }

    @Test
    fun `probabilities stay UNVALIDATED_ND when sample count is insufficient`() {
        val nowMs = 1_700_000_000_000L
        val candles = (0 until 60).map { i ->
            val p = 50_000.0 + i * 25.0 + (i * i * 0.4)
            Candle(nowMs - (60 - i) * 60_000L, p - 5.0, p + 8.0, p - 8.0, p, 120.0)
        }
        val bundle = MarketBundle(
            contractSpec = ContractSpec("BTC", "BTC/USD Perpetual", "PF_XBTUSD", 0.5, 1.0, "USD", true),
            ticker = MarketTickerSnapshot("PF_XBTUSD", candles.last().close, candles.last().close - 0.5, candles.last().close + 0.5, 0.002, candles.last().close, candles.last().close, 0.0001, 50000.0, 1000000.0, 1.5, nowMs, DataStatus.VALID),
            candles1m = candles,
            candles5m = candles,
            orderBook = OrderBookSnapshot(nowMs, listOf(OrderBookLevel(50000.0, 50.0)), listOf(OrderBookLevel(50001.0, 20.0)), DataStatus.VALID),
            trades = emptyList(),
            candles1mStatus = DataStatus.VALID,
            candles5mStatus = DataStatus.VALID,
            tradesStatus = DataStatus.MISSING,
            fetchedAtMs = nowMs,
            connectionHealthy = true,
            feedIssues = emptyList()
        )
        val report = QuantIndicatorEngine.analyze(bundle, Timeframe.M1, QuantModelParams(), nowMs)
        assertEquals(ProbValidationStatus.UNVALIDATED_ND, report.probability.validationStatus)
        assertNull(report.probability.probTp1)
    }

    @Test
    fun `performance analytics excludes open and ambiguous and groups arbitrary coins dynamically`() {
        val records = listOf(
            PredictionRecord(id = "1", symbol = "BTC", direction = "LONG", timeframe = "1m", trackingStatus = "TARGET_3_HIT", tp1Hit = true, tp2Hit = true, tp3Hit = true, slHit = false),
            PredictionRecord(id = "2", symbol = "XRP", direction = "SHORT", timeframe = "1m", trackingStatus = "STOP_HIT", tp1Hit = false, slHit = true),
            PredictionRecord(id = "3", symbol = "DOGE", direction = "LONG", timeframe = "5m", trackingStatus = "AMBIGUOUS", ambiguous = true),
            PredictionRecord(id = "4", symbol = "SUI", direction = "LONG", timeframe = "1m", trackingStatus = "WATCHING")
        )
        val stats = PerformanceAnalyticsEngine.compute(records)
        assertEquals(4, stats.totalPredictions)
        assertEquals(2, stats.closedCount)
        assertEquals(1, stats.openCount)
        assertEquals(1, stats.ambiguousCount)
        assertEquals(50.0, stats.winRatePct, 0.01)
        assertTrue(stats.byAsset.any { it.label == "BTC" && it.closed == 1 })
        assertTrue(stats.byAsset.any { it.label == "XRP" && it.closed == 1 })
    }

    @Test
    fun `sub cent coins format with full decimal precision and analyze cleanly`() {
        assertEquals("$0.00001234", QuantIndicatorEngine.formatPrice(0.00001234))
        assertEquals("$0.2458", QuantIndicatorEngine.formatPrice(0.2458))

        val nowMs = 1_700_000_000_000L
        val candles = (0 until 60).map { i ->
            val p = 0.00001200 + i * 0.00000005
            Candle(nowMs - (60 - i) * 60_000L, p, p + 0.00000008, p - 0.00000004, p, 5_000_000.0)
        }
        val bundle = MarketBundle(
            contractSpec = ContractSpec("PEPE", "PEPE/USD Perpetual", "PF_PEPEUSD", 0.00000001, 1.0, "USD", true),
            ticker = MarketTickerSnapshot("PF_PEPEUSD", candles.last().close, candles.last().close - 0.00000001, candles.last().close + 0.00000001, 0.05, candles.last().close, candles.last().close, 0.0001, 100000.0, 2000000.0, 4.2, nowMs, DataStatus.VALID),
            candles1m = candles,
            candles5m = candles,
            orderBook = OrderBookSnapshot(nowMs, listOf(OrderBookLevel(0.00001500, 10000.0)), listOf(OrderBookLevel(0.00001501, 8000.0)), DataStatus.VALID),
            trades = emptyList(),
            candles1mStatus = DataStatus.VALID,
            candles5mStatus = DataStatus.VALID,
            tradesStatus = DataStatus.MISSING,
            fetchedAtMs = nowMs,
            connectionHealthy = true,
            feedIssues = emptyList()
        )
        val report = QuantIndicatorEngine.analyze(bundle, Timeframe.M1, QuantModelParams(), nowMs)
        assertEquals("PEPE", report.ticker)
        assertEquals("PF_PEPEUSD", report.contractId)
        val snap = report.marketSnapshot
        assertTrue("MarketStudySnapshot should be populated", snap != null)
        assertEquals(0.0001, snap?.fundingRate ?: 0.0, 1e-8)
        assertEquals(100000.0, snap?.openInterest ?: 0.0, 1e-2)
        assertEquals(1, snap?.topBids?.size)
        assertEquals(1, snap?.topAsks?.size)
        assertEquals(60, snap?.candles1mCount)
    }

    @Test
    fun `automatic structure levels enforce valid ordering, profitable RR, and real method labels`() {
        val nowMs = 1_700_000_000_000L
        val candles = (0 until 80).map { i ->
            val wave = kotlin.math.sin(i * 0.45) * 180.0
            val base = 60_000.0 + i * 25.0 + wave
            Candle(nowMs - (80 - i) * 60_000L, base - 25.0, base + 90.0, base - 90.0, base, 150.0 + (i % 5) * 40.0)
        }
        val last = candles.last().close
        val ob = OrderBookSnapshot(
            timestampMs = nowMs,
            bids = listOf(
                OrderBookLevel(last - 10.0, 5.0),
                OrderBookLevel(last - 40.0, 6.0),
                OrderBookLevel(last - 120.0, 85.0), // real bid support wall
                OrderBookLevel(last - 200.0, 7.0)
            ),
            asks = listOf(
                OrderBookLevel(last + 10.0, 5.0),
                OrderBookLevel(last + 50.0, 6.0),
                OrderBookLevel(last + 260.0, 95.0), // real ask resistance wall
                OrderBookLevel(last + 380.0, 8.0)
            ),
            status = DataStatus.VALID
        )
        val bundle = MarketBundle(
            contractSpec = ContractSpec("BTC", "BTC/USD Perpetual", "PF_XBTUSD", 0.5, 1.0, "USD", true),
            ticker = MarketTickerSnapshot("PF_XBTUSD", last, last - 1.0, last + 1.0, 0.003, last, last, 0.0001, 50000.0, 1000000.0, 2.1, nowMs, DataStatus.VALID),
            candles1m = candles,
            candles5m = candles,
            orderBook = ob,
            trades = emptyList(),
            candles1mStatus = DataStatus.VALID,
            candles5mStatus = DataStatus.VALID,
            tradesStatus = DataStatus.MISSING,
            fetchedAtMs = nowMs,
            connectionHealthy = true,
            feedIssues = emptyList()
        )

        val report = QuantIndicatorEngine.analyze(bundle, Timeframe.M1, QuantModelParams(), nowMs)
        val lvl = report.levels
        assertTrue("Automatic levels should always be computed for non-invalid reports", lvl != null)
        requireNotNull(lvl)

        val isLong = lvl.projectionDirection == SignalDirection.LONG
        if (isLong) {
            assertTrue("LONG: SL < Entry", lvl.stopLoss < lvl.entryPrice)
            assertTrue("LONG: Entry < TP1 < TP2 < TP3", lvl.entryPrice < lvl.tp1 && lvl.tp1 < lvl.tp2 && lvl.tp2 < lvl.tp3)
        } else {
            assertTrue("SHORT: SL > Entry", lvl.stopLoss > lvl.entryPrice)
            assertTrue("SHORT: Entry > TP1 > TP2 > TP3", lvl.entryPrice > lvl.tp1 && lvl.tp1 > lvl.tp2 && lvl.tp2 > lvl.tp3)
        }
        assertTrue("TP1 R:R should cover fees and reward >= 1.1x", lvl.rrTp1 >= 1.10)
        assertTrue("TP2 R:R > TP1 R:R", lvl.rrTp2 > lvl.rrTp1)
        assertTrue("TP3 R:R > TP2 R:R", lvl.rrTp3 > lvl.rrTp2)
        assertTrue("SL method should be non-blank", lvl.slMethod.isNotBlank())
        assertTrue("TP1 method should be non-blank", lvl.tp1Method.isNotBlank())
        assertTrue("TP2 method should be non-blank", lvl.tp2Method.isNotBlank())
        assertTrue("TP3 method should be non-blank", lvl.tp3Method.isNotBlank())
    }
}
