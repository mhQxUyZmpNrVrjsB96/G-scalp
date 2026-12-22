package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiRiskParamAdvisor
import com.example.ai.AiRiskSuggestion
import com.example.data.firebase.NotificationScope
import com.example.data.firebase.PerformanceAnalyticsEngine
import com.example.data.firebase.PerformanceStats
import com.example.data.firebase.PredictionRecord
import com.example.data.firebase.QScalpFirestoreRepository
import com.example.data.firebase.UserProfile
import com.example.data.kraken.KrakenMarketRepository
import com.example.domain.model.AnalysisReport
import com.example.domain.model.ContractSpec
import com.example.domain.model.QuantModelParams
import com.example.domain.model.SignalDirection
import com.example.domain.model.TickerNormalizer
import com.example.domain.model.Timeframe
import com.example.domain.model.TrafficLight
import com.example.domain.quant.QuantIndicatorEngine
import com.example.notifications.QScalpMessagingService
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Idle : UiState<Nothing>
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class MainTab(val route: String, val label: String) {
    HISTORY("history", "Storico"),
    ANALYSIS("analysis", "Analisi"),
    PERFORMANCE("performance", "Risk & Stats"),
    SETTINGS("settings", "Account")
}

data class HistoryFilter(
    val asset: String = "ALL",       // ALL, BTC, ETH, XRP, DOGE, ...
    val direction: String = "ALL",   // ALL, LONG, SHORT, ATTENDERE
    val timeframe: String = "ALL",   // ALL, 1m, 5m
    val statusGroup: String = "ALL"  // ALL, OPEN, CLOSED, AMBIGUOUS
)

data class QScalpUiState(
    val currentTab: MainTab = MainTab.ANALYSIS,
    val tickerInput: String = "BTC",
    val selectedTimeframe: Timeframe = Timeframe.M1,
    val analysisState: UiState<AnalysisReport> = UiState.Idle,
    val availableMarkets: List<ContractSpec> = emptyList(),
    val isLoadingMarkets: Boolean = false,
    val favoriteTickers: List<String> = UserProfile.DEFAULT_FAVORITES,
    val selectedPredictionForDetail: PredictionRecord? = null,
    val showCurrentSignalDetail: Boolean = false,
    val historyFilter: HistoryFilter = HistoryFilter(),
    val isSaving: Boolean = false,
    val lastSavedReportEpochMs: Long? = null,
    val isRefreshingTracking: Boolean = false,
    val autoRefreshEnabled: Boolean = true,
    val secondsUntilNextRefresh: Int = QScalpViewModel.AUTO_REFRESH_INTERVAL_SECONDS,
    val notificationsEnabled: Boolean = true,
    val notificationScope: NotificationScope = NotificationScope.FAVORITES,
    val fcmTokenRegistered: Boolean = false,
    val aiSuggestionState: UiState<AiRiskSuggestion> = UiState.Idle,
    val feedbackMessage: String? = null
)

class QScalpViewModel(
    private val krakenRepo: KrakenMarketRepository,
    private val firestoreRepo: QScalpFirestoreRepository,
    val currentUserId: String,
    val userEmail: String?,
    val userDisplayName: String?,
    val userPhotoUrl: String?,
    private val aiAdvisor: AiRiskParamAdvisor = AiRiskParamAdvisor()
) : ViewModel() {

    private val _uiState = MutableStateFlow(QScalpUiState())
    val uiState: StateFlow<QScalpUiState> = _uiState.asStateFlow()

    private val _favorableAlertEvent = MutableSharedFlow<AnalysisReport>(extraBufferCapacity = 1)
    val favorableAlertEvent: SharedFlow<AnalysisReport> = _favorableAlertEvent.asSharedFlow()

    private var isRefreshingInBackground: Boolean = false

    val userProfileState: StateFlow<UiState<UserProfile?>> =
        firestoreRepo.observeUserProfile(currentUserId)
            .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                val root = fsError ?: error
                Log.w(TAG, "Error observing profile", root)
                emit(UiState.Error(root.message ?: "Errore caricamento profilo"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    val predictionsState: StateFlow<UiState<List<PredictionRecord>>> =
        firestoreRepo.observePredictions(currentUserId)
            .map<List<PredictionRecord>, UiState<List<PredictionRecord>>> { UiState.Success(it) }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                val root = fsError ?: error
                Log.w(TAG, "Error observing predictions", root)
                emit(UiState.Error(root.message ?: "Errore caricamento storico"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    val performanceStats: StateFlow<PerformanceStats> = predictionsState
        .map { state ->
            val list = (state as? UiState.Success)?.data ?: emptyList()
            PerformanceAnalyticsEngine.compute(list)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = PerformanceAnalyticsEngine.compute(emptyList())
        )

    init {
        viewModelScope.launch {
            firestoreRepo.ensureUserProfile(
                userId = currentUserId,
                email = userEmail,
                displayName = userDisplayName,
                photoUrl = userPhotoUrl
            )
            registerFcmTokenIfPossible()
        }
        viewModelScope.launch {
            userProfileState.collect { profileUiState ->
                val profile = (profileUiState as? UiState.Success)?.data
                if (profile != null) {
                    val syncedFavs = profile.normalizedFavorites()
                    val syncedScope = profile.parsedNotificationScope()
                    val syncedEnabled = profile.notificationsEnabled
                    _uiState.update {
                        it.copy(
                            favoriteTickers = syncedFavs,
                            notificationsEnabled = syncedEnabled,
                            notificationScope = syncedScope,
                            fcmTokenRegistered = !profile.fcmToken.isNullOrBlank() || it.fcmTokenRegistered
                        )
                    }
                    subscribedFavTopics = QScalpMessagingService.syncTopicSubscriptions(
                        enabled = syncedEnabled,
                        scopeIsAll = syncedScope == NotificationScope.ALL,
                        favoriteTickers = syncedFavs,
                        previouslySubscribedFavs = subscribedFavTopics
                    )
                }
            }
        }
        loadAvailableMarkets(forceRefresh = false)
        analyzeCurrentSymbol()
    }

    private var subscribedFavTopics: Set<String> = emptySet()

    fun registerFcmTokenIfPossible() {
        viewModelScope.launch {
            val token = QScalpMessagingService.fetchAndRegisterToken(firestoreRepo, currentUserId)
            if (!token.isNullOrBlank()) {
                _uiState.update { it.copy(fcmTokenRegistered = true) }
            }
        }
    }

    fun loadAvailableMarkets(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMarkets = true) }
            val res = krakenRepo.fetchAvailableMarkets(forceRefresh = forceRefresh)
            _uiState.update { state ->
                state.copy(
                    isLoadingMarkets = false,
                    availableMarkets = res.getOrDefault(state.availableMarkets)
                )
            }
        }
    }

    fun selectTab(tab: MainTab) {
        _uiState.update {
            it.copy(
                currentTab = tab,
                selectedPredictionForDetail = null,
                showCurrentSignalDetail = false
            )
        }
    }

    fun onTickerInputChanged(input: String) {
        _uiState.update { it.copy(tickerInput = input.uppercase().take(20)) }
    }

    fun selectAssetQuick(ticker: String) {
        val cleaned = TickerNormalizer.normalizeQuery(ticker).ifBlank { ticker.trim().uppercase() }
        _uiState.update { it.copy(tickerInput = cleaned) }
        analyzeCurrentSymbol()
    }

    fun toggleFavoriteTicker(rawTicker: String) {
        val ticker = TickerNormalizer.normalizeQuery(rawTicker).ifBlank { rawTicker.trim().uppercase() }
        if (!TickerNormalizer.isSanitizedFirestoreSymbol(ticker)) {
            _uiState.update { it.copy(feedbackMessage = "Simbolo '$rawTicker' non valido per i preferiti.") }
            return
        }
        val previous = _uiState.value.favoriteTickers
        val alreadyFavorite = previous.contains(ticker)
        val updated = if (alreadyFavorite) {
            previous.filterNot { it == ticker }
        } else {
            if (previous.size >= UserProfile.MAX_FAVORITES) {
                _uiState.update { it.copy(feedbackMessage = "Puoi seguire fino a ${UserProfile.MAX_FAVORITES} crypto preferite.") }
                return
            }
            listOf(ticker) + previous
        }

        _uiState.update {
            it.copy(
                favoriteTickers = updated,
                feedbackMessage = if (alreadyFavorite) "$ticker rimossa dai preferiti." else "$ticker aggiunta ai preferiti in Home."
            )
        }

        viewModelScope.launch {
            val res = firestoreRepo.updateFavoriteTickers(currentUserId, updated)
            if (res.isFailure) {
                _uiState.update {
                    it.copy(
                        favoriteTickers = previous,
                        feedbackMessage = "Errore salvataggio preferiti: ${res.exceptionOrNull()?.localizedMessage ?: "Firestore"}"
                    )
                }
            }
        }
    }

    fun selectTimeframe(timeframe: Timeframe) {
        if (_uiState.value.selectedTimeframe == timeframe) return
        _uiState.update { it.copy(selectedTimeframe = timeframe) }
        analyzeCurrentSymbol()
    }

    fun openCurrentSignalDetail(open: Boolean) {
        _uiState.update { it.copy(showCurrentSignalDetail = open) }
    }

    fun openPredictionDetail(record: PredictionRecord?) {
        _uiState.update { it.copy(selectedPredictionForDetail = record) }
    }

    fun updateFilter(filter: HistoryFilter) {
        _uiState.update { it.copy(historyFilter = filter) }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }

    fun toggleAutoRefresh(enabled: Boolean) {
        _uiState.update {
            it.copy(
                autoRefreshEnabled = enabled,
                secondsUntilNextRefresh = AUTO_REFRESH_INTERVAL_SECONDS,
                feedbackMessage = if (enabled) "Aggiornamento automatico ogni 30s attivato." else "Aggiornamento automatico in pausa."
            )
        }
    }

    fun toggleNotifications(enabled: Boolean) {
        val currentScope = _uiState.value.notificationScope
        val currentFavs = _uiState.value.favoriteTickers
        _uiState.update {
            it.copy(
                notificationsEnabled = enabled,
                feedbackMessage = if (enabled) {
                    "Notifiche push attivate (${currentScope.label})."
                } else {
                    "Notifiche push disattivate."
                }
            )
        }
        subscribedFavTopics = QScalpMessagingService.syncTopicSubscriptions(
            enabled = enabled,
            scopeIsAll = currentScope == NotificationScope.ALL,
            favoriteTickers = currentFavs,
            previouslySubscribedFavs = subscribedFavTopics
        )
        viewModelScope.launch {
            firestoreRepo.updateNotificationSettings(currentUserId, enabled, currentScope)
            if (enabled) {
                registerFcmTokenIfPossible()
            }
        }
    }

    fun setNotificationScope(scope: NotificationScope) {
        val enabled = _uiState.value.notificationsEnabled
        val currentFavs = _uiState.value.favoriteTickers
        _uiState.update {
            it.copy(
                notificationScope = scope,
                feedbackMessage = if (scope == NotificationScope.FAVORITES) {
                    "Avvisi limitati alle tue crypto preferite (${currentFavs.size})."
                } else {
                    "Avvisi attivi su tutte le crypto Kraken Derivatives."
                }
            )
        }
        subscribedFavTopics = QScalpMessagingService.syncTopicSubscriptions(
            enabled = enabled,
            scopeIsAll = scope == NotificationScope.ALL,
            favoriteTickers = currentFavs,
            previouslySubscribedFavs = subscribedFavTopics
        )
        viewModelScope.launch {
            firestoreRepo.updateNotificationSettings(currentUserId, enabled, scope)
        }
    }

    fun tickAutoRefresh() {
        val state = _uiState.value
        if (!state.autoRefreshEnabled || state.analysisState is UiState.Loading || isRefreshingInBackground) {
            return
        }
        val next = state.secondsUntilNextRefresh - 1
        if (next <= 0) {
            _uiState.update { it.copy(secondsUntilNextRefresh = AUTO_REFRESH_INTERVAL_SECONDS) }
            analyzeCurrentSymbol(isAutoRefresh = true)
        } else {
            _uiState.update { it.copy(secondsUntilNextRefresh = next) }
        }
    }

    fun requestAiRiskParams() {
        val report = (_uiState.value.analysisState as? UiState.Success)?.data
        if (report == null) {
            _uiState.update {
                it.copy(
                    aiSuggestionState = UiState.Error("Esegui prima un'analisi su una crypto per ottimizzare SL/TP.")
                )
            }
            return
        }
        val profile = (userProfileState.value as? UiState.Success)?.data
        val currentParams = profile?.toModelParams() ?: QuantModelParams()

        _uiState.update { it.copy(aiSuggestionState = UiState.Loading) }
        viewModelScope.launch {
            val result = aiAdvisor.suggestRiskParams(report, currentParams)
            result.fold(
                onSuccess = { suggestion ->
                    _uiState.update { it.copy(aiSuggestionState = UiState.Success(suggestion)) }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            aiSuggestionState = UiState.Error(
                                err.localizedMessage ?: "Impossibile ottenere suggerimenti AI in questo momento."
                            )
                        )
                    }
                }
            )
        }
    }

    fun applyAiRiskSuggestion(suggestion: AiRiskSuggestion) {
        val profile = (userProfileState.value as? UiState.Success)?.data
        val newParams = QuantModelParams(
            kSl = suggestion.kSl,
            kTp1 = suggestion.kTp1,
            kTp2 = suggestion.kTp2,
            kTp3 = suggestion.kTp3
        )
        saveSettings(
            preferredTimeframe = profile?.preferredTimeframe ?: _uiState.value.selectedTimeframe.code,
            defaultAsset = profile?.defaultAsset ?: _uiState.value.tickerInput,
            autoSave = profile?.autoSave ?: false,
            kSl = newParams.kSl,
            kTp1 = newParams.kTp1,
            kTp2 = newParams.kTp2,
            kTp3 = newParams.kTp3
        )
        _uiState.update {
            it.copy(
                aiSuggestionState = UiState.Idle,
                feedbackMessage = "Parametri AI applicati (SL ${newParams.kSl} · TP ${newParams.kTp1}/${newParams.kTp2}/${newParams.kTp3})."
            )
        }
        analyzeCurrentSymbol(isAutoRefresh = true, overrideParams = newParams)
    }

    fun dismissAiRiskSuggestion() {
        _uiState.update { it.copy(aiSuggestionState = UiState.Idle) }
    }

    fun analyzeCurrentSymbol(
        isAutoRefresh: Boolean = false,
        overrideParams: QuantModelParams? = null
    ) {
        val rawTicker = _uiState.value.tickerInput.trim()
        if (rawTicker.isBlank()) {
            if (!isAutoRefresh) {
                _uiState.update {
                    it.copy(
                        analysisState = UiState.Error("Inserisci un simbolo valido (es. BTC, ETH, XRP, DOGE, SUI).")
                    )
                }
            }
            return
        }
        if (isAutoRefresh && isRefreshingInBackground) return

        val timeframe = _uiState.value.selectedTimeframe
        val profile = (userProfileState.value as? UiState.Success)?.data
        val params = overrideParams ?: profile?.toModelParams() ?: QuantModelParams()

        if (isAutoRefresh) {
            isRefreshingInBackground = true
            _uiState.update { it.copy(secondsUntilNextRefresh = AUTO_REFRESH_INTERVAL_SECONDS) }
        } else {
            _uiState.update {
                it.copy(
                    analysisState = UiState.Loading,
                    lastSavedReportEpochMs = null,
                    secondsUntilNextRefresh = AUTO_REFRESH_INTERVAL_SECONDS
                )
            }
        }

        viewModelScope.launch {
            try {
                val bundleResult = krakenRepo.fetchMarketBundle(rawTicker)
                bundleResult.fold(
                    onSuccess = { bundle ->
                        val report = QuantIndicatorEngine.analyze(
                            bundle = bundle,
                            timeframe = timeframe,
                            params = params
                        )
                        _uiState.update {
                            it.copy(
                                tickerInput = report.ticker,
                                analysisState = UiState.Success(report),
                                secondsUntilNextRefresh = AUTO_REFRESH_INTERVAL_SECONDS
                            )
                        }

                        val isSignal = report.direction == SignalDirection.LONG || report.direction == SignalDirection.SHORT
                        if (_uiState.value.notificationsEnabled &&
                            report.trafficLight == TrafficLight.GREEN &&
                            isSignal
                        ) {
                            _favorableAlertEvent.tryEmit(report)
                        }

                        val autoSave = profile?.autoSave == true
                        if (autoSave && isSignal) {
                            saveReportInternal(report, silent = true)
                        }
                    },
                    onFailure = { err ->
                        if (isAutoRefresh && _uiState.value.analysisState is UiState.Success) {
                            Log.w(TAG, "Silent auto-refresh failed; keeping previous report", err)
                        } else {
                            _uiState.update {
                                it.copy(
                                    analysisState = UiState.Error(
                                        err.localizedMessage ?: "Impossibile recuperare i dati Kraken Derivatives."
                                    )
                                )
                            }
                        }
                    }
                )
            } finally {
                if (isAutoRefresh) {
                    isRefreshingInBackground = false
                }
            }
        }
    }

    fun saveCurrentAnalysis() {
        val report = (_uiState.value.analysisState as? UiState.Success)?.data ?: return
        if (_uiState.value.lastSavedReportEpochMs == report.generatedAtUtcMs) {
            _uiState.update { it.copy(feedbackMessage = "Analisi già salvata nello storico.") }
            return
        }
        viewModelScope.launch {
            saveReportInternal(report, silent = false)
        }
    }

    private suspend fun saveReportInternal(report: AnalysisReport, silent: Boolean) {
        _uiState.update { it.copy(isSaving = true) }
        val result = firestoreRepo.savePrediction(currentUserId, report)
        result.fold(
            onSuccess = {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        lastSavedReportEpochMs = report.generatedAtUtcMs,
                        feedbackMessage = if (silent) "Auto-salvataggio completato (${report.ticker})" else "Snapshot salvato nello storico personale"
                    )
                }
            },
            onFailure = { err ->
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        feedbackMessage = "Salvataggio non riuscito: ${err.localizedMessage ?: "errore Firestore"}"
                    )
                }
            }
        )
    }

    fun refreshVirtualTracking() {
        val records = (predictionsState.value as? UiState.Success)?.data ?: return
        val openDirectional = records.filter {
            !it.parsedTrackingStatus().isTerminal &&
                (it.parsedDirection() == SignalDirection.LONG || it.parsedDirection() == SignalDirection.SHORT)
        }
        if (openDirectional.isEmpty()) {
            _uiState.update { it.copy(feedbackMessage = "Nessuna previsione aperta da aggiornare.") }
            return
        }

        _uiState.update { it.copy(isRefreshingTracking = true) }
        viewModelScope.launch {
            var updatedCount = 0
            val nowMs = System.currentTimeMillis()
            val grouped = openDirectional.groupBy {
                it.contractId.ifBlank { it.parsedSymbol() } to it.parsedTimeframe()
            }

            for ((key, items) in grouped) {
                val (contractOrSymbol, tf) = key
                val earliestMs = items.minOf { it.createdAt?.toDate()?.time ?: nowMs }
                val candlesRes = krakenRepo.fetchCandlesSince(contractOrSymbol, tf, earliestMs)
                val candles = candlesRes.getOrNull() ?: continue

                for (record in items) {
                    val createdMs = record.createdAt?.toDate()?.time ?: nowMs
                    val eval = QuantIndicatorEngine.evaluatePredictionAgainstCandles(
                        direction = record.parsedDirection(),
                        stopLoss = record.stopLoss,
                        tp1 = record.tp1,
                        tp2 = record.tp2,
                        tp3 = record.tp3,
                        createdAtMs = createdMs,
                        expiryEpochMs = record.expiryEpochMs,
                        initialStatus = record.parsedTrackingStatus(),
                        initialTp1Hit = record.tp1Hit,
                        initialTp2Hit = record.tp2Hit,
                        initialTp3Hit = record.tp3Hit,
                        initialSlHit = record.slHit,
                        candlesAfterCreation = candles,
                        nowMs = nowMs
                    )
                    if (eval.newStatus != record.parsedTrackingStatus() ||
                        eval.tp1Hit != record.tp1Hit ||
                        eval.tp2Hit != record.tp2Hit ||
                        eval.lastCheckedPrice != (record.lastCheckedPrice ?: 0.0)
                    ) {
                        firestoreRepo.updatePredictionTracking(currentUserId, record.id, eval)
                        updatedCount++
                    }
                }
            }

            _uiState.update {
                it.copy(
                    isRefreshingTracking = false,
                    feedbackMessage = if (updatedCount > 0) "Aggiornato tracking di $updatedCount previsioni." else "Previsioni aperte già allineate ai prezzi Kraken."
                )
            }
        }
    }

    fun deletePrediction(predictionId: String) {
        viewModelScope.launch {
            val res = firestoreRepo.deletePrediction(currentUserId, predictionId)
            _uiState.update {
                it.copy(
                    selectedPredictionForDetail = null,
                    feedbackMessage = if (res.isSuccess) "Analisi rimossa dallo storico." else "Errore eliminazione."
                )
            }
        }
    }

    fun saveSettings(
        preferredTimeframe: String,
        defaultAsset: String,
        autoSave: Boolean,
        kSl: Double,
        kTp1: Double,
        kTp2: Double,
        kTp3: Double
    ) {
        viewModelScope.launch {
            val res = firestoreRepo.updateUserSettings(
                userId = currentUserId,
                preferredTimeframe = preferredTimeframe,
                defaultAsset = defaultAsset,
                autoSave = autoSave,
                kSl = kSl,
                kTp1 = kTp1,
                kTp2 = kTp2,
                kTp3 = kTp3
            )
            _uiState.update {
                it.copy(
                    feedbackMessage = if (res.isSuccess) "Impostazioni quantitative salvate." else "Errore salvataggio impostazioni."
                )
            }
        }
    }

    companion object {
        private const val TAG = "QScalpViewModel"
        const val AUTO_REFRESH_INTERVAL_SECONDS = 30
    }
}
