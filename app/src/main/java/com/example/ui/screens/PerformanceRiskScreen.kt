package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.firebase.AssetBreakdown
import com.example.data.firebase.PerformanceStats
import com.example.domain.model.AnalysisReport
import com.example.ui.UiState
import com.example.ui.components.SegmentedTickGauge
import com.example.ui.components.SemiCircularGauge
import com.example.ui.theme.AcidLime
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkWhite
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianHairline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.SageDock
import com.example.ui.theme.SignalGreen
import com.example.ui.theme.SignalRed
import com.example.ui.theme.SignalYellow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
fun PerformanceRiskScreen(
    stats: PerformanceStats,
    analysisState: UiState<AnalysisReport>,
    modifier: Modifier = Modifier
) {
    val latestReport = (analysisState as? UiState.Success)?.data
    val headlineGaugePct = when {
        stats.closedCount > 0 -> stats.winRatePct.toFloat()
        latestReport != null -> maxOf(latestReport.quantScoreLong, latestReport.quantScoreShort).toFloat()
        else -> 0f
    }

    val updatedText = latestReport?.let {
        val sdf = SimpleDateFormat("HH:mm", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        "Updated:\n${sdf.format(Date(it.feedTimestampUtcMs))} UTC"
    } ?: "Updated:\nJust Now"

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Header matching "Portfolio\nRisk Score" + "Updated:\nJust Now"
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = "Quant &\nPerformance",
                        style = MaterialTheme.typography.displayMedium.copy(
                            color = InkWhite,
                            lineHeight = 36.sp
                        )
                    )
                    Text(
                        text = updatedText,
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted
                    )
                }
            }

            // Segmented horizontal tick-bar gauge matching screenshot
            item {
                SegmentedTickGauge(
                    percent = headlineGaugePct,
                    leftLabel = if (stats.closedCount > 0) "Win Rate ${stats.winRatePct.toInt()}%" else "Score ${headlineGaugePct.toInt()}/100",
                    rightLabel = "${stats.totalPredictions} Salvate"
                )
            }

            item {
                HorizontalDivider(color = ObsidianHairline)
            }

            // Gauge Section 1: Win Rate & TP1 (matching "High Risk Assets 24%" with Sage gauge)
            item {
                GaugeSectionRow(
                    dotColor = SageDock,
                    title = "Win Rate & TP1 Raggiunti",
                    subtitle = if (stats.closedCount > 0) {
                        "${stats.closedCount} concluse · TP1 ${formatPct(stats.tp1HitPct)}"
                    } else {
                        "Nessuna previsione chiusa (TP1 prima dello SL)"
                    },
                    percentValue = stats.winRatePct.toFloat(),
                    arcColor = SageDock
                )
            }

            item {
                HorizontalDivider(color = ObsidianHairline)
            }

            // Gauge Section 2: TP2 & TP3 Progression (matching "Medium Risk Assets 14%" with AcidLime gauge)
            item {
                GaugeSectionRow(
                    dotColor = AcidLime,
                    title = "Target TP2 & TP3 Estesi",
                    subtitle = "TP2 ${formatPct(stats.tp2HitPct)} · TP3 ${formatPct(stats.tp3HitPct)}",
                    percentValue = stats.tp2HitPct.toFloat(),
                    arcColor = AcidLime
                )
            }

            item {
                HorizontalDivider(color = ObsidianHairline)
            }

            // Gauge Section 3: Stop Loss / Risk Exposure (matching "Low Risk Assets 62%" with Red/Sage gauge)
            item {
                GaugeSectionRow(
                    dotColor = if (stats.slHitPct > 50.0) SignalRed else InkMuted,
                    title = "Stop Loss & Stato Tracking",
                    subtitle = "Aperte ${stats.openCount} · Ambigue ${stats.ambiguousCount} · SL ${formatPct(stats.slHitPct)}",
                    percentValue = stats.slHitPct.toFloat(),
                    arcColor = if (stats.slHitPct > 0.0) SignalRed else SageDock
                )
            }

            // Breakdown Cards (BTC/ETH/SOL, LONG/SHORT, 1m/5m)
            item {
                BreakdownSurface(title = "Risultati per Asset", items = stats.byAsset)
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        BreakdownSurface(title = "Direzione", items = stats.byDirection)
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        BreakdownSurface(title = "Timeframe", items = stats.byTimeframe)
                    }
                }
            }

            // Explicit Win Rate Definition & Non-Execution Disclaimer (PRD Sections 12 & 18)
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Metodologia & Trasparenza",
                            style = MaterialTheme.typography.titleMedium,
                            color = InkWhite
                        )
                        Text(
                            text = stats.winRateDefinition,
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkMuted
                        )
                        Text(
                            text = "Le statistiche derivano dal tracking virtuale su candele Kraken Derivatives e non rappresentano il rendimento di un conto reale (leva, size e slippage effettivi esclusi).",
                            style = MaterialTheme.typography.labelSmall,
                            color = SignalYellow
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GaugeSectionRow(
    dotColor: Color,
    title: String,
    subtitle: String,
    percentValue: Float,
    arcColor: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = InkWhite
                )
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = InkMuted
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${percentValue.toInt()}%",
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = 38.sp,
                    fontWeight = FontWeight.Normal,
                    color = InkWhite
                )
            )
        }

        SemiCircularGauge(
            percent = percentValue,
            activeColor = arcColor,
            sizeDp = 128.dp
        )
    }
}

@Composable
private fun BreakdownSurface(
    title: String,
    items: List<AssetBreakdown>
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = InkWhite)
            items.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${row.label} (${row.total})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkMuted
                    )
                    Text(
                        text = if (row.closed > 0) "${row.winRatePct.toInt()}% (${row.wins}/${row.closed})" else "N/D",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = if (row.closed > 0 && row.winRatePct >= 50.0) SignalGreen else InkWhite
                        )
                    )
                }
            }
        }
    }
}

private fun formatPct(v: Double): String = String.format(Locale.US, "%.1f%%", v)
