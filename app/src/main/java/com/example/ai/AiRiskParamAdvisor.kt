package com.example.ai

import android.util.Log
import com.example.domain.model.AnalysisReport
import com.example.domain.model.QuantModelParams
import com.example.domain.quant.QuantIndicatorEngine
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Locale

data class AiRiskSuggestion(
    val kSl: Double,
    val kTp1: Double,
    val kTp2: Double,
    val kTp3: Double,
    val marketRegime: String,
    val rationaleIt: String,
    val confidenceNote: String
)

class AiRiskParamAdvisor {

    private val suggestionSchema = Schema.obj(
        properties = mapOf(
            "kSl" to Schema.double(description = "Recommended Stop Loss ATR multiplier between 0.6 and 3.0"),
            "kTp1" to Schema.double(description = "Recommended Take Profit 1 ATR multiplier between 1.0 and 4.0, strictly greater than kSl"),
            "kTp2" to Schema.double(description = "Recommended Take Profit 2 ATR multiplier between 1.5 and 6.0, strictly greater than kTp1"),
            "kTp3" to Schema.double(description = "Recommended Take Profit 3 ATR multiplier between 2.0 and 8.0, strictly greater than kTp2"),
            "marketRegime" to Schema.string(description = "Short Italian market regime label (max 4 words, e.g. 'Trend direzionale moderato')"),
            "rationaleIt" to Schema.string(description = "Clear, concise Italian explanation (max 2 sentences) grounded in ATR, ADX, RVOL, spread and OBI"),
            "confidenceNote" to Schema.string(description = "Short Italian risk caveat reminding the user that final control belongs to them")
        )
    )

    private val sharedSystemInstruction = content {
        text(
            "Sei un assistente quantitativo di risk management per crypto scalping su Kraken Derivatives. " +
                "Suggerisci moltiplicatori ATR (kSl, kTp1, kTp2, kTp3) coerenti con la volatilità, lo spread e il regime di mercato forniti. " +
                "Regole rigorose: kSl in [0.6, 3.0], kTp1 in [1.0, 4.0], kTp2 in [1.5, 6.0], kTp3 in [2.0, 8.0], " +
                "con ordinamento stretto kSl < kTp1 < kTp2 < kTp3 (mantieni almeno 0.4 ATR di distanza tra target consecutivi). " +
                "Rispondi solo in italiano semplice e non promettere profitti."
        )
    }

    private fun createConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = suggestionSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = createConfig(ThinkingLevel.LOW),
            systemInstruction = sharedSystemInstruction
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = createConfig(ThinkingLevel.MINIMAL),
            systemInstruction = sharedSystemInstruction
        )
    }

    suspend fun suggestRiskParams(
        report: AnalysisReport,
        currentParams: QuantModelParams
    ): Result<AiRiskSuggestion> {
        val snap = report.marketSnapshot
        val metricsSummary = report.metrics.joinToString("\n") {
            "- ${it.name}: ${it.valueDisplay} [${if (it.isProxy) "PROXY" else it.status.name}]"
        }
        val prompt = """
            Analizza questo snapshot Kraken Derivatives e proponi i moltiplicatori ATR ottimali per SL e TP1/TP2/TP3.
            Strumento: ${report.ticker} (${report.contractId}) | Timeframe: ${report.timeframe.code}
            Prezzo di riferimento: ${QuantIndicatorEngine.formatPrice(report.referencePrice)}
            Variazione 24h: ${report.change24hPct?.let { String.format(Locale.US, "%+.2f%%", it) } ?: "N/D"}
            Spread Bid/Ask: ${report.spreadPct?.let { String.format(Locale.US, "%.4f%%", it) } ?: "N/D"}
            Esito attuale: ${report.direction.name} | Semaforo: ${report.trafficLight.name}
            Score LONG: ${report.quantScoreLong}/100 | Score SHORT: ${report.quantScoreShort}/100 | Copertura: ${report.dataCoveragePct}%
            Funding Rate: ${snap?.fundingRate?.let { String.format(Locale.US, "%+.5f%%", it * 100.0) } ?: "N/D"}
            Open Interest: ${QuantIndicatorEngine.formatCompact(snap?.openInterest)}
            OBI L2: ${snap?.obi?.let { String.format(Locale.US, "%+.2f", it) } ?: "N/D"}
            Moltiplicatori attuali utente: kSL=${currentParams.kSl}, kTP1=${currentParams.kTp1}, kTP2=${currentParams.kTp2}, kTP3=${currentParams.kTp3}
            Indicatori calcolati:
            $metricsSummary
        """.trimIndent()

        return try {
            val rawJson = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }
            if (rawJson.isBlank()) {
                return Result.failure(IllegalStateException("Il modello AI ha restituito una risposta vuota."))
            }
            val parsed = parseSuggestion(rawJson)
            Result.success(parsed)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI risk suggestion timed out after fallback", e)
            Result.failure(IllegalStateException("Timeout nella richiesta AI. Riprova tra qualche secondo."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI risk suggestion failed", e)
            Result.failure(e)
        }
    }

    private fun parseSuggestion(jsonString: String): AiRiskSuggestion {
        val obj = JSONObject(jsonString)
        val rawSl = round1(obj.getDouble("kSl")).coerceIn(0.6, 3.0)
        val rawTp1 = round1(obj.getDouble("kTp1")).coerceIn(maxOf(1.0, round1(rawSl + 0.4)), 4.0)
        val rawTp2 = round1(obj.getDouble("kTp2")).coerceIn(maxOf(1.5, round1(rawTp1 + 0.4)), 6.0)
        val rawTp3 = round1(obj.getDouble("kTp3")).coerceIn(maxOf(2.0, round1(rawTp2 + 0.4)), 8.0)

        return AiRiskSuggestion(
            kSl = rawSl,
            kTp1 = rawTp1,
            kTp2 = rawTp2,
            kTp3 = rawTp3,
            marketRegime = obj.optString("marketRegime", "Analisi volatilità").take(48),
            rationaleIt = obj.optString("rationaleIt", "Moltiplicatori calibrati sui dati Kraken correnti.").take(500),
            confidenceNote = obj.optString("confidenceNote", "Suggerimento AI informativo: verifica e approva prima di applicarlo.").take(240)
        )
    }

    private fun round1(v: Double): Double = kotlin.math.round(v * 10.0) / 10.0

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    private companion object {
        const val TAG = "AiRiskParamAdvisor"
        const val PRIMARY_TIMEOUT_MS = 25_000L
        const val FALLBACK_TIMEOUT_MS = 35_000L
        val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )
    }
}
