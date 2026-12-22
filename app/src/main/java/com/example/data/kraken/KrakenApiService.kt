package com.example.data.kraken

import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface KrakenApiService {

    @GET("derivatives/api/v3/instruments")
    suspend fun getInstruments(): KrakenInstrumentsResponse

    @GET("derivatives/api/v3/tickers")
    suspend fun getTickers(): KrakenTickersResponse

    @GET("derivatives/api/v3/orderbook")
    suspend fun getOrderBook(@Query("symbol") symbol: String): KrakenOrderBookResponse

    @GET("derivatives/api/v3/history")
    suspend fun getTradeHistory(@Query("symbol") symbol: String): KrakenHistoryResponse

    @GET("api/charts/v1/trade/{symbol}/{resolution}")
    suspend fun getCandles(
        @Path("symbol") symbol: String,
        @Path("resolution") resolution: String,
        @Query("from") fromEpochSec: Long? = null
    ): KrakenChartsResponse
}
