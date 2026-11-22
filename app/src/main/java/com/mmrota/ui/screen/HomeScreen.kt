package com.mmrota.ui.screen

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.LocalTaxi
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mmrota.data.model.DailySummary
import com.mmrota.data.model.RideOffer
import com.mmrota.service.OfferAccessibilityService
import com.mmrota.ui.components.ActionTile
import com.mmrota.ui.components.LiveDot
import com.mmrota.ui.components.PlatformBadge
import com.mmrota.ui.components.StatTile
import com.mmrota.ui.theme.Brand
import com.mmrota.ui.theme.composeColor
import com.mmrota.ui.theme.levelGradient
import com.mmrota.ui.viewmodel.MainViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Lê direto do Settings — é o único lugar que reflete o que o sistema realmente ligou. */
private fun isAccessibilityServiceOn(context: Context): Boolean {
    val expected = "${context.packageName}/${OfferAccessibilityService::class.java.name}"
    val enabled = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false
    val splitter = TextUtils.SimpleStringSplitter(':')
    splitter.setString(enabled)
    while (splitter.hasNext()) {
        if (splitter.next().equals(expected, ignoreCase = true)) return true
    }
    return false
}

private fun isNotificationListenerOn(context: Context): Boolean {
    val enabled = Settings.Secure.getString(
        context.contentResolver,
        "enabled_notification_listeners"
    ) ?: return false
    return enabled.contains(context.packageName)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: MainViewModel,
    onNavigateToRideDetail: (RideOffer) -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToStatistics: () -> Unit,
    onNavigateToVehicleCosts: () -> Unit,
    onNavigateToFilters: () -> Unit,
    onNavigateToExport: () -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val currentRide by viewModel.currentRide.collectAsStateWithLifecycle()
    val rides by viewModel.rides.collectAsStateWithLifecycle()
    val summary by viewModel.todaySummary.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var accessibilityActive by remember { mutableStateOf(isAccessibilityServiceOn(context)) }
    var notificationActive by remember { mutableStateOf(isNotificationListenerOn(context)) }
    var overlayGranted by remember { mutableStateOf(Settings.canDrawOverlays(context)) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                accessibilityActive = isAccessibilityServiceOn(context)
                notificationActive = isNotificationListenerOn(context)
                overlayGranted = Settings.canDrawOverlays(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val readerActive = accessibilityActive || notificationActive
    val allReady = readerActive && overlayGranted

    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            item {
                HomeHeader(
                    active = allReady,
                    onStatistics = onNavigateToStatistics,
                    onSettings = onNavigateToSettings
                )
            }

            item {
                if (!allReady) {
                    ReaderSetupCard(
                        accessibilityActive = accessibilityActive,
                        notificationActive = notificationActive,
                        overlayGranted = overlayGranted,
                        onOpenAccessibility = {
                            context.startActivity(
                                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        },
                        onOpenNotificationListener = {
                            context.startActivity(
                                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        },
                        onOpenOverlay = {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    android.net.Uri.parse("package:${context.packageName}")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    )
                }
            }

            item {
                currentRide?.let { ride ->
                    // O card daqui é informativo: quem aceita/recusa é o app
                    // da plataforma, e o MMRota só observa a decisão.
                    OfferHeroCard(
                        ride = ride,
                        onDetails = { onNavigateToRideDetail(ride) },
                        onDismiss = { viewModel.dismissCurrentRide() }
                    )
                }
            }

            item {
                TodayHeroCard(summary = summary, dayOfWeek = summary?.dayOfWeek.orEmpty())
            }

            item {
                QuickActions(
                    onStatistics = onNavigateToStatistics,
                    onFilters = onNavigateToFilters,
                    onCosts = onNavigateToVehicleCosts,
                    onExport = onNavigateToExport
                )
            }

            item {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Corridas de hoje",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            "${rides.size}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (rides.isEmpty()) {
                item { EmptyRides() }
            } else {
                items(rides, key = { it.id }) { ride ->
                    RideListItem(ride = ride, onClick = { onNavigateToRideDetail(ride) })
                }
            }

            val plainMessage = message?.takeIf { !it.startsWith("Diagnóstico do texto") }
            if (plainMessage != null) {
                item {
                    MessageBanner(text = plainMessage, onDismiss = { viewModel.clearMessage() })
                }
            }
        }
    }
}

// ──────────────────────────────────────────────────────────────
// Header / status
// ──────────────────────────────────────────────────────────────

@Composable
private fun HomeHeader(active: Boolean, onStatistics: () -> Unit, onSettings: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
            .background(Brush.linearGradient(Brand.HeaderGradient))
            .padding(start = 20.dp, end = 10.dp, top = 24.dp, bottom = 22.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "MMRota",
                        fontSize = 27.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                    Text(
                        "Seu copiloto de ganhos",
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
                IconButton(onClick = onStatistics) {
                    Icon(Icons.Default.BarChart, contentDescription = "Estatísticas", tint = Color.White)
                }
                IconButton(onClick = onSettings) {
                    Icon(Icons.Default.Settings, contentDescription = "Configurações", tint = Color.White)
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                LiveDot(color = if (active) Color.White else Brand.Amber)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (active) "Leitor ativo" else "Ajuste o leitor",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.16f))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        "Uber · 99 · inDrive · Bolt",
                        fontSize = 10.sp,
                        color = Color.White.copy(alpha = 0.92f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderSetupCard(
    accessibilityActive: Boolean,
    notificationActive: Boolean,
    overlayGranted: Boolean,
    onOpenAccessibility: () -> Unit,
    onOpenNotificationListener: () -> Unit,
    onOpenOverlay: () -> Unit
) {
    Card(
        Modifier.fillMaxWidth().padding(16.dp),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "Falta pouco para ler as ofertas",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
            Text(
                "O MMRota lê Uber, 99, inDrive, Bolt, Cabify e Máximo pela tela e pelas notificações. Ative os itens pendentes:",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
            )
            PermissionLine(
                ok = accessibilityActive,
                label = "Leitor de tela (Acessibilidade)",
                action = "Ativar",
                onAction = onOpenAccessibility,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            )
            PermissionLine(
                ok = notificationActive,
                label = "Acesso a notificações",
                action = "Ativar",
                onAction = onOpenNotificationListener,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            )
            PermissionLine(
                ok = overlayGranted,
                label = "Sobreposição flutuante",
                action = "Permitir",
                onAction = onOpenOverlay,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
    }
}

@Composable
private fun PermissionLine(
    ok: Boolean,
    label: String,
    action: String,
    onAction: () -> Unit,
    contentColor: Color
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (ok) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
            contentDescription = null,
            modifier = Modifier.size(17.dp),
            tint = if (ok) Brand.High else Brand.Low
        )
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 13.sp, color = contentColor, modifier = Modifier.weight(1f))
        if (!ok) {
            TextButton(onClick = onAction) {
                Text(action, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        } else {
            Text("Ativo", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Brand.High)
        }
    }
}

// ──────────────────────────────────────────────────────────────
// Oferta em destaque
// ──────────────────────────────────────────────────────────────

@Composable
private fun OfferHeroCard(
    ride: RideOffer,

    onDetails: () -> Unit,
    onDismiss: () -> Unit
) {
    val levelColor = ride.profitabilityLevel.composeColor()

    Card(
        onClick = onDetails,
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(defaultElevation = 10.dp)
    ) {
        Column(
            Modifier
                .background(Brush.linearGradient(levelGradient(ride.profitabilityLevel)))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlatformBadge(ride.platform, size = 38)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "NOVA OFERTA",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                    Text(
                        "${ride.platform.label} · ${ride.profitabilityLevel.label}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.18f))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        ride.profitabilityLevel.label,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Fechar oferta",
                        tint = Color.White.copy(alpha = 0.9f)
                    )
                }
            }

            Column {
                Text(
                    ride.formattedEarnings,
                    fontSize = 40.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
                Text(
                    "Líquido ${ride.formattedNetProfit} · nota ${ride.formattedPassengerRating}",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.85f)
                )
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WhiteChip("Por km", ride.formattedEarningsPerKm, Modifier.weight(1f))
                WhiteChip("Por hora", ride.formattedEarningsPerHour, Modifier.weight(1f))
                WhiteChip("Distância", ride.formattedDistance, Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WhiteChip("Duração", ride.formattedDuration, Modifier.weight(1f))
                WhiteChip("Embarque", "%.1f km".format(ride.pickupDistanceKm), Modifier.weight(1f))
                WhiteChip("Surto", "%.2fx".format(ride.surgeMultiplier), Modifier.weight(1f))
            }

            // Endereços quando a plataforma mostra (o motorista decide com isso).
            if (ride.pickupAddress.isNotBlank() || ride.dropoffAddress.isNotBlank()) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    if (ride.pickupAddress.isNotBlank()) {
                        Text(
                            "Embarque: ${ride.pickupAddress}",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.9f)
                        )
                    }
                    if (ride.dropoffAddress.isNotBlank()) {
                        Text(
                            "Destino: ${ride.dropoffAddress}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }
            }

            Text(
                "Responda no app da plataforma • o MMRota registra sua escolha",
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.75f)
            )
        }
    }
}

@Composable
private fun WhiteChip(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, fontSize = 9.sp, color = Color.White.copy(alpha = 0.75f), maxLines = 1)
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ──────────────────────────────────────────────────────────────
// Resumo do dia
// ──────────────────────────────────────────────────────────────

@Composable
fun TodayHeroCard(summary: DailySummary?, dayOfWeek: String) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
    ) {
        Column(
            Modifier
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF0F766E), Color(0xFF0891B2))
                    )
                )
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Resumo de hoje",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.9f)
                )
                Spacer(Modifier.weight(1f))
                if (dayOfWeek.isNotEmpty()) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.16f))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(dayOfWeek, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(
                        summary?.formattedGrossEarnings ?: "R$ 0,00",
                        fontSize = 34.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                    Text(
                        "Ganho bruto",
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.78f)
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        summary?.formattedNetProfit ?: "R$ 0,00",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text("Líquido", fontSize = 10.sp, color = Color.White.copy(alpha = 0.78f))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                HeroStat("Corridas", "${summary?.acceptedRides ?: 0}/${summary?.totalRides ?: 0}")
                HeroStat("Margem", summary?.let { "%.1f%%".format(it.profitMargin) } ?: "0,0%")
                HeroStat("Distância", summary?.formattedTotalDistance ?: "0,0 km")
                HeroStat("Tempo", summary?.formattedTotalDuration ?: "0min")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                HeroStat("Média/km", summary?.formattedAvgEarningsPerKm ?: "R$ 0,00/km")
                HeroStat("Média/h", summary?.formattedAvgEarningsPerHour ?: "R$ 0,00/h")
                HeroStat("Melhor", summary?.let { "R$ %.2f".format(it.bestRideEarnings) } ?: "R$ 0,00")
            }
            if ((summary?.totalRides ?: 0) == 0) {
                Text(
                    "Sem corridas hoje. Abra um app de corrida e aguarde uma oferta real.",
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.82f)
                )
            }
        }
    }
}

@Composable
private fun HeroStat(label: String, value: String) {
    Column {
        Text(label, fontSize = 9.sp, color = Color.White.copy(alpha = 0.7f), maxLines = 1)
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ──────────────────────────────────────────────────────────────
// Ações rápidas / lista
// ──────────────────────────────────────────────────────────────

@Composable
private fun QuickActions(
    onStatistics: () -> Unit,
    onFilters: () -> Unit,
    onCosts: () -> Unit,
    onExport: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionTile(
                Icons.Default.BarChart, "Estatísticas", "Últimos 30 dias", Brand.Medium,
                onStatistics, Modifier.weight(1f)
            )
            ActionTile(
                Icons.Default.Tune, "Filtros", "Recusa automática", Brand.Amber,
                onFilters, Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionTile(
                Icons.Default.DirectionsCar, "Custos", "Combustível e manutenção", Brand.Emerald,
                onCosts, Modifier.weight(1f)
            )
            ActionTile(
                Icons.Default.IosShare, "Exportar", "CSV e backup JSON", Brand.Coral,
                onExport, Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun EmptyRides() {
    Column(
        Modifier.fillMaxWidth().padding(36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.LocalTaxi,
                contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        }
        Text("Nenhuma corrida registrada hoje", fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text(
            "As ofertas lidas do Uber, 99 e outros apps aparecem aqui automaticamente.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

@Composable
private fun RideListItem(ride: RideOffer, onClick: () -> Unit) {
    val color = ride.profitabilityLevel.composeColor()
    val status = when {
        ride.isAccepted -> "Aceita"
        ride.autoRejected -> "Auto-recusada"
        ride.isRejected -> "Recusada"
        else -> "Pendente"
    }
    val statusColor = when {
        ride.isAccepted -> Brand.High
        ride.autoRejected -> Brand.Medium
        ride.isRejected -> Brand.Coral
        else -> Brand.Low
    }
    val time = remember(ride.timestamp) {
        SimpleDateFormat("HH:mm", Locale("pt", "BR")).format(Date(ride.timestamp))
    }

    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, color.copy(alpha = 0.22f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            PlatformBadge(ride.platform, size = 38)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(ride.formattedEarnings, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = color)
                Text(
                    "${ride.formattedDistance} • ${ride.formattedDuration} • ${ride.formattedPassengerRating}",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(statusColor.copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(status, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = statusColor)
                }
                Spacer(Modifier.height(2.dp))
                Text(ride.formattedNetProfit, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = color)
                Text(time, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
            }
        }
    }
}

@Composable
private fun MessageBanner(text: String, onDismiss: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Default.Notifications,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            TextButton(onClick = onDismiss) {
                Text("OK", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
