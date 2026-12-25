package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.AiRiskSuggestion
import com.example.domain.model.AnalysisReport
import com.example.domain.model.ContractSpec
import com.example.domain.model.DataStatus
import com.example.domain.model.ProbValidationStatus
import com.example.domain.model.QuantModelParams
import com.example.domain.model.SignalDirection
import com.example.domain.model.TickerNormalizer
import com.example.domain.model.Timeframe
import com.example.domain.model.TrafficLight
import com.example.domain.quant.QuantIndicatorEngine
import com.example.ui.QScalpUiState
import com.example.ui.UiState
import com.example.ui.components.AssetBadge
import com.example.ui.components.AutoLevelsEngineCard
import com.example.ui.components.FactorsAndRisksCard
import com.example.ui.components.FavoritesWatchlistSection
import com.example.ui.components.IndicatorsBreakdownCard
import com.example.ui.components.MarketMicrostructureCard
import com.example.ui.components.OrderBookDepthCard
import com.example.ui.components.QuantPriceChart
import com.example.ui.components.TrafficLightPill
import com.example.ui.theme.AcidLime
import com.example.ui.theme.InkDark
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkWhite
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianHairline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.SageDock
import com.example.ui.theme.SignalGreen
import com.example.ui.theme.SignalRed
import com.example.ui.theme.SignalYellow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
fun AnalysisDashboardScreen(
    uiState: QScalpUiState,
    currentParams: QuantModelParams = QuantModelParams(),
    onTickerChange: (String) -> Unit,
    onSelectAssetQuick: (String) -> Unit,
    onSelectTimeframe: (Timeframe) -> Unit,
    onAnalyzeClick: () -> Unit,
    onSaveClick: () -> Unit,
    onOpenDetail: (Boolean) -> Unit,
    onRefreshMarkets: () -> Unit = {},
    onToggleFavorite: (String) -> Unit = {},
    onToggleAutoRefresh: (Boolean) -> Unit = {},
    onRequestAiRiskParams: () -> Unit = {},
    onApplyAiRiskSuggestion: (AiRiskSuggestion) -> Unit = {},
    onDismissAiRiskSuggestion: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showMarketsSheet by remember { mutableStateOf(false) }

    if (uiState.showCurrentSignalDetail && uiState.analysisState is UiState.Success) {
        val currentReport = uiState.analysisState.data
        BackHandler { onOpenDetail(false) }
        SignalDetailView(
            report = currentReport,
            isSaving = uiState.isSaving,
            isSaved = uiState.lastSavedReportEpochMs == currentReport.generatedAtUtcMs,
            currentParams = currentParams,
            aiSuggestionState = uiState.aiSuggestionState,
            onSaveClick = onSaveClick,
            onRequestAiRiskParams = onRequestAiRiskParams,
            onApplyAiRiskSuggestion = onApplyAiRiskSuggestion,
            onDismissAiRiskSuggestion = onDismissAiRiskSuggestion,
            onBack = { onOpenDetail(false) },
            modifier = modifier
        )
        return
    }

    if (showMarketsSheet) {
        AllMarketsBottomSheet(
            markets = uiState.availableMarkets,
            favoriteTickers = uiState.favoriteTickers,
            isLoading = uiState.isLoadingMarkets,
            selectedTicker = TickerNormalizer.normalizeQuery(uiState.tickerInput),
            onRefresh = onRefreshMarkets,
            onToggleFavorite = onToggleFavorite,
            onSelectMarket = { spec ->
                showMarketsSheet = false
                onSelectAssetQuick(spec.ticker)
            },
            onDismiss = { showMarketsSheet = false }
        )
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                TickerAndTimeframeControls(
                    tickerInput = uiState.tickerInput,
                    selectedTimeframe = uiState.selectedTimeframe,
                    isLoading = uiState.analysisState is UiState.Loading,
                    marketsCount = uiState.availableMarkets.size,
                    onTickerChange = onTickerChange,
                    onSelectAssetQuick = onSelectAssetQuick,
                    onOpenMarketsSheet = {
                        if (uiState.availableMarkets.isEmpty()) onRefreshMarkets()
                        showMarketsSheet = true
                    },
                    onSelectTimeframe = onSelectTimeframe,
                    onAnalyzeClick = onAnalyzeClick
                )
            }

            // Home Favorites / Watchlist carousel
            item {
                FavoritesWatchlistSection(
                    favoriteTickers = uiState.favoriteTickers,
                    availableMarkets = uiState.availableMarkets,
                    selectedTicker = TickerNormalizer.normalizeQuery(uiState.tickerInput),
                    onSelectTicker = onSelectAssetQuick,
                    onManageClick = {
                        if (uiState.availableMarkets.isEmpty()) onRefreshMarkets()
                        showMarketsSheet = true
                    }
                )
            }

            when (val state = uiState.analysisState) {
                is UiState.Idle, is UiState.Loading -> {
                    item {
                        LoadingAnalysisCard(ticker = uiState.tickerInput)
                    }
                }
                is UiState.Error -> {
                    item {
                        ErrorAnalysisCard(
                            message = state.message,
                            onRetry = onAnalyzeClick
                        )
                    }
                }
                is UiState.Success -> {
                    val report = state.data
                    val isFav = uiState.favoriteTickers.any { it.equals(report.ticker, ignoreCase = true) }
                    item {
                        HeroPriceAndChartBlock(
                            report = report,
                            isFavorite = isFav,
                            autoRefreshEnabled = uiState.autoRefreshEnabled,
                            secondsUntilNextRefresh = uiState.secondsUntilNextRefresh,
                            onToggleAutoRefresh = { onToggleAutoRefresh(!uiState.autoRefreshEnabled) },
                            onToggleFavorite = { onToggleFavorite(report.ticker) }
                        )
                    }
                    item {
                        TwoColumnScoresBlock(report = report)
                    }
                    item {
                        SignalSummaryAndLevelsBlock(
                            report = report,
                            isSaving = uiState.isSaving,
                            isSaved = uiState.lastSavedReportEpochMs == report.generatedAtUtcMs,
                            onSaveClick = onSaveClick,
                            onOpenDetail = { onOpenDetail(true) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TickerAndTimeframeControls(
    tickerInput: String,
    selectedTimeframe: Timeframe,
    isLoading: Boolean,
    marketsCount: Int,
    onTickerChange: (String) -> Unit,
    onSelectAssetQuick: (String) -> Unit,
    onOpenMarketsSheet: () -> Unit,
    onSelectTimeframe: (Timeframe) -> Unit,
    onAnalyzeClick: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Ticker Input + ANALIZZA CTA
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ObsidianSurface,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = "Ticker",
                        tint = InkMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    BasicTextField(
                        value = tickerInput,
                        onValueChange = onTickerChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleMedium.copy(color = InkWhite),
                        cursorBrush = SolidColor(AcidLime),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onAnalyzeClick() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ticker_input"),
                        decorationBox = { innerTextField ->
                            if (tickerInput.isEmpty()) {
                                Text(
                                    text = "BTC, ETH, XRP, DOGE, SUI...",
                                    color = InkMuted,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            innerTextField()
                        }
                    )
                }
            }

            Button(
                onClick = onAnalyzeClick,
                enabled = !isLoading,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AcidLime,
                    contentColor = InkDark
                ),
                contentPadding = PaddingValues(horizontal = 18.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("analyze_button")
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = InkDark,
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(
                        text = "ANALIZZA",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = InkDark
                        )
                    )
                }
            }
        }

        // Quick Pill Row + "Mercati" picker matching "1h 8h 1d 1w 1m 6m 1y" in center mockup
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val normalizedCurrent = TickerNormalizer.normalizeQuery(tickerInput)
            val quickTickers = remember(normalizedCurrent) {
                buildList {
                    add("BTC")
                    add("ETH")
                    add("SOL")
                    if (normalizedCurrent.isNotBlank() && normalizedCurrent !in listOf("BTC", "ETH", "SOL")) {
                        add(0, normalizedCurrent)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onOpenMarketsSheet,
                    shape = RoundedCornerShape(10.dp),
                    color = ObsidianSurfaceElevated,
                    border = BorderStroke(1.dp, AcidLime.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("open_markets_sheet")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Apps,
                            contentDescription = "Tutti i mercati Kraken",
                            tint = AcidLime,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (marketsCount > 0) "Mercati ($marketsCount)" else "Mercati",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = AcidLime,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }

                quickTickers.forEach { ticker ->
                    val selected = normalizedCurrent == ticker
                    SelectorPillChip(
                        text = ticker,
                        selected = selected,
                        onClick = { onSelectAssetQuick(ticker) },
                        testTag = "chip_asset_$ticker"
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Timeframe.entries.forEach { tf ->
                    SelectorPillChip(
                        text = tf.label,
                        selected = selectedTimeframe == tf,
                        onClick = { onSelectTimeframe(tf) },
                        testTag = "chip_tf_${tf.code}"
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectorPillChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) ObsidianSurfaceElevated else ObsidianBlack)
            .then(
                if (selected) Modifier.clickable(onClick = onClick) else Modifier.clickable(onClick = onClick)
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (selected) ObsidianSurfaceElevated else ObsidianBlack,
            border = BorderStroke(1.dp, if (selected) InkWhite else ObsidianBorder)
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.copy(
                    color = if (selected) InkWhite else InkMuted,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
            )
        }
    }
}

@Composable
private fun HeroPriceAndChartBlock(
    report: AnalysisReport,
    isFavorite: Boolean,
    autoRefreshEnabled: Boolean,
    secondsUntilNextRefresh: Int,
    onToggleAutoRefresh: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val lightLabel = when (report.trafficLight) {
        TrafficLight.GREEN -> "VERDE"
        TrafficLight.YELLOW -> "GIALLO"
        TrafficLight.RED -> "ROSSO"
    }
    val directionLabel = when (report.direction) {
        SignalDirection.LONG -> "LONG"
        SignalDirection.SHORT -> "SHORT"
        SignalDirection.ATTENDERE -> "ATTENDERE"
        SignalDirection.INVALID -> "NON VALIDA"
    }
    val accent = when (report.direction) {
        SignalDirection.LONG -> AcidLime
        SignalDirection.SHORT -> SignalRed
        SignalDirection.ATTENDERE -> SignalYellow
        SignalDirection.INVALID -> SignalRed
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Auto-refresh status pill + Traffic Light row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onToggleAutoRefresh)
                    .testTag("toggle_auto_refresh"),
                contentAlignment = Alignment.CenterStart
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (autoRefreshEnabled) AcidLime.copy(alpha = 0.14f) else ObsidianSurface,
                    border = BorderStroke(1.dp, if (autoRefreshEnabled) AcidLime.copy(alpha = 0.5f) else ObsidianBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (autoRefreshEnabled) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            contentDescription = if (autoRefreshEnabled) "Metti in pausa aggiornamento automatico" else "Attiva aggiornamento automatico",
                            tint = if (autoRefreshEnabled) AcidLime else InkMuted,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = if (autoRefreshEnabled) "AUTO · ${secondsUntilNextRefresh}s" else "AUTO PAUSA",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (autoRefreshEnabled) AcidLime else InkMuted
                            )
                        )
                    }
                }
            }
            TrafficLightPill(
                trafficLight = report.trafficLight,
                label = "$lightLabel · $directionLabel"
            )
        }

        // Sub-header row matching "Wallet Value" | "1.9%"
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${report.contractId} · Kraken ${if (report.connectionHealthy) "LIVE" else "ALERT"}",
                style = MaterialTheme.typography.bodyMedium,
                color = InkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            report.change24hPct?.let { ch ->
                Text(
                    text = String.format(Locale.US, "%+.2f%% (24h)", ch),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (ch >= 0) SignalGreen else SignalRed
                )
            }
        }

        // Giant Hero Price + Star Favorite toggle matching "$264,029.74"
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = QuantIndicatorEngine.formatPrice(report.referencePrice),
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Normal,
                    color = InkWhite
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.testTag("hero_favorite_toggle")
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Outlined.StarOutline,
                    contentDescription = if (isFavorite) "Rimuovi ${report.ticker} dai preferiti" else "Aggiungi ${report.ticker} ai preferiti",
                    tint = if (isFavorite) AcidLime else InkMuted,
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        val chartBadge = when {
            report.levels != null -> "Entry ${QuantIndicatorEngine.formatPrice(report.levels.entryPrice)}"
            else -> "Core ${String.format(Locale.US, "%+.2f", report.coreQuantScore)}"
        }

        QuantPriceChart(
            points = report.chartPoints,
            highlightBadgeText = chartBadge,
            accentColor = accent
        )
    }
}

@Composable
private fun TwoColumnScoresBlock(report: AnalysisReport) {
    // Matches "Realized PL | Unrealized PL" two-column block directly below chart
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("Quant Score LONG", style = MaterialTheme.typography.bodyMedium, color = InkMuted)
            Text(
                text = "${report.quantScoreLong}/100",
                style = MaterialTheme.typography.headlineLarge.copy(
                    color = if (report.quantScoreLong >= 75) AcidLime else InkWhite
                )
            )
            Text(
                text = "Copertura dati ${report.dataCoveragePct}% · ${report.overallDataQuality.name}",
                style = MaterialTheme.typography.labelSmall,
                color = InkMuted
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("Quant Score SHORT", style = MaterialTheme.typography.bodyMedium, color = InkMuted)
            Text(
                text = "${report.quantScoreShort}/100",
                style = MaterialTheme.typography.headlineLarge.copy(
                    color = if (report.quantScoreShort >= 75) SignalRed else InkWhite
                )
            )
            Text(
                text = "UTC ${formatUtcTime(report.feedTimestampUtcMs)} · Spread ${
                    report.spreadPct?.let { String.format(Locale.US, "%.3f%%", it) } ?: "N/D"
                }",
                style = MaterialTheme.typography.labelSmall,
                color = InkMuted
            )
        }
    }
}

@Composable
private fun SignalSummaryAndLevelsBlock(
    report: AnalysisReport,
    isSaving: Boolean,
    isSaved: Boolean,
    onSaveClick: () -> Unit,
    onOpenDetail: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    AssetBadge(symbol = report.ticker, size = 34.dp)
                    Column {
                        Text(
                            text = "Esito: ${if (report.direction == SignalDirection.INVALID) "ANALISI NON VALIDA" else report.direction.name}",
                            style = MaterialTheme.typography.titleMedium,
                            color = InkWhite
                        )
                        Text(
                            text = "Timeframe ${report.timeframe.code} · Modello ${report.modelVersion}",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkMuted
                        )
                    }
                }
                report.levels?.let { lvl ->
                    val badgeColor = if (lvl.isBiasProjection) SignalYellow else AcidLime
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = badgeColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = if (lvl.isBiasProjection) "AUTO · BIAS ${lvl.projectionDirection.name}" else "AUTO · LIVE",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = badgeColor,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            ),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Text(
                text = report.summaryIt,
                style = MaterialTheme.typography.bodyMedium,
                color = InkWhite
            )

            report.levels?.let { lvl ->
                HorizontalDivider(color = ObsidianHairline)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (lvl.isBiasProjection) {
                        Text(
                            text = "Livelli SL/TP automatici stimati sul bias ${lvl.projectionDirection.name} (setup non ancora confermato VERDE).",
                            style = MaterialTheme.typography.labelSmall,
                            color = SignalYellow
                        )
                    }
                    LevelRow("Entry Zone", "${QuantIndicatorEngine.formatPrice(lvl.entryZoneLow)} - ${QuantIndicatorEngine.formatPrice(lvl.entryZoneHigh)}", "ATR ${QuantIndicatorEngine.formatPrice(lvl.entryAtr)}", AcidLime)
                    LevelRow("Stop Loss", QuantIndicatorEngine.formatPrice(lvl.stopLoss), String.format(Locale.US, "-%.2f%% · %s", lvl.slDistancePct, lvl.slMethod), SignalRed)
                    LevelRow("Take Profit 1", QuantIndicatorEngine.formatPrice(lvl.tp1), String.format(Locale.US, "+%.2f%% · R:R %.2f · %s", lvl.tp1DistancePct, lvl.rrTp1, lvl.tp1Method), SignalGreen)
                    LevelRow("Take Profit 2", QuantIndicatorEngine.formatPrice(lvl.tp2), String.format(Locale.US, "+%.2f%% · R:R %.2f · %s", lvl.tp2DistancePct, lvl.rrTp2, lvl.tp2Method), SignalGreen)
                    LevelRow("Take Profit 3", QuantIndicatorEngine.formatPrice(lvl.tp3), String.format(Locale.US, "+%.2f%% · R:R %.2f · %s", lvl.tp3DistancePct, lvl.rrTp3, lvl.tp3Method), AcidLime)
                }
            }

            if (report.missingOrProxyNotes.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ObsidianSurfaceElevated,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = report.missingOrProxyNotes.joinToString(" • "),
                        style = MaterialTheme.typography.labelSmall,
                        color = SignalYellow,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onSaveClick,
                    enabled = !isSaving && !isSaved,
                    shape = RoundedCornerShape(16.dp),
                    color = if (isSaved) AcidLime.copy(alpha = 0.16f) else ObsidianSurfaceElevated,
                    border = BorderStroke(1.dp, if (isSaved) AcidLime else ObsidianBorder),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("save_analysis_icon_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                color = AcidLime,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(
                                imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                                contentDescription = if (isSaved) "Analisi salvata nello storico" else "Salva analisi nello storico",
                                tint = if (isSaved) AcidLime else InkWhite,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                Button(
                    onClick = onOpenDetail,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AcidLime,
                        contentColor = InkDark
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("show_full_analysis_button")
                ) {
                    Text(
                        text = "MOSTRA TUTTA L'ANALISI",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun LevelRow(
    label: String,
    priceText: String,
    metaText: String,
    accent: androidx.compose.ui.graphics.Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Text(text = label, style = MaterialTheme.typography.bodyMedium, color = InkMuted)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = priceText,
                style = MaterialTheme.typography.labelSmall.copy(
                    color = InkWhite,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
            )
            Text(
                text = metaText,
                style = MaterialTheme.typography.labelSmall,
                color = accent
            )
        }
    }
}

@Composable
private fun ProbabilityBlock(report: AnalysisReport) {
    val p = report.probability
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Probabilità Statistiche TP / SL",
                    style = MaterialTheme.typography.titleMedium,
                    color = InkWhite
                )
                Text(
                    text = if (p.validationStatus == ProbValidationStatus.VALIDATED) "VALIDATE" else "N/D",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = if (p.validationStatus == ProbValidationStatus.VALIDATED) AcidLime else SignalYellow,
                        fontWeight = FontWeight.Bold
                    )
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ProbStatCell("P(TP1)", p.probTp1?.let { String.format(Locale.US, "%.1f%%", it) } ?: "N/D")
                ProbStatCell("P(TP2)", p.probTp2?.let { String.format(Locale.US, "%.1f%%", it) } ?: "N/D")
                ProbStatCell("P(TP3)", p.probTp3?.let { String.format(Locale.US, "%.1f%%", it) } ?: "N/D")
                ProbStatCell("P(SL)", p.probSl?.let { String.format(Locale.US, "%.1f%%", it) } ?: "N/D")
            }

            Text(
                text = if (p.validationStatus == ProbValidationStatus.VALIDATED) {
                    "Campione out-of-sample: ${p.sampleCount} casi (${p.samplePeriod}) · ${p.modelVersion}. Eventi annidati: non sommare P(TP1..3)."
                } else {
                    p.reasonIfNd
                },
                style = MaterialTheme.typography.bodyMedium,
                color = InkMuted
            )
        }
    }
}

@Composable
private fun ProbStatCell(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = InkMuted)
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                color = if (value == "N/D") InkMuted else InkWhite,
                fontWeight = FontWeight.Bold
            )
        )
    }
}

@Composable
fun SignalDetailView(
    report: AnalysisReport,
    isSaving: Boolean,
    isSaved: Boolean,
    currentParams: QuantModelParams,
    aiSuggestionState: UiState<AiRiskSuggestion>,
    onSaveClick: () -> Unit,
    onRequestAiRiskParams: () -> Unit,
    onApplyAiRiskSuggestion: (AiRiskSuggestion) -> Unit,
    onDismissAiRiskSuggestion: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Torna all'analisi",
                                tint = InkWhite
                            )
                        }
                        Column {
                            Text(
                                text = "Dettaglio Analisi · ${report.ticker}",
                                style = MaterialTheme.typography.headlineMedium,
                                color = InkWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${report.contractId} · ${report.timeframe.code} · Core ${String.format(Locale.US, "%+.2f", report.coreQuantScore)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkMuted
                            )
                        }
                    }

                    IconButton(
                        onClick = onSaveClick,
                        enabled = !isSaving && !isSaved,
                        modifier = Modifier.testTag("detail_save_analysis_icon_button")
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                color = AcidLime,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(
                                imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                                contentDescription = if (isSaved) "Analisi salvata" else "Salva analisi",
                                tint = if (isSaved) AcidLime else InkWhite
                            )
                        }
                    }
                }
            }

            item {
                ProbabilityBlock(report = report)
            }

            item {
                AutoLevelsEngineCard(report = report)
            }

            if (report.marketSnapshot != null) {
                item {
                    MarketMicrostructureCard(report = report)
                }
                item {
                    OrderBookDepthCard(snapshot = report.marketSnapshot)
                }
            }

            report.levels?.let { lvl ->
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = ObsidianSurface,
                        border = BorderStroke(1.dp, ObsidianBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("Motivazione & Invalidazione Livelli", style = MaterialTheme.typography.titleMedium, color = InkWhite)
                            Text(lvl.levelRationale, style = MaterialTheme.typography.bodyMedium, color = InkMuted)
                            Text("Invalidazione: ${lvl.invalidationCondition}", style = MaterialTheme.typography.bodyMedium, color = SignalRed)
                        }
                    }
                }
            }

            item {
                FactorsAndRisksCard(report = report)
            }

            item {
                IndicatorsBreakdownCard(metrics = report.metrics)
            }
        }
    }
}

@Composable
private fun LoadingAnalysisCard(ticker: String) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = Modifier
            .fillMaxWidth()
            .height(260.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            CircularProgressIndicator(color = AcidLime)
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Recupero dati pubblici Kraken Derivatives ($ticker)...",
                style = MaterialTheme.typography.bodyMedium,
                color = InkMuted
            )
        }
    }
}

@Composable
private fun ErrorAnalysisCard(
    message: String,
    onRetry: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, SignalRed.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Analisi non disponibile", style = MaterialTheme.typography.titleMedium, color = SignalRed)
            Text(message, style = MaterialTheme.typography.bodyMedium, color = InkWhite)
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(containerColor = AcidLime, contentColor = InkDark),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.height(48.dp)
            ) {
                Text("Riprova", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AllMarketsBottomSheet(
    markets: List<ContractSpec>,
    favoriteTickers: List<String>,
    isLoading: Boolean,
    selectedTicker: String,
    onRefresh: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onSelectMarket: (ContractSpec) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by remember { mutableStateOf("") }
    var showOnlyFavorites by remember { mutableStateOf(false) }

    val favoriteSet = remember(favoriteTickers) {
        favoriteTickers.map { it.uppercase() }.toSet()
    }

    val filteredMarkets = remember(markets, searchQuery, showOnlyFavorites, favoriteSet) {
        val q = searchQuery.trim().uppercase()
        markets.filter { spec ->
            val favMatch = !showOnlyFavorites || favoriteSet.contains(spec.ticker.uppercase())
            val queryMatch = q.isBlank() ||
                spec.ticker.contains(q, ignoreCase = true) ||
                spec.contractId.contains(q, ignoreCase = true) ||
                spec.displayName.contains(q, ignoreCase = true)
            favMatch && queryMatch
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianSurface,
        contentColor = InkWhite
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Tutti i Mercati Kraken (${markets.size})",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = InkWhite
                    )
                    Text(
                        text = "Tocca la stella per salvare in Home (${favoriteTickers.size} preferiti)",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted
                    )
                }
                IconButton(onClick = onRefresh) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Aggiorna elenco mercati",
                        tint = AcidLime
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Chiudi elenco mercati",
                        tint = InkMuted
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectorPillChip(
                    text = "Tutti (${markets.size})",
                    selected = !showOnlyFavorites,
                    onClick = { showOnlyFavorites = false },
                    testTag = "markets_filter_all"
                )
                SelectorPillChip(
                    text = "Preferiti (${favoriteTickers.size})",
                    selected = showOnlyFavorites,
                    onClick = { showOnlyFavorites = true },
                    testTag = "markets_filter_favorites"
                )
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ObsidianBlack,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = "Cerca criptovaluta",
                        tint = InkMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it.uppercase().take(20) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = InkWhite),
                        cursorBrush = SolidColor(AcidLime),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("markets_search_input"),
                        decorationBox = { inner ->
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Cerca coin (es. XRP, DOGE, SUI, PEPE, ADA...)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = InkMuted
                                )
                            }
                            inner()
                        }
                    )
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Pulisci ricerca",
                                tint = InkMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            if (isLoading && markets.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = AcidLime)
                }
            } else if (filteredMarkets.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = when {
                            markets.isEmpty() -> "Elenco mercati non disponibile. Controlla la connessione e premi Aggiorna."
                            showOnlyFavorites && searchQuery.isBlank() -> "Nessuna crypto nei preferiti. Passa a \"Tutti\" e tocca la stella per aggiungerla."
                            else -> "Nessun perpetual trovato per \"$searchQuery\""
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkMuted
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredMarkets, key = { it.contractId }) { spec ->
                        val isSelected = spec.ticker == selectedTicker
                        val isFav = favoriteSet.contains(spec.ticker.uppercase())
                        Surface(
                            onClick = { onSelectMarket(spec) },
                            shape = RoundedCornerShape(16.dp),
                            color = if (isSelected) ObsidianSurfaceElevated else ObsidianBlack,
                            border = BorderStroke(1.dp, if (isSelected) AcidLime else ObsidianBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("market_row_${spec.ticker}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AssetBadge(symbol = spec.ticker, size = 36.dp)
                                    Column {
                                        Text(
                                            text = spec.ticker,
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected) AcidLime else InkWhite
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${spec.contractId} · Tick ${spec.tickSize}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = InkMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = spec.lastPrice?.let { QuantIndicatorEngine.formatPrice(it) } ?: "N/D",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            color = InkWhite
                                        )
                                    )
                                    spec.change24hPct?.let { ch ->
                                        Text(
                                            text = String.format(Locale.US, "%+.2f%%", ch),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (ch >= 0) SignalGreen else SignalRed
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = { onToggleFavorite(spec.ticker) },
                                    modifier = Modifier.testTag("toggle_fav_${spec.ticker}")
                                ) {
                                    Icon(
                                        imageVector = if (isFav) Icons.Rounded.Star else Icons.Outlined.StarOutline,
                                        contentDescription = if (isFav) "Rimuovi ${spec.ticker} dai preferiti" else "Aggiungi ${spec.ticker} ai preferiti",
                                        tint = if (isFav) AcidLime else InkMuted,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatUtcTime(epochMs: Long): String {
    val sdf = SimpleDateFormat("HH:mm:ss", Locale.US)
    sdf.timeZone = TimeZone.getTimeZone("UTC")
    return sdf.format(Date(epochMs))
}
