package com.example.data.kraken

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class KrakenInstrumentsResponse(
    val result: String? = null,
    val instruments: List<KrakenInstrumentDto>? = null
)

@JsonClass(generateAdapter = true)
data class KrakenInstrumentDto(
    val symbol: String? = null,
    val type: String? = null,
    val underlying: String? = null,
    val pair: String? = null,
    val tag: String? = null,
    val tickSize: Double? = null,
    val contractSize: Double? = null,
    val tradeable: Boolean? = null
)

@JsonClass(generateAdapter = true)
data class KrakenTickersResponse(
    val result: String? = null,
    val serverTime: String? = null,
    val tickers: List<KrakenTickerDto>? = null
)

@JsonClass(generateAdapter = true)
data class KrakenTickerDto(
    val symbol: String? = null,
    val last: Double? = null,
    val bid: Double? = null,
    val ask: Double? = null,
    val markPrice: Double? = null,
    val indexPrice: Double? = null,
    val fundingRate: Double? = null,
    val openInterest: Double? = null,
    val vol24h: Double? = null,
    val open24h: Double? = null,
    val lastTime: String? = null
)

@JsonClass(generateAdapter = true)
data class KrakenOrderBookResponse(
    val result: String? = null,
    val serverTime: String? = null,
    val orderBook: KrakenOrderBookDto? = null
)

@JsonClass(generateAdapter = true)
data class KrakenOrderBookDto(
    val bids: List<List<Double>>? = null,
    val asks: List<List<Double>>? = null
)

@JsonClass(generateAdapter = true)
data class KrakenHistoryResponse(
    val result: String? = null,
    val serverTime: String? = null,
    val history: List<KrakenTradeDto>? = null
)

@JsonClass(generateAdapter = true)
data class KrakenTradeDto(
    val time: String? = null,
    val price: Double? = null,
    val size: Double? = null,
    val side: String? = null,
    val type: String? = null
)

@JsonClass(generateAdapter = true)
data class KrakenChartsResponse(
    val candles: List<KrakenCandleDto>? = null,
    val more_candles: Boolean? = null
)

@JsonClass(generateAdapter = true)
data class KrakenCandleDto(
    val time: Long? = null,
    val open: String? = null,
    val high: String? = null,
    val low: String? = null,
    val close: String? = null,
    val volume: String? = null
)
