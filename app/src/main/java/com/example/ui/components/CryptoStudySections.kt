package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.ai.AiRiskSuggestion
import com.example.domain.model.AnalysisReport
import com.example.domain.model.ContractSpec
import com.example.domain.model.DataStatus
import com.example.domain.model.IndicatorMetric
import com.example.domain.model.MarketStudySnapshot
import com.example.domain.model.OrderBookLevel
import com.example.domain.model.QuantModelParams
import com.example.domain.quant.QuantIndicatorEngine
import com.example.ui.UiState
import com.example.ui.theme.AcidLime
import com.example.ui.theme.InkDark
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkWhite
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianHairline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.SignalGreen
import com.example.ui.theme.SignalRed
import com.example.ui.theme.SignalYellow
import java.util.Locale

@Composable
fun FavoritesWatchlistSection(
    favoriteTickers: List<String>,
    availableMarkets: List<ContractSpec>,
    selectedTicker: String,
    onSelectTicker: (String) -> Unit,
    onManageClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val marketMap = availableMarkets.associateBy { it.ticker.uppercase() }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = AcidLime,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "I tuoi Preferiti (${favoriteTickers.size})",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = InkWhite
                )
            }

            Surface(
                onClick = onManageClick,
                shape = RoundedCornerShape(10.dp),
                color = ObsidianSurface,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.testTag("manage_favorites_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = "Gestisci preferiti",
                        tint = AcidLime,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Gestisci",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = AcidLime,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                }
            }
        }

        if (favoriteTickers.isEmpty()) {
            Surface(
                onClick = onManageClick,
                shape = RoundedCornerShape(16.dp),
                color = ObsidianSurface,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.StarOutline,
                        contentDescription = null,
                        tint = InkMuted,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Nessuna crypto nei preferiti. Tocca Gestisci o la stella su qualsiasi mercato per seguirlo in Home.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkMuted
                    )
                }
            }
        } else {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(end = 4.dp)
            ) {
                items(favoriteTickers, key = { it }) { ticker ->
                    val spec = marketMap[ticker.uppercase()]
                    val isSelected = ticker.equals(selectedTicker, ignoreCase = true)
                    FavoriteMarketCard(
                        ticker = ticker,
                        spec = spec,
                        isSelected = isSelected,
                        onClick = { onSelectTicker(ticker) }
                    )
                }
            }
        }
    }
}

@Composable
private fun FavoriteMarketCard(
    ticker: String,
    spec: ContractSpec?,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (isSelected) ObsidianSurfaceElevated else ObsidianSurface,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) AcidLime else ObsidianBorder
        ),
        modifier = Modifier
            .width(142.dp)
            .testTag("favorite_card_$ticker")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                    AssetBadge(symbol = ticker, size = 28.dp)
                    Column {
                        Text(
                            text = ticker,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = if (isSelected) AcidLime else InkWhite
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = spec?.contractId?.removePrefix("PF_")?.removePrefix("PI_") ?: "PERP",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = InkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = spec?.lastPrice?.let { QuantIndicatorEngine.formatPrice(it) } ?: "N/D",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = InkWhite
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val ch = spec?.change24hPct
                Text(
                    text = ch?.let { String.format(Locale.US, "%+.2f%% (24h)", it) } ?: "Var. 24h N/D",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        color = when {
                            ch == null -> InkMuted
                            ch >= 0 -> SignalGreen
                            else -> SignalRed
                        }
                    ),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun MarketMicrostructureCard(
    report: AnalysisReport,
    modifier: Modifier = Modifier
) {
    val snap = report.marketSnapshot ?: return
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("market_microstructure_card")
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Scheda Mercato & Contratto",
                        style = MaterialTheme.typography.titleMedium,
                        color = InkWhite
                    )
                    Text(
                        text = "${report.contractId} · ${snap.displayName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                DataStatusChip(status = snap.tickerStatus)
            }

            HorizontalDivider(color = ObsidianHairline)

            StudyGridRow(
                leftLabel = "Bid",
                leftValue = snap.bid?.let { QuantIndicatorEngine.formatPrice(it) } ?: "N/D",
                leftAccent = SignalGreen,
                rightLabel = "Ask",
                rightValue = snap.ask?.let { QuantIndicatorEngine.formatPrice(it) } ?: "N/D",
                rightAccent = SignalRed
            )
            StudyGridRow(
                leftLabel = "Spread Bid/Ask",
                leftValue = snap.spreadPct?.let { String.format(Locale.US, "%.4f%%", it) } ?: "N/D",
                leftAccent = InkWhite,
                rightLabel = "Var. 24h",
                rightValue = report.change24hPct?.let { String.format(Locale.US, "%+.2f%%", it) } ?: "N/D",
                rightAccent = when {
                    report.change24hPct == null -> InkMuted
                    report.change24hPct >= 0 -> SignalGreen
                    else -> SignalRed
                }
            )
            StudyGridRow(
                leftLabel = "Mark Price",
                leftValue = snap.markPrice?.let { QuantIndicatorEngine.formatPrice(it) } ?: "N/D",
                leftAccent = InkWhite,
                rightLabel = "Index Price",
                rightValue = snap.indexPrice?.let { QuantIndicatorEngine.formatPrice(it) } ?: "N/D",
                rightAccent = InkWhite
            )
            StudyGridRow(
                leftLabel = "Funding Rate",
                leftValue = snap.fundingRate?.let { String.format(Locale.US, "%+.5f%%", it * 100.0) } ?: "N/D",
                leftAccent = when {
                    snap.fundingRate == null -> InkMuted
                    snap.fundingRate > 0 -> SignalGreen
                    snap.fundingRate < 0 -> SignalRed
                    else -> InkWhite
                },
                rightLabel = "Open Interest",
                rightValue = QuantIndicatorEngine.formatCompact(snap.openInterest),
                rightAccent = AcidLime
            )
            StudyGridRow(
                leftLabel = "Volume 24h",
                leftValue = QuantIndicatorEngine.formatCompact(snap.vol24h),
                leftAccent = InkWhite,
                rightLabel = "Valuta Quote",
                rightValue = snap.quoteCurrency,
                rightAccent = InkWhite
            )
            StudyGridRow(
                leftLabel = "Tick Size",
                leftValue = formatRawNumber(snap.tickSize),
                leftAccent = InkMuted,
                rightLabel = "Contract Size",
                rightValue = formatRawNumber(snap.contractSize),
                rightAccent = InkMuted
            )

            HorizontalDivider(color = ObsidianHairline)

            StudyGridRow(
                leftLabel = "Candele Analizzate",
                leftValue = "1m: ${snap.candles1mCount} · 5m: ${snap.candles5mCount}",
                leftAccent = InkWhite,
                rightLabel = "Trade Recenti",
                rightValue = if (snap.tradesCount > 0) {
                    "${snap.tradesCount} (B:${snap.buyTradesCount}/S:${snap.sellTradesCount})"
                } else "N/D",
                rightAccent = if (snap.tradesCount > 0) AcidLime else InkMuted
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Feed OHLCV:", style = MaterialTheme.typography.labelSmall, color = InkMuted)
                Text("1m ${snap.candles1mStatus.name}", style = MaterialTheme.typography.labelSmall, color = statusColor(snap.candles1mStatus))
                Text("· 5m ${snap.candles5mStatus.name}", style = MaterialTheme.typography.labelSmall, color = statusColor(snap.candles5mStatus))
                Text("· Trade ${snap.tradesStatus.name}", style = MaterialTheme.typography.labelSmall, color = statusColor(snap.tradesStatus))
            }
        }
    }
}

@Composable
fun OrderBookDepthCard(
    snapshot: MarketStudySnapshot,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("order_book_depth_card")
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Order Book L2 & Profondità",
                        style = MaterialTheme.typography.titleMedium,
                        color = InkWhite
                    )
                    Text(
                        text = "OBI ${snapshot.obi?.let { String.format(Locale.US, "%+.2f", it) } ?: "N/D"} · Bid ${QuantIndicatorEngine.formatCompact(snapshot.totalBidDepth)} / Ask ${QuantIndicatorEngine.formatCompact(snapshot.totalAskDepth)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted
                    )
                }
                DataStatusChip(status = snapshot.orderBookStatus)
            }

            if (snapshot.topBids.isEmpty() && snapshot.topAsks.isEmpty()) {
                Text(
                    text = "Book L2 non disponibile al momento su Kraken Derivatives.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkMuted
                )
            } else {
                val maxSize = (snapshot.topBids + snapshot.topAsks).maxOfOrNull { it.size }?.coerceAtLeast(1e-6) ?: 1.0
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("BID (Acquisto)", style = MaterialTheme.typography.labelSmall, color = SignalGreen)
                        snapshot.topBids.forEach { lvl ->
                            OrderBookBarRow(level = lvl, maxSize = maxSize, isBid = true)
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("ASK (Vendita)", style = MaterialTheme.typography.labelSmall, color = SignalRed)
                        snapshot.topAsks.forEach { lvl ->
                            OrderBookBarRow(level = lvl, maxSize = maxSize, isBid = false)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OrderBookBarRow(
    level: OrderBookLevel,
    maxSize: Double,
    isBid: Boolean
) {
    val ratio = (level.size / maxSize).toFloat().coerceIn(0.05f, 1f)
    val tint = if (isBid) SignalGreen else SignalRed
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(ObsidianBlack)
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(ratio)
                .align(if (isBid) Alignment.CenterEnd else Alignment.CenterStart)
                .background(tint.copy(alpha = 0.22f))
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center)
                .padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = QuantIndicatorEngine.formatPrice(level.price),
                style = MaterialTheme.typography.labelSmall.copy(
                    color = tint,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                maxLines = 1
            )
            Text(
                text = QuantIndicatorEngine.formatCompact(level.size),
                style = MaterialTheme.typography.labelSmall.copy(
                    color = InkWhite,
                    fontSize = 10.sp
                ),
                maxLines = 1
            )
        }
    }
}

@Composable
fun FactorsAndRisksCard(
    report: AnalysisReport,
    modifier: Modifier = Modifier
) {
    val hasContent = report.reasonsFor.isNotEmpty() || report.reasonsAgainst.isNotEmpty() || report.risks.isNotEmpty()
    if (!hasContent) return

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("factors_and_risks_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Analisi Fattori, Controindicazioni & Rischi",
                style = MaterialTheme.typography.titleMedium,
                color = InkWhite
            )
            report.reasonsFor.forEach { reason ->
                FactorBulletRow(text = reason, accent = SignalGreen)
            }
            report.reasonsAgainst.forEach { reason ->
                FactorBulletRow(text = reason, accent = SignalYellow)
            }
            report.risks.forEach { risk ->
                FactorBulletRow(text = "Rischio: $risk", accent = SignalRed)
            }
        }
    }
}

@Composable
private fun FactorBulletRow(text: String, accent: Color) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(6.dp)
                .clip(CircleShape)
                .background(accent)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = accent
        )
    }
}

@Composable
fun IndicatorsBreakdownCard(
    metrics: List<IndicatorMetric>,
    modifier: Modifier = Modifier
) {
    if (metrics.isEmpty()) return

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("indicators_breakdown_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Indicatori Quantitativi (${metrics.size})",
                style = MaterialTheme.typography.titleMedium,
                color = InkWhite
            )
            Text(
                text = "Trasparenza completa: fonte, timeframe, parametri e versione formula.",
                style = MaterialTheme.typography.labelSmall,
                color = InkMuted
            )
            metrics.forEachIndexed { index, m ->
                if (index > 0) HorizontalDivider(color = ObsidianHairline)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = m.name,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = InkWhite,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        DataStatusChip(status = if (m.isProxy) DataStatus.PROXY else m.status)
                    }
                    Text(
                        text = m.valueDisplay,
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = AcidLime,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Text(
                        text = "${m.source} · TF ${m.timeframe} · ${m.parameters} · ${m.formulaVersion}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = InkMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun StudyGridRow(
    leftLabel: String,
    leftValue: String,
    leftAccent: Color,
    rightLabel: String,
    rightValue: String,
    rightAccent: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(leftLabel, style = MaterialTheme.typography.labelSmall, color = InkMuted)
            Text(
                text = leftValue,
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = leftAccent,
                    fontWeight = FontWeight.SemiBold
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(rightLabel, style = MaterialTheme.typography.labelSmall, color = InkMuted)
            Text(
                text = rightValue,
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = rightAccent,
                    fontWeight = FontWeight.SemiBold
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DataStatusChip(status: DataStatus) {
    val color = statusColor(status)
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.14f)
    ) {
        Text(
            text = status.name,
            style = MaterialTheme.typography.labelSmall.copy(
                color = color,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp
            ),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

private fun statusColor(status: DataStatus): Color = when (status) {
    DataStatus.VALID -> SignalGreen
    DataStatus.PROXY -> SignalYellow
    DataStatus.STALE, DataStatus.INVALID -> SignalRed
    DataStatus.MISSING -> InkMuted
}

private fun formatRawNumber(v: Double): String = when {
    v >= 1.0 -> String.format(Locale.US, "%.2f", v)
    v >= 0.001 -> String.format(Locale.US, "%.4f", v)
    v >= 0.00001 -> String.format(Locale.US, "%.6f", v)
    else -> String.format(Locale.US, "%.8f", v)
}

@Composable
fun AiRiskAdvisorCard(
    currentParams: QuantModelParams,
    aiState: UiState<AiRiskSuggestion>,
    hasReport: Boolean,
    onRequestAi: () -> Unit,
    onApply: (AiRiskSuggestion) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isSuggestionReady = aiState is UiState.Success
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = ObsidianSurface,
        border = BorderStroke(
            width = if (isSuggestionReady) 1.5.dp else 1.dp,
            color = if (isSuggestionReady) AcidLime.copy(alpha = 0.7f) else ObsidianBorder
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("ai_risk_advisor_card")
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = AcidLime,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Parametri SL / TP con AI",
                            style = MaterialTheme.typography.titleMedium,
                            color = InkWhite
                        )
                        Text(
                            text = "Calibrazione ATR assistita · controllo sempre tuo",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkMuted
                        )
                    }
                }
            }

            // Current user multipliers summary
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ParamMiniChip("kSL", currentParams.kSl, Modifier.weight(1f), InkWhite)
                ParamMiniChip("kTP1", currentParams.kTp1, Modifier.weight(1f), SignalGreen)
                ParamMiniChip("kTP2", currentParams.kTp2, Modifier.weight(1f), SignalGreen)
                ParamMiniChip("kTP3", currentParams.kTp3, Modifier.weight(1f), AcidLime)
            }

            when (aiState) {
                is UiState.Idle -> {
                    Button(
                        onClick = onRequestAi,
                        enabled = hasReport,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ObsidianSurfaceElevated,
                            contentColor = AcidLime
                        ),
                        border = BorderStroke(1.dp, AcidLime.copy(alpha = if (hasReport) 0.6f else 0.2f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("ai_optimize_risk_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Ottimizza SL/TP con AI",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
                is UiState.Loading -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            color = AcidLime,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Analisi volatilità, spread e order book...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkMuted
                        )
                    }
                }
                is UiState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianSurfaceElevated,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = aiState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = SignalRed,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    Button(
                        onClick = onRequestAi,
                        enabled = hasReport,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ObsidianSurfaceElevated,
                            contentColor = AcidLime
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("ai_optimize_risk_button")
                    ) {
                        Text("Riprova ottimizzazione AI", fontWeight = FontWeight.Bold)
                    }
                }
                is UiState.Success -> {
                    val suggestion = aiState.data
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ObsidianSurfaceElevated,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Proposta AI (${suggestion.marketRegime})",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        color = AcidLime,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ParamCompareCell("kSL", currentParams.kSl, suggestion.kSl, Modifier.weight(1f))
                                ParamCompareCell("kTP1", currentParams.kTp1, suggestion.kTp1, Modifier.weight(1f))
                                ParamCompareCell("kTP2", currentParams.kTp2, suggestion.kTp2, Modifier.weight(1f))
                                ParamCompareCell("kTP3", currentParams.kTp3, suggestion.kTp3, Modifier.weight(1f))
                            }
                            Text(
                                text = suggestion.rationaleIt,
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkWhite
                            )
                            Text(
                                text = suggestion.confidenceNote,
                                style = MaterialTheme.typography.labelSmall,
                                color = InkMuted
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, ObsidianBorder),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("ai_dismiss_risk_button")
                        ) {
                            Text("Ignora", color = InkMuted, fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            onClick = { onApply(suggestion) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AcidLime,
                                contentColor = InkDark
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("ai_apply_risk_button")
                        ) {
                            Text(
                                text = "Applica ai miei parametri",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ParamMiniChip(
    label: String,
    value: Double,
    modifier: Modifier = Modifier,
    accent: Color
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = ObsidianBlack,
        border = BorderStroke(1.dp, ObsidianHairline),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = InkMuted)
            Text(
                text = String.format(Locale.US, "%.1f×", value),
                style = MaterialTheme.typography.labelSmall.copy(
                    color = accent,
                    fontWeight = FontWeight.Bold
                )
            )
        }
    }
}

@Composable
private fun ParamCompareCell(
    label: String,
    currentVal: Double,
    suggestedVal: Double,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = ObsidianBlack,
        border = BorderStroke(1.dp, AcidLime.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = InkMuted)
            Text(
                text = String.format(Locale.US, "%.1f×", suggestedVal),
                style = MaterialTheme.typography.labelMedium.copy(
                    color = AcidLime,
                    fontWeight = FontWeight.Bold
                )
            )
            Text(
                text = String.format(Locale.US, "da %.1f", currentVal),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = InkMuted
            )
        }
    }
}

@Composable
fun AutoLevelsEngineCard(
    report: AnalysisReport,
    modifier: Modifier = Modifier
) {
    val lvl = report.levels ?: return
    val dirLabel = if (lvl.projectionDirection.name == "SHORT") "SHORT" else "LONG"
    val badgeText = if (lvl.isBiasProjection) "STIMA AUTO · BIAS $dirLabel" else "AUTO ESECUTIVO · $dirLabel"
    val badgeColor = if (lvl.isBiasProjection) SignalYellow else AcidLime

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = ObsidianSurface,
        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("auto_levels_engine_card")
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Motore Automatico SL / TP",
                        style = MaterialTheme.typography.titleMedium,
                        color = InkWhite
                    )
                    Text(
                        text = "Struttura reale aggiornata in automatico ogni 30s",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = badgeColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = badgeColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        ),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            HorizontalDivider(color = ObsidianHairline)

            AutoAnchorRow("Stop Loss", QuantIndicatorEngine.formatPrice(lvl.stopLoss), lvl.slMethod, String.format(Locale.US, "-%.2f%%", lvl.slDistancePct), SignalRed)
            AutoAnchorRow("Take Profit 1", QuantIndicatorEngine.formatPrice(lvl.tp1), lvl.tp1Method, String.format(Locale.US, "+%.2f%% · R:R %.2f", lvl.tp1DistancePct, lvl.rrTp1), SignalGreen)
            AutoAnchorRow("Take Profit 2", QuantIndicatorEngine.formatPrice(lvl.tp2), lvl.tp2Method, String.format(Locale.US, "+%.2f%% · R:R %.2f", lvl.tp2DistancePct, lvl.rrTp2), SignalGreen)
            AutoAnchorRow("Take Profit 3", QuantIndicatorEngine.formatPrice(lvl.tp3), lvl.tp3Method, String.format(Locale.US, "+%.2f%% · R:R %.2f", lvl.tp3DistancePct, lvl.rrTp3), AcidLime)

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = ObsidianSurfaceElevated,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Parametri attivi: Swing High/Low (1m & HTF), Pivot Points (P/R1-R3/S1-S3), Volume Profile (POC/VAH/VAL), VWAP, Muri Order Book L2, Fibonacci (1.272/1.618/2.618), buffer ATR & Spread.",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted
                    )
                    Text(
                        text = "Invalidazione: ${lvl.invalidationCondition}",
                        style = MaterialTheme.typography.labelSmall,
                        color = SignalRed
                    )
                }
            }
        }
    }
}

@Composable
private fun AutoAnchorRow(
    title: String,
    price: String,
    method: String,
    meta: String,
    accent: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = InkWhite)
            Text(method, style = MaterialTheme.typography.labelSmall, color = InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(price, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold, color = InkWhite))
            Text(meta, style = MaterialTheme.typography.labelSmall, color = accent)
        }
    }
}


