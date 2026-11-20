package com.mmrota.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mmrota.data.model.RideOffer
import com.mmrota.ui.components.BackTopBar
import com.mmrota.ui.components.PlatformBadge
import com.mmrota.ui.components.RowStat
import com.mmrota.ui.components.SectionCard
import com.mmrota.ui.theme.Brand
import com.mmrota.ui.theme.composeColor
import com.mmrota.ui.theme.levelGradient
import com.mmrota.ui.viewmodel.MainViewModel

@Composable
fun RideDetailScreen(
    viewModel: MainViewModel,
    rideId: String,
    onNavigateBack: () -> Unit
) {
    val rides by viewModel.rides.collectAsStateWithLifecycle()
    val ride = rides.find { it.id == rideId }

    Column(Modifier.fillMaxSize()) {
        BackTopBar("Detalhes da corrida", onNavigateBack)

        if (ride == null) {
            Text("Corrida não encontrada.", modifier = Modifier.padding(24.dp))
            return@Column
        }

        val color = ride.profitabilityLevel.composeColor()

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Card(
                Modifier.fillMaxWidth().padding(16.dp),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
            ) {
                Column(
                    Modifier
                        .background(Brush.linearGradient(levelGradient(ride.profitabilityLevel)))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PlatformBadge(ride.platform, size = 42)
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(
                                ride.platform.label,
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.85f),
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                ride.profitabilityLevel.label,
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.75f)
                            )
                        }
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color.White.copy(alpha = 0.18f))
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(statusLabel(ride), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                    Text(
                        ride.formattedEarnings,
                        fontSize = 42.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        DetailMetric("Líquido", ride.formattedNetProfit)
                        DetailMetric("Por km", ride.formattedEarningsPerKm)
                        DetailMetric("Por hora", ride.formattedEarningsPerHour)
                    }
                }
            }

            SectionCard("Rota e tempo", subtitle = "Dados lidos da oferta", icon = Icons.Default.Route) {
                RouteLine(
                    label = "Embarque",
                    value = if (ride.pickupLocation.isNotBlank()) ride.pickupLocation
                    else "%.1f km até o passageiro".format(ride.pickupDistanceKm)
                )
                RouteLine(label = "Viagem", value = ride.formattedDistance)
                RouteLine(label = "Destino", value = ride.dropoffLocation.ifBlank { "—" })
                RowStat("Duração estimada", ride.formattedDuration)
                RowStat("Nota do passageiro", ride.formattedPassengerRating, Brand.Star)
                RowStat("Surto", String.format("%.2fx", ride.surgeMultiplier))
            }

            SectionCard("Financeiro", subtitle = "Bruto, custos e lucro", icon = Icons.Default.AccountBalanceWallet) {
                RowStat("Ganho bruto", ride.formattedEarnings, color)
                RowStat("Custo operacional", String.format("- R$ %.2f", ride.operationalCosts), Brand.Coral)
                RowStat("Custo por km", String.format("R$ %.2f/km", ride.costPerKm))
                RowStat("Lucro líquido", ride.formattedNetProfit, color)
                val margin = if (ride.estimatedEarnings > 0) (ride.netProfit / ride.estimatedEarnings) * 100 else 0.0
                RowStat("Margem", String.format("%.1f%%", margin), color)
            }

            if (ride.rejectionReason != null) {
                SectionCard("Recusa", subtitle = "Motivo registrado", icon = Icons.Default.Timeline) {
                    Text(ride.rejectionReason, fontSize = 13.sp)
                }
            }

            if (!ride.isAccepted && !ride.isRejected) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { viewModel.onRideRejected(ride.id); onNavigateBack() },
                        modifier = Modifier.weight(1f).height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Brand.Coral)
                    ) { Text("Recusar", fontWeight = FontWeight.Bold) }
                    Button(
                        onClick = { viewModel.onRideAccepted(ride.id); onNavigateBack() },
                        modifier = Modifier.weight(1f).height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = color)
                    ) { Text("Aceitar", fontWeight = FontWeight.Bold) }
                }
            }

            if (ride.isAccepted) {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Corrida aceita", color = color, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun DetailMetric(label: String, value: String) {
    Column {
        Text(label, fontSize = 9.sp, color = Color.White.copy(alpha = 0.72f))
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
    }
}

@Composable
private fun RouteLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .width(9.dp)
                .height(9.dp)
                .clip(CircleShape)
                .background(Brand.Emerald)
        )
        Box(
            Modifier
                .padding(start = 6.dp)
                .width(1.dp)
                .height(18.dp)
                .background(MaterialTheme.colorScheme.outlineVariant)
        )
        Text(
            label,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp).width(68.dp)
        )
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
    }
}

private fun statusLabel(ride: RideOffer): String = when {
    ride.isAccepted -> "Aceita"
    ride.autoRejected -> "Auto-recusada"
    ride.isRejected -> "Recusada"
    else -> "Pendente"
}
