package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.firebase.PredictionRecord
import com.example.domain.model.ProbValidationStatus
import com.example.domain.model.SignalDirection
import com.example.domain.model.TrackingStatus
import com.example.domain.quant.QuantIndicatorEngine
import com.example.ui.HistoryFilter
import com.example.ui.QScalpUiState
import com.example.ui.UiState
import com.example.ui.components.AssetBadge
import com.example.ui.components.MiniBentoSparkChart
import com.example.ui.theme.AcidLime
import com.example.ui.theme.InkDark
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkWhite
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
import kotlin.math.abs

@Composable
fun HistoryBentoScreen(
    uiState: QScalpUiState,
    predictionsState: UiState<List<PredictionRecord>>,
    onFilterChange: (HistoryFilter) -> Unit,
    onRefreshTracking: () -> Unit,
    onSelectPrediction: (PredictionRecord?) -> Unit,
    onDeletePrediction: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val selected = uiState.selectedPredictionForDetail
    if (selected != null) {
        BackHandler { onSelectPrediction(null) }
        PredictionDetailView(
            record = selected,
            onBack = { onSelectPrediction(null) },
            onDelete = { onDeletePrediction(selected.id) },
            modifier = modifier
        )
        return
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Matching "Transactions\nHistory" 2-line display header in left mockup
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        text = "Storico\nAnalisi",
                        style = MaterialTheme.typography.displayMedium.copy(
                            color = InkWhite,
                            lineHeight = 36.sp
                        )
                    )
                    Surface(
                        onClick = onRefreshTracking,
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianSurface,
                        border = BorderStroke(1.dp, ObsidianBorder),
                        modifier = Modifier.testTag("refresh_tracking_button")
                    ) {
                        Text(
                            text = if (uiState.isRefreshingTracking) "Aggiorno..." else "Aggiorna Tracking",
                            style = MaterialTheme.typography.labelSmall.copy(color = AcidLime),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
            }

            // Filter Strip (dynamic assets from saved history)
            item {
                val availableTickers = ((predictionsState as? UiState.Success)?.data ?: emptyList())
                    .map { it.parsedSymbol() }
                    .filter { it.isNotBlank() }
                    .distinct()
                HistoryFilterBar(
                    filter = uiState.historyFilter,
                    availableTickers = availableTickers,
                    onFilterChange = onFilterChange
                )
            }

            when (predictionsState) {
                is UiState.Loading, is UiState.Idle -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = AcidLime)
                        }
                    }
                }
                is UiState.Error -> {
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = ObsidianSurface,
                            border = BorderStroke(1.dp, SignalRed.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = predictionsState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = SignalRed,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                }
                is UiState.Success -> {
                    val filtered = applyHistoryFilter(predictionsState.data, uiState.historyFilter)
                    if (filtered.isEmpty()) {
                        item {
                            EmptyHistoryCard()
                        }
                    } else {
                        // 2-column Bento staggered layout matching left screen of reference mockup
                        val leftCol = filtered.filterIndexed { index, _ -> index % 2 == 0 }
                        val rightCol = filtered.filterIndexed { index, _ -> index % 2 == 1 }
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    leftCol.forEachIndexed { idx, rec ->
                                        BentoPredictionCard(
                                            record = rec,
                                            showChart = (rec.parsedDirection() != SignalDirection.ATTENDERE) && (idx % 2 == 1 || leftCol.size == 1),
                                            onClick = { onSelectPrediction(rec) }
                                        )
                                    }
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    rightCol.forEachIndexed { idx, rec ->
                                        BentoPredictionCard(
                                            record = rec,
                                            showChart = (rec.parsedDirection() != SignalDirection.ATTENDERE) && (idx % 2 == 0),
                                            onClick = { onSelectPrediction(rec) }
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
}

@Composable
private fun HistoryFilterBar(
    filter: HistoryFilter,
    availableTickers: List<String>,
    onFilterChange: (HistoryFilter) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val tickers = if (availableTickers.isEmpty()) listOf("BTC", "ETH", "SOL") else availableTickers
        val assetOptions = listOf("ALL" to "Tutti") + tickers.map { it to it }
        assetOptions.forEach { (key, label) ->
            FilterChipPill(
                label = label,
                selected = filter.asset == key,
                onClick = { onFilterChange(filter.copy(asset = key)) }
            )
        }
        val statusOptions = listOf("OPEN" to "Aperte", "CLOSED" to "Concluse", "AMBIGUOUS" to "Ambigue")
        statusOptions.forEach { (key, label) ->
            val selected = filter.statusGroup == key
            FilterChipPill(
                label = label,
                selected = selected,
                onClick = {
                    onFilterChange(filter.copy(statusGroup = if (selected) "ALL" else key))
                }
            )
        }
    }
}

@Composable
private fun FilterChipPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) AcidLime else ObsidianSurface,
        border = BorderStroke(1.dp, if (selected) AcidLime else ObsidianBorder),
        modifier = Modifier.minimumInteractiveComponentSize()
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                color = if (selected) InkDark else InkMuted,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun BentoPredictionCard(
    record: PredictionRecord,
    showChart: Boolean,
    onClick: () -> Unit
) {
    val tracking = record.parsedTrackingStatus()
    val dir = record.parsedDirection()
    val statusColor = when {
        tracking == TrackingStatus.STOP_HIT -> SignalRed
        tracking == TrackingStatus.AMBIGUOUS -> SignalYellow
        tracking == TrackingStatus.TARGET_1_HIT ||
            tracking == TrackingStatus.TARGET_2_HIT ||
            tracking == TrackingStatus.TARGET_3_HIT -> SignalGreen
        else -> InkMuted
    }
    val chartAccent = when {
        tracking == TrackingStatus.TARGET_3_HIT || tracking == TrackingStatus.TARGET_2_HIT || tracking == TrackingStatus.TARGET_1_HIT -> AcidLime
        tracking == TrackingStatus.STOP_HIT -> SignalRed
        else -> SageDock
    }

    val deltaPct = if (record.entryPrice > 0.0 && (record.lastCheckedPrice ?: 0.0) > 0.0) {
        val lastP = record.lastCheckedPrice ?: record.entryPrice
        val raw = ((lastP - record.entryPrice) / record.entryPrice) * 100.0
        if (dir == SignalDirection.SHORT) -raw else raw
    } else 0.0

    val dateStr = record.createdAt?.toDate()?.let { d ->
        SimpleDateFormat("dd.MM · HH:mm", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(d)
    } ?: "UTC"

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("prediction_card_${record.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AssetBadge(symbol = record.parsedSymbol(), size = 34.dp)
                Column {
                    Text(
                        text = "${dir.name} ${record.timeframe}",
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                        color = InkWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = dateStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted
                    )
                }
            }

            if (showChart) {
                MiniBentoSparkChart(
                    seedValues = listOf(
                        0.32,
                        (record.quantScoreLong / 100.0),
                        (record.quantScoreShort / 100.0),
                        0.68,
                        abs(deltaPct).coerceIn(0.1, 0.95)
                    ),
                    lineColor = chartAccent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(66.dp)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "${record.symbol} · L${record.quantScoreLong}/S${record.quantScoreShort}",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted
                )
                Text(
                    text = QuantIndicatorEngine.formatPrice(record.entryPrice),
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                        color = InkWhite
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
                Text(
                    text = tracking.labelIt,
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun EmptyHistoryCard() {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.History,
                contentDescription = null,
                tint = AcidLime,
                modifier = Modifier.size(36.dp)
            )
            Text(
                text = "Nessuna analisi salvata",
                style = MaterialTheme.typography.titleMedium,
                color = InkWhite
            )
            Text(
                text = "Esegui un'analisi su qualsiasi perpetual Kraken e premi SALVA ANALISI per avviare il tracking virtuale immutabile.",
                style = MaterialTheme.typography.bodyMedium,
                color = InkMuted
            )
        }
    }
}

@Composable
fun PredictionDetailView(
    record: PredictionRecord,
    onBack: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tracking = record.parsedTrackingStatus()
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
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "Torna allo storico",
                                tint = InkWhite
                            )
                        }
                        Text(
                            text = "Snapshot ${record.symbol} · ${record.direction}",
                            style = MaterialTheme.typography.headlineMedium,
                            color = InkWhite
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Elimina analisi",
                            tint = SignalRed
                        )
                    }
                }
            }

            item {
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
                        Text(
                            text = "Stato Tracking: ${tracking.labelIt}",
                            style = MaterialTheme.typography.titleMedium,
                            color = AcidLime
                        )
                        record.lastEventNote?.let {
                            Text(text = it, style = MaterialTheme.typography.bodyMedium, color = InkWhite)
                        }
                        HorizontalDivider(color = ObsidianHairline)
                        SnapshotLine("Contratto", "${record.contractId} (${record.timeframe})")
                        SnapshotLine("Score LONG / SHORT", "${record.quantScoreLong} / ${record.quantScoreShort}")
                        SnapshotLine("Copertura & Qualità", "${record.dataCoverage}% (${record.dataQuality})")
                        SnapshotLine("Entry Immutabile", QuantIndicatorEngine.formatPrice(record.entryPrice))
                        if (record.stopLoss > 0.0) {
                            SnapshotLine("Stop Loss", QuantIndicatorEngine.formatPrice(record.stopLoss))
                            SnapshotLine("TP1 / TP2 / TP3", "${QuantIndicatorEngine.formatPrice(record.tp1)} / ${QuantIndicatorEngine.formatPrice(record.tp2)} / ${QuantIndicatorEngine.formatPrice(record.tp3)}")
                        }
                        SnapshotLine(
                            "Probabilità",
                            if (record.parsedProbStatus() == ProbValidationStatus.VALIDATED) {
                                "TP1 ${record.probTp1?.let { String.format(Locale.US, "%.1f%%", it) } ?: "N/D"} · SL ${record.probSl?.let { String.format(Locale.US, "%.1f%%", it) } ?: "N/D"}"
                            } else "N/D (non validate)"
                        )
                        SnapshotLine("Modello", record.modelVersion)
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Motivazioni & Rischi Salvati", style = MaterialTheme.typography.titleMedium, color = InkWhite)
                        Text(record.explanation, style = MaterialTheme.typography.bodyMedium, color = InkWhite)
                        Text("Indicatori: ${record.indicatorSummary}", style = MaterialTheme.typography.labelSmall, color = InkMuted)
                        Text("Rischi: ${record.risks}", style = MaterialTheme.typography.bodyMedium, color = SignalYellow)
                    }
                }
            }

            item {
                Button(
                    onClick = onBack,
                    colors = ButtonDefaults.buttonColors(containerColor = ObsidianSurfaceElevated, contentColor = InkWhite),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text("Chiudi Dettaglio")
                }
            }
        }
    }
}

@Composable
private fun SnapshotLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = InkMuted)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(color = InkWhite, fontSize = 12.sp)
        )
    }
}

private fun applyHistoryFilter(
    items: List<PredictionRecord>,
    filter: HistoryFilter
): List<PredictionRecord> {
    return items.filter { rec ->
        val assetMatch = filter.asset == "ALL" || rec.parsedSymbol() == filter.asset.uppercase()
        val status = rec.parsedTrackingStatus()
        val statusMatch = when (filter.statusGroup) {
            "OPEN" -> !status.isTerminal
            "CLOSED" -> status.isTerminal && status != TrackingStatus.AMBIGUOUS
            "AMBIGUOUS" -> status == TrackingStatus.AMBIGUOUS || rec.ambiguous
            else -> true
        }
        assetMatch && statusMatch
    }
}
