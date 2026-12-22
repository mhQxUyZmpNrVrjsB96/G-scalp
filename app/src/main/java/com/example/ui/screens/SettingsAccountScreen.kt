package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import com.example.ai.AiRiskSuggestion
import com.example.auth.signOut
import com.example.data.firebase.NotificationScope
import com.example.data.firebase.UserProfile
import com.example.domain.model.ContractSpec
import com.example.domain.model.QuantModelParams
import com.example.notifications.SignalNotificationHelper
import com.example.ui.UiState
import com.example.ui.components.AiRiskAdvisorCard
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
import java.util.Locale

@Composable
fun SettingsAccountScreen(
    userEmail: String?,
    userDisplayName: String?,
    profileState: UiState<UserProfile?>,
    availableMarkets: List<ContractSpec> = emptyList(),
    autoRefreshEnabled: Boolean = true,
    notificationsEnabled: Boolean = true,
    notificationScope: NotificationScope = NotificationScope.FAVORITES,
    favoriteTickers: List<String> = emptyList(),
    fcmTokenRegistered: Boolean = false,
    hasAnalysisReport: Boolean = false,
    aiSuggestionState: UiState<AiRiskSuggestion> = UiState.Idle,
    onToggleAutoRefresh: (Boolean) -> Unit = {},
    onToggleNotifications: (Boolean) -> Unit = {},
    onSetNotificationScope: (NotificationScope) -> Unit = {},
    onRequestAiRiskParams: () -> Unit = {},
    onApplyAiRiskSuggestion: (AiRiskSuggestion) -> Unit = {},
    onDismissAiRiskSuggestion: () -> Unit = {},
    onSaveSettings: (
        preferredTimeframe: String,
        defaultAsset: String,
        autoSave: Boolean,
        kSl: Double,
        kTp1: Double,
        kTp2: Double,
        kTp3: Double
    ) -> Unit,
    onSignedOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onToggleNotifications(granted)
    }

    val profile = (profileState as? UiState.Success)?.data
    var preferredTf by remember { mutableStateOf("1m") }
    var defaultAsset by remember { mutableStateOf("BTC") }
    var autoSave by remember { mutableStateOf(false) }
    var kSl by remember { mutableDoubleStateOf(1.2) }
    var kTp1 by remember { mutableDoubleStateOf(1.8) }
    var kTp2 by remember { mutableDoubleStateOf(2.6) }
    var kTp3 by remember { mutableDoubleStateOf(3.5) }

    LaunchedEffect(profile) {
        if (profile != null) {
            preferredTf = profile.preferredTimeframe
            defaultAsset = profile.defaultAsset
            autoSave = profile.autoSave
            kSl = profile.kSl
            kTp1 = profile.kTp1
            kTp2 = profile.kTp2
            kTp3 = profile.kTp3
        }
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
                Text(
                    text = "Account &\nImpostazioni",
                    style = MaterialTheme.typography.displayMedium.copy(
                        color = InkWhite,
                        lineHeight = 36.sp
                    )
                )
            }

            // Account Card
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = userDisplayName?.takeIf { it.isNotBlank() } ?: "Account Google",
                            style = MaterialTheme.typography.titleMedium,
                            color = InkWhite
                        )
                        Text(
                            text = userEmail ?: "Sessione autenticata Firebase",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkMuted
                        )
                        OutlinedButton(
                            onClick = {
                                signOut(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    onSignOutComplete = onSignedOut
                                )
                            },
                            border = BorderStroke(1.dp, SignalRed.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("sign_out_button")
                        ) {
                            Text("Disconnetti Account", color = SignalRed, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // AI Risk Parameter Optimizer Card (keeps user in full control)
            item {
                AiRiskAdvisorCard(
                    currentParams = QuantModelParams(kSl = kSl, kTp1 = kTp1, kTp2 = kTp2, kTp3 = kTp3),
                    aiState = aiSuggestionState,
                    hasReport = hasAnalysisReport,
                    onRequestAi = onRequestAiRiskParams,
                    onApply = { suggestion ->
                        kSl = suggestion.kSl
                        kTp1 = suggestion.kTp1
                        kTp2 = suggestion.kTp2
                        kTp3 = suggestion.kTp3
                        onApplyAiRiskSuggestion(suggestion)
                    },
                    onDismiss = onDismissAiRiskSuggestion
                )
            }

            // Quantitative Parameters Card
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "Parametri Modello Q-SCALP",
                            style = MaterialTheme.typography.titleMedium,
                            color = InkWhite
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Aggiornamento automatico (30s)", style = MaterialTheme.typography.bodyLarge, color = InkWhite)
                                Text("Aggiorna analisi e prezzo live ogni 30 secondi mentre l'app è aperta", style = MaterialTheme.typography.bodyMedium, color = InkMuted)
                            }
                            Switch(
                                checked = autoRefreshEnabled,
                                onCheckedChange = onToggleAutoRefresh,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = InkDark,
                                    checkedTrackColor = AcidLime
                                ),
                                modifier = Modifier.testTag("settings_auto_refresh_switch")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Notifiche push in tempo reale", style = MaterialTheme.typography.bodyLarge, color = InkWhite)
                                Text("Avvisi per movimenti rapidi e segnali VERDI (LONG/SHORT)", style = MaterialTheme.typography.bodyMedium, color = InkMuted)
                            }
                            Switch(
                                checked = notificationsEnabled,
                                onCheckedChange = { enable ->
                                    if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        !SignalNotificationHelper.hasPermission(context)
                                    ) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        onToggleNotifications(enable)
                                    }
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = InkDark,
                                    checkedTrackColor = AcidLime
                                ),
                                modifier = Modifier.testTag("settings_notifications_switch")
                            )
                        }

                        // Scope selector: Solo preferite vs Tutte le crypto
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Quali crypto notificare",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (notificationsEnabled) InkWhite else InkMuted
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                NotificationScope.entries.forEach { scopeOption ->
                                    val selected = notificationScope == scopeOption
                                    val tag = if (scopeOption == NotificationScope.FAVORITES) {
                                        "notif_scope_favorites"
                                    } else {
                                        "notif_scope_all"
                                    }
                                    Surface(
                                        onClick = { onSetNotificationScope(scopeOption) },
                                        enabled = notificationsEnabled,
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (selected && notificationsEnabled) {
                                            AcidLime.copy(alpha = 0.16f)
                                        } else {
                                            ObsidianBlack
                                        },
                                        border = BorderStroke(
                                            width = if (selected && notificationsEnabled) 1.5.dp else 1.dp,
                                            color = if (selected && notificationsEnabled) AcidLime else ObsidianBorder
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag(tag)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = scopeOption.label,
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                    color = if (selected && notificationsEnabled) AcidLime else InkMuted
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                            Text(
                                text = if (notificationScope == NotificationScope.FAVORITES) {
                                    val preview = favoriteTickers.take(5).joinToString(", ").ifBlank { "nessuna selezionata" }
                                    val extra = if (favoriteTickers.size > 5) " +${favoriteTickers.size - 5}" else ""
                                    "Monitorate: $preview$extra"
                                } else {
                                    "Monitorate: tutte le crypto perpetual su Kraken Derivatives"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = InkMuted
                            )
                            Text(
                                text = if (fcmTokenRegistered) {
                                    "FCM dispositivo registrato · Pronto per push gratis ogni 5 min (GitHub Actions)."
                                } else {
                                    "Notifiche locali attive in app · Registrazione token FCM in attesa dei servizi Google Play."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (fcmTokenRegistered) SignalGreen else InkMuted
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Salvataggio automatico", style = MaterialTheme.typography.bodyLarge, color = InkWhite)
                                Text("Salva subito i segnali LONG/SHORT validi", style = MaterialTheme.typography.bodyMedium, color = InkMuted)
                            }
                            Switch(
                                checked = autoSave,
                                onCheckedChange = { autoSave = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = InkDark,
                                    checkedTrackColor = AcidLime
                                )
                            )
                        }

                        HorizontalDivider(color = ObsidianHairline)

                        MultiplierSlider(
                            label = "Stop Loss (kSL × ATR)",
                            value = kSl,
                            range = 0.6f..3.0f,
                            onChange = { kSl = it }
                        )
                        MultiplierSlider(
                            label = "Take Profit 1 (kTP1 × ATR)",
                            value = kTp1,
                            range = 1.0f..4.0f,
                            onChange = { kTp1 = it }
                        )
                        MultiplierSlider(
                            label = "Take Profit 2 (kTP2 × ATR)",
                            value = kTp2,
                            range = 1.5f..6.0f,
                            onChange = { kTp2 = it }
                        )
                        MultiplierSlider(
                            label = "Take Profit 3 (kTP3 × ATR)",
                            value = kTp3,
                            range = 2.0f..8.0f,
                            onChange = { kTp3 = it }
                        )

                        Button(
                            onClick = {
                                onSaveSettings(
                                    preferredTf,
                                    defaultAsset,
                                    autoSave,
                                    kSl,
                                    kTp1,
                                    kTp2,
                                    kTp3
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AcidLime, contentColor = InkDark),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("save_settings_button")
                        ) {
                            Text("Salva Parametri", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Kraken Derivatives Mapping & Safety Notice
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = ObsidianSurfaceElevated,
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Contratti Kraken Derivatives (Pubblici)",
                            style = MaterialTheme.typography.titleMedium,
                            color = InkWhite
                        )
                        Text(
                            text = if (availableMarkets.isNotEmpty()) {
                                "${availableMarkets.size} mercati perpetual attivi caricati dinamicamente"
                            } else {
                                "Supporto dinamico per tutti i perpetual Kraken Derivatives"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkMuted
                        )
                        availableMarkets.take(6).forEach { spec ->
                            Text(
                                text = "${spec.ticker} → ${spec.contractId} (${spec.displayName})",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkMuted
                            )
                        }
                        if (availableMarkets.size > 6) {
                            Text(
                                text = "+ altri ${availableMarkets.size - 6} contratti perpetual ricercabili nella schermata Analisi",
                                style = MaterialTheme.typography.labelSmall,
                                color = AcidLime
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Q-SCALP non invia ordini a Kraken, non richiede API key private e non gestisce fondi. Ogni analisi è esclusivamente a supporto decisionale.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AcidLime
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MultiplierSlider(
    label: String,
    value: Double,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Double) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = InkMuted)
            Text(
                text = String.format(Locale.US, "%.1f", value),
                style = MaterialTheme.typography.labelSmall.copy(color = AcidLime)
            )
        }
        Slider(
            value = value.toFloat().coerceIn(range.start, range.endInclusive),
            onValueChange = { raw ->
                val rounded = ((raw * 10f).toInt() / 10.0)
                onChange(rounded)
            },
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = AcidLime,
                activeTrackColor = AcidLime,
                inactiveTrackColor = ObsidianBorder
            )
        )
    }
}
