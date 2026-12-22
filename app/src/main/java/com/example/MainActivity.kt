package com.example

import android.Manifest
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.configureAppCheck
import com.example.data.firebase.QScalpFirestoreRepository
import com.example.data.kraken.KrakenMarketRepository
import com.example.domain.model.QuantModelParams
import com.example.domain.model.TrackingStatus
import com.example.notifications.SignalNotificationHelper
import com.example.ui.MainTab
import com.example.ui.QScalpViewModel
import com.example.ui.UiState
import com.example.ui.components.FloatingPillDock
import com.example.ui.components.QScalpTopBar
import com.example.ui.screens.AnalysisDashboardScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.HistoryBentoScreen
import com.example.ui.screens.PerformanceRiskScreen
import com.example.ui.screens.SettingsAccountScreen
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.QScalpTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Must run immediately after super.onCreate() and before any Firebase AI/ViewModel call.
        configureAppCheck(this, intent)
        SignalNotificationHelper.ensureChannel(this)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        setContent {
            QScalpTheme {
                AppContent()
            }
        }
    }
}

@Composable
fun AppContent() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedQScalpApp(
                currentUserId = user.uid,
                userEmail = user.email,
                userDisplayName = user.displayName,
                userPhotoUrl = user.photoUrl?.toString(),
                onSignedOut = { currentUser = Firebase.auth.currentUser }
            )
        }
    }
}

@Composable
fun AuthenticatedQScalpApp(
    currentUserId: String,
    userEmail: String?,
    userDisplayName: String?,
    userPhotoUrl: String?,
    onSignedOut: () -> Unit
) {
    val viewModel: QScalpViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                QScalpViewModel(
                    krakenRepo = KrakenMarketRepository(),
                    firestoreRepo = QScalpFirestoreRepository(db),
                    currentUserId = currentUserId,
                    userEmail = userEmail,
                    userDisplayName = userDisplayName,
                    userPhotoUrl = userPhotoUrl
                )
            }
        }
    )

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val profileState by viewModel.userProfileState.collectAsStateWithLifecycle()
    val predictionsState by viewModel.predictionsState.collectAsStateWithLifecycle()
    val perfStats by viewModel.performanceStats.collectAsStateWithLifecycle()

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            viewModel.toggleNotifications(false)
        }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !SignalNotificationHelper.hasPermission(context)
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(uiState.notificationsEnabled, uiState.notificationScope, uiState.favoriteTickers) {
        SignalNotificationHelper.cachePreferences(
            context = context,
            enabled = uiState.notificationsEnabled,
            scope = uiState.notificationScope,
            favoriteTickers = uiState.favoriteTickers
        )
    }

    LaunchedEffect(viewModel) {
        viewModel.favorableAlertEvent.collect { report ->
            val current = viewModel.uiState.value
            SignalNotificationHelper.notifyIfFavorableSetup(
                context = context,
                report = report,
                scope = current.notificationScope,
                favoriteTickers = current.favoriteTickers
            )
        }
    }

    LaunchedEffect(lifecycleOwner, uiState.autoRefreshEnabled) {
        if (!uiState.autoRefreshEnabled) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(1_000L)
                viewModel.tickAutoRefresh()
            }
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(uiState.feedbackMessage) {
        val msg = uiState.feedbackMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearFeedback()
        }
    }

    val currentParams = (profileState as? UiState.Success)?.data?.toModelParams() ?: QuantModelParams()
    val isCurrentSaved = (uiState.analysisState as? UiState.Success)?.data?.generatedAtUtcMs == uiState.lastSavedReportEpochMs &&
        uiState.lastSavedReportEpochMs != null
    val hasOpenTracking = ((predictionsState as? UiState.Success)?.data ?: emptyList())
        .any { !it.parsedTrackingStatus().isTerminal && it.parsedTrackingStatus() != TrackingStatus.INVALIDATED }

    Scaffold(
        containerColor = ObsidianBlack,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        modifier = Modifier.fillMaxSize()
    ) { _ ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBlack)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                QScalpTopBar(
                    displayName = userDisplayName ?: userEmail ?: "Q-SCALP",
                    isSaved = isCurrentSaved,
                    hasOpenTracking = hasOpenTracking,
                    onAvatarClick = { viewModel.selectTab(MainTab.SETTINGS) },
                    onSaveClick = {
                        if (uiState.currentTab == MainTab.ANALYSIS) {
                            viewModel.saveCurrentAnalysis()
                        } else {
                            viewModel.selectTab(MainTab.ANALYSIS)
                        }
                    },
                    onRefreshClick = {
                        if (uiState.currentTab == MainTab.HISTORY || uiState.currentTab == MainTab.PERFORMANCE) {
                            viewModel.refreshVirtualTracking()
                        } else {
                            viewModel.analyzeCurrentSymbol()
                        }
                    }
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    when (uiState.currentTab) {
                        MainTab.HISTORY -> HistoryBentoScreen(
                            uiState = uiState,
                            predictionsState = predictionsState,
                            onFilterChange = viewModel::updateFilter,
                            onRefreshTracking = viewModel::refreshVirtualTracking,
                            onSelectPrediction = viewModel::openPredictionDetail,
                            onDeletePrediction = viewModel::deletePrediction
                        )
                        MainTab.ANALYSIS -> AnalysisDashboardScreen(
                            uiState = uiState,
                            currentParams = currentParams,
                            onTickerChange = viewModel::onTickerInputChanged,
                            onSelectAssetQuick = viewModel::selectAssetQuick,
                            onSelectTimeframe = viewModel::selectTimeframe,
                            onAnalyzeClick = { viewModel.analyzeCurrentSymbol(isAutoRefresh = false) },
                            onSaveClick = viewModel::saveCurrentAnalysis,
                            onOpenDetail = viewModel::openCurrentSignalDetail,
                            onRefreshMarkets = { viewModel.loadAvailableMarkets(forceRefresh = true) },
                            onToggleFavorite = viewModel::toggleFavoriteTicker,
                            onToggleAutoRefresh = viewModel::toggleAutoRefresh,
                            onRequestAiRiskParams = viewModel::requestAiRiskParams,
                            onApplyAiRiskSuggestion = viewModel::applyAiRiskSuggestion,
                            onDismissAiRiskSuggestion = viewModel::dismissAiRiskSuggestion
                        )
                        MainTab.PERFORMANCE -> PerformanceRiskScreen(
                            stats = perfStats,
                            analysisState = uiState.analysisState
                        )
                        MainTab.SETTINGS -> SettingsAccountScreen(
                            userEmail = userEmail,
                            userDisplayName = userDisplayName,
                            profileState = profileState,
                            availableMarkets = uiState.availableMarkets,
                            autoRefreshEnabled = uiState.autoRefreshEnabled,
                            notificationsEnabled = uiState.notificationsEnabled,
                            notificationScope = uiState.notificationScope,
                            favoriteTickers = uiState.favoriteTickers,
                            fcmTokenRegistered = uiState.fcmTokenRegistered,
                            hasAnalysisReport = uiState.analysisState is UiState.Success,
                            aiSuggestionState = uiState.aiSuggestionState,
                            onToggleAutoRefresh = viewModel::toggleAutoRefresh,
                            onToggleNotifications = viewModel::toggleNotifications,
                            onSetNotificationScope = viewModel::setNotificationScope,
                            onRequestAiRiskParams = viewModel::requestAiRiskParams,
                            onApplyAiRiskSuggestion = viewModel::applyAiRiskSuggestion,
                            onDismissAiRiskSuggestion = viewModel::dismissAiRiskSuggestion,
                            onSaveSettings = viewModel::saveSettings,
                            onSignedOut = onSignedOut
                        )
                    }
                }
            }

            FloatingPillDock(
                currentTab = uiState.currentTab,
                onSelectTab = viewModel::selectTab,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}
