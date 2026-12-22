package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.ChartPoint
import com.example.domain.model.TrafficLight
import com.example.ui.MainTab
import kotlin.math.abs
import com.example.ui.theme.AcidLime
import com.example.ui.theme.AcidLimeGlow
import com.example.ui.theme.InkDark
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkWhite
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.SageDock
import com.example.ui.theme.SageDockTrack
import com.example.ui.theme.SignalGreen
import com.example.ui.theme.SignalRed
import com.example.ui.theme.SignalYellow

@Composable
fun QScalpTopBar(
    displayName: String,
    isSaved: Boolean,
    hasOpenTracking: Boolean,
    onAvatarClick: () -> Unit,
    onSaveClick: () -> Unit,
    onRefreshClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val initials = displayName.trim()
        .split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercaseChar().toString() }
        .ifBlank { "QS" }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(42.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(listOf(ObsidianSurfaceElevated, ObsidianSurface))
                )
                .border(1.dp, ObsidianBorder, CircleShape)
                .clickable(onClick = onAvatarClick)
                .testTag("top_avatar_button"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initials,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = AcidLime
                )
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = onSaveClick,
                shape = RoundedCornerShape(14.dp),
                color = ObsidianSurface,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.testTag("top_save_button")
            ) {
                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = "Salva analisi",
                        tint = if (isSaved) AcidLime else InkWhite,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Surface(
                onClick = onRefreshClick,
                shape = RoundedCornerShape(14.dp),
                color = ObsidianSurface,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.testTag("top_refresh_button")
            ) {
                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Aggiorna dati e tracking",
                        tint = InkWhite,
                        modifier = Modifier.size(20.dp)
                    )
                    if (hasOpenTracking) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(AcidLime)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FloatingPillDock(
    currentTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        // Subtle ambient lime glow underneath dock matching screenshot
        Box(
            modifier = Modifier
                .width(260.dp)
                .height(68.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(AcidLimeGlow, Color.Transparent)
                    )
                )
        )

        Surface(
            shape = RoundedCornerShape(32.dp),
            color = SageDock.copy(alpha = 0.92f),
            shadowElevation = 12.dp,
            modifier = Modifier.height(60.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val items = listOf(
                    MainTab.HISTORY to Icons.Outlined.History,
                    MainTab.ANALYSIS to Icons.AutoMirrored.Outlined.ShowChart,
                    MainTab.PERFORMANCE to Icons.Outlined.Analytics,
                    MainTab.SETTINGS to Icons.Outlined.Tune
                )
                items.forEach { (tab, icon) ->
                    val selected = tab == currentTab
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(if (selected) AcidLime else Color.Transparent)
                            .clickable { onSelectTab(tab) }
                            .testTag("nav_tab_${tab.route}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = tab.label,
                            tint = if (selected) InkDark else Color(0xFF1F2421),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun QuantPriceChart(
    points: List<ChartPoint>,
    highlightBadgeText: String,
    accentColor: Color = AcidLime,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (points.size < 2) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "In attesa di serie candele Kraken...",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkMuted
                )
            }
            return
        }

        val lastPoint = points.last()
        // Floating pill above indicator matching "+$59,371.60" in center mockup
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 12.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .border(3.5.dp, accentColor, CircleShape)
                    .background(ObsidianBlack, CircleShape)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = highlightBadgeText,
                style = MaterialTheme.typography.titleMedium.copy(
                    color = InkWhite,
                    fontWeight = FontWeight.SemiBold
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
        ) {
            val w = size.width
            val h = size.height
            val count = points.size
            val maxVol = points.maxOf { it.volume }.coerceAtLeast(1.0)
            val minP = points.minOf { minOf(it.price, it.sgValue) }
            val maxP = points.maxOf { maxOf(it.price, it.sgValue) }
            val rangeP = (maxP - minP).coerceAtLeast(minP * 0.0005).coerceAtLeast(1e-6)

            // Draw crisp vertical background volume/histogram bars across full width
            val barSpacing = w / count.toFloat()
            val barWidth = (barSpacing * 0.42f).coerceAtLeast(2.dp.toPx())
            points.forEachIndexed { idx, pt ->
                val x = idx * barSpacing + barSpacing * 0.5f
                val volRatio = (pt.volume / maxVol).toFloat().coerceIn(0.08f, 1.0f)
                val barHeight = h * 0.88f * volRatio
                val barColor = if (idx == count - 1) accentColor.copy(alpha = 0.55f) else Color(0xFF232523)
                drawLine(
                    color = barColor,
                    start = Offset(x, h),
                    end = Offset(x, h - barHeight),
                    strokeWidth = barWidth,
                    cap = StrokeCap.Round
                )
            }

            // Build Savitzky-Golay smooth curve path
            val linePath = Path()
            val coords = points.mapIndexed { idx, pt ->
                val x = (idx.toFloat() / (count - 1).toFloat()) * (w - 16.dp.toPx()) + 8.dp.toPx()
                val normY = ((pt.sgValue - minP) / rangeP).toFloat().coerceIn(0f, 1f)
                val y = h - (normY * (h * 0.68f)) - h * 0.14f
                Offset(x, y)
            }
            coords.forEachIndexed { idx, pt ->
                if (idx == 0) linePath.moveTo(pt.x, pt.y)
                else {
                    val prev = coords[idx - 1]
                    val midX = (prev.x + pt.x) / 2f
                    linePath.cubicTo(midX, prev.y, midX, pt.y, pt.x, pt.y)
                }
            }

            // Subtle glow under line
            drawPath(
                path = linePath,
                color = accentColor.copy(alpha = 0.22f),
                style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
            )
            drawPath(
                path = linePath,
                color = accentColor,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            )

            // Active vertical lime marker near right end
            val activeCoord = coords.last()
            drawLine(
                color = accentColor.copy(alpha = 0.8f),
                start = Offset(activeCoord.x, 0f),
                end = Offset(activeCoord.x, h),
                strokeWidth = 1.5.dp.toPx()
            )
            drawCircle(
                color = accentColor,
                radius = 6.dp.toPx(),
                center = activeCoord
            )
            drawCircle(
                color = ObsidianBlack,
                radius = 2.8.dp.toPx(),
                center = activeCoord
            )
        }
    }
}

@Composable
fun MiniBentoSparkChart(
    seedValues: List<Double>,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val count = 18
        val bars = List(count) { i ->
            val t = i.toFloat() / (count - 1).toFloat()
            val v = seedValues.getOrElse(i % seedValues.size) { 0.5 }
            (0.25f + 0.65f * ((v.toFloat() + t * 0.4f) % 1f)).coerceIn(0.15f, 0.95f)
        }
        val spacing = w / count.toFloat()
        bars.forEachIndexed { idx, ratio ->
            val x = idx * spacing + spacing * 0.5f
            drawLine(
                color = Color(0xFF282B28),
                start = Offset(x, h),
                end = Offset(x, h * (1f - ratio)),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        val path = Path()
        val pts = bars.mapIndexed { idx, ratio ->
            val x = (idx.toFloat() / (count - 1).toFloat()) * w
            val y = h - (ratio * h * 0.72f) - h * 0.12f
            Offset(x, y)
        }
        pts.forEachIndexed { idx, pt ->
            if (idx == 0) path.moveTo(pt.x, pt.y)
            else {
                val prev = pts[idx - 1]
                val midX = (prev.x + pt.x) / 2f
                path.cubicTo(midX, prev.y, midX, pt.y, pt.x, pt.y)
            }
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

@Composable
fun SegmentedTickGauge(
    percent: Float,
    leftLabel: String,
    rightLabel: String,
    modifier: Modifier = Modifier
) {
    val clamped = percent.coerceIn(0f, 100f)
    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
        ) {
            val tickCount = 56
            val spacing = size.width / tickCount.toFloat()
            val activeTicks = ((clamped / 100f) * tickCount).toInt()
            for (i in 0 until tickCount) {
                val x = i * spacing + spacing * 0.5f
                val active = i < activeTicks
                drawLine(
                    color = if (active) AcidLime else Color(0xFF2B2E2B),
                    start = Offset(x, 2.dp.toPx()),
                    end = Offset(x, size.height - 2.dp.toPx()),
                    strokeWidth = (spacing * 0.58f).coerceAtLeast(2.dp.toPx()),
                    cap = StrokeCap.Butt
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = leftLabel, style = MaterialTheme.typography.labelMedium, color = InkMuted)
            Text(text = rightLabel, style = MaterialTheme.typography.labelMedium, color = InkMuted)
        }
    }
}

@Composable
fun SemiCircularGauge(
    percent: Float,
    activeColor: Color,
    sizeDp: Dp = 128.dp,
    modifier: Modifier = Modifier
) {
    val clamped = percent.coerceIn(0f, 100f)
    Canvas(
        modifier = modifier.size(width = sizeDp, height = sizeDp * 0.62f)
    ) {
        val stroke = 20.dp.toPx()
        val arcDiameter = size.width - stroke
        val topLeft = Offset(stroke / 2f, stroke / 2f)
        val arcSize = Size(arcDiameter, arcDiameter)

        drawArc(
            color = SageDockTrack,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Butt)
        )

        if (clamped > 0f) {
            drawArc(
                color = activeColor,
                startAngle = 180f,
                sweepAngle = 180f * (clamped / 100f),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Butt)
            )
        }
    }
}

@Composable
fun AssetBadge(
    symbol: String,
    size: Dp = 36.dp
) {
    val upper = symbol.trim().uppercase().ifBlank { "?" }
    val (bgColor, fgColor, label) = when (upper) {
        "BTC" -> Triple(Color(0xFFF7931A), InkWhite, "₿")
        "ETH" -> Triple(Color(0xFFE5E7EB), InkDark, "Ξ")
        "SOL" -> Triple(Color(0xFF1E2226), Color(0xFF34D399), "S")
        else -> {
            val palette = listOf(
                Color(0xFF2563EB) to InkWhite,
                Color(0xFF059669) to InkWhite,
                Color(0xFF7C3AED) to InkWhite,
                Color(0xFFD97706) to InkWhite,
                Color(0xFF0891B2) to InkWhite,
                Color(0xFFDB2777) to InkWhite,
                Color(0xFF1E293B) to AcidLime
            )
            val pair = palette[abs(upper.hashCode()) % palette.size]
            val shortLabel = upper.take(4)
            Triple(pair.first, pair.second, shortLabel)
        }
    }
    val fontScale = when {
        label.length >= 4 -> 0.27f
        label.length == 3 -> 0.32f
        label.length == 2 -> 0.38f
        else -> 0.45f
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = (size.value * fontScale).sp,
            fontWeight = FontWeight.Bold,
            color = fgColor,
            maxLines = 1
        )
    }
}

@Composable
fun TrafficLightPill(
    trafficLight: TrafficLight,
    label: String,
    modifier: Modifier = Modifier
) {
    val dotColor = when (trafficLight) {
        TrafficLight.GREEN -> SignalGreen
        TrafficLight.YELLOW -> SignalYellow
        TrafficLight.RED -> SignalRed
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = ObsidianSurfaceElevated,
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    color = InkWhite,
                    fontWeight = FontWeight.SemiBold
                )
            )
        }
    }
}
