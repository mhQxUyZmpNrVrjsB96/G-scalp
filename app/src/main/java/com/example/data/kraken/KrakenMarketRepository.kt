package com.example.data.kraken

import com.example.domain.model.Candle
import com.example.domain.model.ContractSpec
import com.example.domain.model.DataStatus
import com.example.domain.model.MarketBundle
import com.example.domain.model.MarketTickerSnapshot
import com.example.domain.model.MarketTrade
import com.example.domain.model.OrderBookLevel
import com.example.domain.model.OrderBookSnapshot
import com.example.domain.model.TickerNormalizer
import com.example.domain.model.Timeframe
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class KrakenMarketRepository(
    private val api: KrakenApiService = createDefaultApiService(),
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    @Volatile
    private var cachedMarkets: List<ContractSpec> = emptyList()

    @Volatile
    private var lastMarketsFetchMs: Long = 0L

    suspend fun fetchAvailableMarkets(forceRefresh: Boolean = false): Result<List<ContractSpec>> =
        withContext(Dispatchers.IO) {
            try {
                val nowMs = clockMs()
                if (!forceRefresh && cachedMarkets.isNotEmpty() && (nowMs - lastMarketsFetchMs) < MARKETS_CACHE_MS) {
                    return@withContext Result.success(cachedMarkets)
                }

                val (instrumentsResp, tickersResp) = coroutineScope {
                    val instDef = async { api.getInstruments() }
                    val tickDef = async { runCatching { api.getTickers() }.getOrNull() }
                    instDef.await() to tickDef.await()
                }

                val tickerBySymbol = tickersResp?.tickers.orEmpty()
                    .filter { !it.symbol.isNullOrBlank() }
                    .associateBy { it.symbol!!.uppercase() }

                val rawPerpetuals = instrumentsResp.instruments.orEmpty().filter { dto ->
                    val sym = dto.symbol?.uppercase() ?: return@filter false
                    val isTradeable = dto.tradeable != false
                    val isPerpType = dto.type.equals("flexible_futures", ignoreCase = true) ||
                        dto.type.equals("futures_inverse", ignoreCase = true) ||
                        dto.tag.equals("perpetual", ignoreCase = true)
                    val isPerpPrefix = (sym.startsWith("PF_") || sym.startsWith("PI_")) &&
                        !sym.drop(3).contains("_") // exclude dated contracts like FI_XBTUSD_260626
                    isTradeable && (isPerpType || isPerpPrefix) && (sym.startsWith("PF_") || sym.startsWith("PI_"))
                }

                // Prefer PF_ (linear flexible perpetual) over PI_ (inverse) when both share same ticker
                val dedupByTicker = LinkedHashMap<String, ContractSpec>()
                val sortedRaw = rawPerpetuals.sortedBy { if (it.symbol?.uppercase()?.startsWith("PF_") == true) 0 else 1 }

                for (dto in sortedRaw) {
                    val sym = dto.symbol?.uppercase() ?: continue
                    val ticker = TickerNormalizer.tickerFromContractSymbol(sym)
                    if (!TickerNormalizer.isSanitizedFirestoreSymbol(ticker)) continue
                    if (dedupByTicker.containsKey(ticker)) continue

                    val tDto = tickerBySymbol[sym]
                    val last = tDto?.last ?: tDto?.markPrice
                    val open24 = tDto?.open24h
                    val change24 = if (open24 != null && open24 > 0.0 && last != null && last > 0.0) {
                        ((last - open24) / open24) * 100.0
                    } else null
                    val quote = if (sym.endsWith("EUR")) "EUR" else "USD"
                    val volNotional = (tDto?.vol24h ?: 0.0) * (last ?: 1.0)

                    dedupByTicker[ticker] = ContractSpec(
                        ticker = ticker,
                        displayName = dto.pair ?: "$ticker/$quote Perpetual",
                        contractId = sym,
                        tickSize = (dto.tickSize ?: defaultTickSizeForPrice(last)).coerceAtLeast(1e-9),
                        contractSize = dto.contractSize ?: 1.0,
                        quoteCurrency = quote,
                        tradeable = dto.tradeable ?: true,
                        lastPrice = last,
                        change24hPct = change24,
                        vol24h = volNotional
                    )
                }

                val list = dedupByTicker.values.sortedWith(
                    compareByDescending<ContractSpec> {
                        when (it.ticker) {
                            "BTC" -> Double.MAX_VALUE
                            "ETH" -> Double.MAX_VALUE / 2.0
                            "SOL" -> Double.MAX_VALUE / 4.0
                            else -> it.vol24h ?: 0.0
                        }
                    }.thenBy { it.ticker }
                )

                if (list.isNotEmpty()) {
                    cachedMarkets = list
                    lastMarketsFetchMs = nowMs
                }
                Result.success(list)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (cachedMarkets.isNotEmpty()) Result.success(cachedMarkets)
                else Result.failure(e)
            }
        }

    suspend fun resolveInstrument(query: String): Result<ContractSpec> {
        val trimmed = query.trim().uppercase()
        if (trimmed.isBlank()) {
            return Result.failure(IllegalArgumentException("Inserisci un simbolo valido (es. BTC, ETH, XRP, DOGE)."))
        }
        val marketsRes = fetchAvailableMarkets()
        val markets = marketsRes.getOrElse { err ->
            // Fallback offline/error mapping only for canonical known symbols if /instruments fails
            return fallbackResolve(trimmed)?.let { Result.success(it) } ?: Result.failure(err)
        }

        val normalized = TickerNormalizer.normalizeQuery(trimmed)
        val match = markets.firstOrNull { it.contractId.equals(trimmed, ignoreCase = true) }
            ?: markets.firstOrNull { it.ticker.equals(normalized, ignoreCase = true) }
            ?: markets.firstOrNull { it.ticker.equals(trimmed, ignoreCase = true) }
            ?: markets.firstOrNull { it.ticker.removePrefix("1000").equals(normalized, ignoreCase = true) }
            ?: markets.firstOrNull { it.ticker.startsWith(normalized) }

        return if (match != null) {
            Result.success(match)
        } else {
            Result.failure(IllegalArgumentException("Contratto perpetual '$trimmed' non trovato su Kraken Derivatives."))
        }
    }

    suspend fun fetchMarketBundle(query: String): Result<MarketBundle> = withContext(Dispatchers.IO) {
        try {
            val nowMs = clockMs()
            val spec = resolveInstrument(query).getOrElse { return@withContext Result.failure(it) }
            val contractId = spec.contractId

            val from1mSec = (nowMs / 1000L) - (220L * 60L)
            val from5mSec = (nowMs / 1000L) - (160L * 300L)

            val bundle = coroutineScope {
                val tickersDeferred = async { runCatching { api.getTickers() } }
                val candles1mDeferred = async { runCatching { api.getCandles(contractId, "1m", from1mSec) } }
                val candles5mDeferred = async { runCatching { api.getCandles(contractId, "5m", from5mSec) } }
                val orderBookDeferred = async { runCatching { api.getOrderBook(contractId) } }
                val tradesDeferred = async { runCatching { api.getTradeHistory(contractId) } }

                val issues = mutableListOf<String>()

                val tickersResp = tickersDeferred.await().getOrElse {
                    issues.add("Errore ticker Kraken: ${it.message ?: "rete"}")
                    null
                }
                val tickerDto = tickersResp?.tickers?.firstOrNull {
                    it.symbol.equals(contractId, ignoreCase = true)
                }

                val tickerTimeMs = parseUtcTimestampMs(tickerDto?.lastTime ?: tickersResp?.serverTime) ?: nowMs
                val tickerAgeMs = (nowMs - tickerTimeMs).coerceAtLeast(0L)
                val last = tickerDto?.last ?: tickerDto?.markPrice ?: spec.lastPrice ?: 0.0
                val bid = tickerDto?.bid
                val ask = tickerDto?.ask
                val spreadPct = if (bid != null && ask != null && bid > 0.0 && ask >= bid) {
                    val mid = (bid + ask) / 2.0
                    ((ask - bid) / mid) * 100.0
                } else null
                val open24h = tickerDto?.open24h
                val change24hPct = if (open24h != null && open24h > 0.0 && last > 0.0) {
                    ((last - open24h) / open24h) * 100.0
                } else null

                val tickerStatus = when {
                    tickerDto == null || last <= 0.0 -> {
                        issues.add("Ticker $contractId non disponibile o prezzo nullo")
                        DataStatus.MISSING
                    }
                    tickerAgeMs > STALE_TICKER_MS -> {
                        issues.add("Ticker $contractId obsoleto (${tickerAgeMs / 1000}s)")
                        DataStatus.STALE
                    }
                    else -> DataStatus.VALID
                }

                val tickerSnapshot = MarketTickerSnapshot(
                    contractId = contractId,
                    lastPrice = last,
                    bid = bid,
                    ask = ask,
                    spreadPct = spreadPct,
                    markPrice = tickerDto?.markPrice,
                    indexPrice = tickerDto?.indexPrice,
                    fundingRate = tickerDto?.fundingRate,
                    openInterest = tickerDto?.openInterest,
                    vol24h = tickerDto?.vol24h,
                    change24hPct = change24hPct,
                    timestampMs = tickerTimeMs,
                    status = tickerStatus
                )

                val candles1mResp = candles1mDeferred.await().getOrElse {
                    issues.add("Errore candele 1m: ${it.message ?: "rete"}")
                    null
                }
                val candles1m = parseAndValidateCandles(candles1mResp?.candles)
                val candles1mStatus = evaluateCandleSeriesStatus(candles1m, 60_000L, nowMs, "1m", issues)

                val candles5mResp = candles5mDeferred.await().getOrElse {
                    issues.add("Errore candele 5m: ${it.message ?: "rete"}")
                    null
                }
                val candles5m = parseAndValidateCandles(candles5mResp?.candles)
                val candles5mStatus = evaluateCandleSeriesStatus(candles5m, 300_000L, nowMs, "5m", issues)

                val bookResp = orderBookDeferred.await().getOrElse {
                    issues.add("Order book L2 non disponibile")
                    null
                }
                val orderBook = parseOrderBook(bookResp, nowMs)
                if (orderBook == null || orderBook.status != DataStatus.VALID) {
                    issues.add("Profondità order book L2 mancante o non valida")
                }

                val historyResp = tradesDeferred.await().getOrElse {
                    issues.add("Trade pubblici recenti non disponibili")
                    null
                }
                val trades = parseTrades(historyResp?.history)
                val hasAggressorSide = trades.count { it.side == "buy" || it.side == "sell" } >= 10
                val tradesStatus = when {
                    trades.isEmpty() -> DataStatus.MISSING
                    hasAggressorSide -> DataStatus.VALID
                    else -> DataStatus.PROXY
                }

                val connectionHealthy = tickerStatus == DataStatus.VALID && candles1mStatus == DataStatus.VALID

                MarketBundle(
                    contractSpec = spec.copy(lastPrice = last.takeIf { it > 0.0 }, change24hPct = change24hPct),
                    ticker = tickerSnapshot,
                    candles1m = candles1m,
                    candles5m = candles5m,
                    orderBook = orderBook,
                    trades = trades,
                    candles1mStatus = candles1mStatus,
                    candles5mStatus = candles5mStatus,
                    tradesStatus = tradesStatus,
                    fetchedAtMs = nowMs,
                    connectionHealthy = connectionHealthy,
                    feedIssues = issues
                )
            }
            Result.success(bundle)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchCandlesSince(
        symbolOrContract: String,
        timeframe: Timeframe,
        fromEpochMs: Long
    ): Result<List<Candle>> = withContext(Dispatchers.IO) {
        try {
            val contractId = if (symbolOrContract.startsWith("PF_", ignoreCase = true) ||
                symbolOrContract.startsWith("PI_", ignoreCase = true)
            ) {
                symbolOrContract.uppercase()
            } else {
                resolveInstrument(symbolOrContract).getOrNull()?.contractId
                    ?: "PF_${if (symbolOrContract.equals("BTC", true)) "XBT" else symbolOrContract.uppercase()}USD"
            }
            val fromSec = (fromEpochMs / 1000L) - timeframe.seconds
            val resp = api.getCandles(contractId, timeframe.code, fromSec)
            val candles = parseAndValidateCandles(resp.candles)
            Result.success(candles)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun fallbackResolve(query: String): ContractSpec? {
        val norm = TickerNormalizer.normalizeQuery(query)
        return when (norm) {
            "BTC" -> ContractSpec("BTC", "BTC/USD Perpetual", "PF_XBTUSD", 0.5, 1.0, "USD", true)
            "ETH" -> ContractSpec("ETH", "ETH/USD Perpetual", "PF_ETHUSD", 0.05, 1.0, "USD", true)
            "SOL" -> ContractSpec("SOL", "SOL/USD Perpetual", "PF_SOLUSD", 0.01, 1.0, "USD", true)
            else -> null
        }
    }

    private fun parseAndValidateCandles(raw: List<KrakenCandleDto>?): List<Candle> {
        if (raw.isNullOrEmpty()) return emptyList()
        val dedup = LinkedHashMap<Long, Candle>(raw.size)
        for (dto in raw) {
            val rawTime = dto.time ?: continue
            val tsMs = if (rawTime < 10_000_000_000L) rawTime * 1000L else rawTime
            val o = dto.open?.toDoubleOrNull() ?: continue
            val h = dto.high?.toDoubleOrNull() ?: continue
            val l = dto.low?.toDoubleOrNull() ?: continue
            val c = dto.close?.toDoubleOrNull() ?: continue
            val v = dto.volume?.toDoubleOrNull() ?: 0.0
            if (o > 0.0 && h >= l && l > 0.0 && c > 0.0 && v >= 0.0) {
                dedup[tsMs] = Candle(tsMs, o, h, l, c, v)
            }
        }
        return dedup.values.sortedBy { it.timestampMs }
    }

    private fun evaluateCandleSeriesStatus(
        candles: List<Candle>,
        barDurationMs: Long,
        nowMs: Long,
        label: String,
        issues: MutableList<String>
    ): DataStatus {
        if (candles.size < 35) {
            issues.add("Serie OHLCV $label insufficiente (${candles.size} barre)")
            return if (candles.isEmpty()) DataStatus.MISSING else DataStatus.INVALID
        }
        val latest = candles.last().timestampMs
        val ageMs = (nowMs - latest).coerceAtLeast(0L)
        if (ageMs > barDurationMs * 4L) {
            issues.add("Candele $label obsolete (ultimo dato ${ageMs / 1000}s fa)")
            return DataStatus.STALE
        }
        return DataStatus.VALID
    }

    private fun parseOrderBook(resp: KrakenOrderBookResponse?, nowMs: Long): OrderBookSnapshot? {
        val dto = resp?.orderBook ?: return null
        val bids = dto.bids.orEmpty().mapNotNull { row ->
            if (row.size >= 2 && row[0] > 0.0 && row[1] > 0.0) OrderBookLevel(row[0], row[1]) else null
        }.sortedByDescending { it.price }
        val asks = dto.asks.orEmpty().mapNotNull { row ->
            if (row.size >= 2 && row[0] > 0.0 && row[1] > 0.0) OrderBookLevel(row[0], row[1]) else null
        }.sortedBy { it.price }
        val ts = parseUtcTimestampMs(resp.serverTime) ?: nowMs
        val status = if (bids.isNotEmpty() && asks.isNotEmpty()) DataStatus.VALID else DataStatus.MISSING
        return OrderBookSnapshot(ts, bids, asks, status)
    }

    private fun parseTrades(raw: List<KrakenTradeDto>?): List<MarketTrade> {
        if (raw.isNullOrEmpty()) return emptyList()
        return raw.mapNotNull { dto ->
            val p = dto.price ?: return@mapNotNull null
            val s = dto.size ?: return@mapNotNull null
            if (p <= 0.0 || s <= 0.0) return@mapNotNull null
            val ts = parseUtcTimestampMs(dto.time) ?: 0L
            val sideNormalized = dto.side?.lowercase()?.trim()?.takeIf { it == "buy" || it == "sell" }
            MarketTrade(ts, p, s, sideNormalized)
        }.sortedBy { it.timestampMs }
    }

    private fun parseUtcTimestampMs(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'"
        )
        for (pattern in patterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US)
                sdf.timeZone = TimeZone.getTimeZone("UTC")
                val parsed = sdf.parse(raw.trim())
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun defaultTickSizeForPrice(price: Double?): Double = when {
        price == null -> 0.01
        price >= 10_000.0 -> 0.5
        price >= 1_000.0 -> 0.1
        price >= 10.0 -> 0.01
        price >= 0.1 -> 0.0001
        else -> 0.000001
    }

    companion object {
        private const val BASE_URL = "https://futures.kraken.com/"
        private const val STALE_TICKER_MS = 180_000L
        private const val MARKETS_CACHE_MS = 120_000L

        fun createDefaultApiService(): KrakenApiService {
            val logging = HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
            }
            val client = OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .addInterceptor(logging)
                .build()
            val moshi = Moshi.Builder()
                .addLast(KotlinJsonAdapterFactory())
                .build()
            return Retrofit.Builder()
                .baseUrl(BASE_URL)
                .client(client)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(KrakenApiService::class.java)
        }
    }
}
