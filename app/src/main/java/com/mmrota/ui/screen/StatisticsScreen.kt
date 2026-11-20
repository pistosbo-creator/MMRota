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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mmrota.data.model.DailySummary
import com.mmrota.ui.components.BackTopBar
import com.mmrota.ui.components.RowStat
import com.mmrota.ui.components.SectionCard
import com.mmrota.ui.theme.Brand
import com.mmrota.ui.viewmodel.MainViewModel

@Composable
fun StatisticsScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit
) {
    val history by viewModel.dailyHistory.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        BackTopBar("Estatísticas", onNavigateBack, "Resumo dos últimos 30 dias")

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (history.isEmpty()) {
                EmptyStatistics()
            } else {
                val totalRides = history.sumOf { it.totalRides }
                val accepted = history.sumOf { it.acceptedRides }
                val rejected = history.sumOf { it.rejectedRides }
                val autoRejected = history.sumOf { it.autoRejectedRides }
                val gross = history.sumOf { it.totalGrossEarnings }
                val net = history.sumOf { it.totalNetProfit }
                val distance = history.sumOf { it.totalDistanceKm }
                val minutes = history.sumOf { it.totalDurationMinutes }

                Card(
                    Modifier.fillMaxWidth().padding(16.dp),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                    elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
                ) {
                    Column(
                        Modifier
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF0F766E), Color(0xFF0E7490))
                                )
                            )
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White.copy(alpha = 0.16f))
                                    .padding(8.dp)
                            ) {
                                Icon(Icons.Default.BarChart, contentDescription = null, tint = Color.White)
                            }
                            Column(Modifier.padding(start = 10.dp)) {
                                Text("Ganho bruto", fontSize = 11.sp, color = Color.White.copy(alpha = 0.8f))
                                Text(
                                    String.format("R$ %.2f", gross),
                                    fontSize = 32.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White
                                )
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            HeroMetric("Líquido", String.format("R$ %.2f", net))
                            HeroMetric(
                                "Margem",
                                String.format("%.1f%%", if (gross > 0) net / gross * 100 else 0.0)
                            )
                            HeroMetric("Corridas", "$accepted/$totalRides")
                            HeroMetric("Horas", String.format("%.1f h", minutes / 60.0))
                        }
                    }
                }

                SectionCard(
                    title = "Desempenho",
                    subtitle = "Médias e taxas do período",
                    icon = Icons.Default.BarChart
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                String.format("R$ %.2f", if (distance > 0) gross / distance else 0.0),
                                fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Brand.Emerald
                            )
                            Text("por km", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                String.format("R$ %.2f", if (minutes > 0) gross / minutes * 60 else 0.0),
                                fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Brand.Medium
                            )
                            Text("por hora", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                String.format("%.1f km", distance),
                                fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Brand.Amber
                            )
                            Text("rodados", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    RowStat("Dias com corridas", "${history.count { it.totalRides > 0 }}")
                    RowStat(
                        "Taxa de aceitação",
                        String.format("%.1f%%", if (totalRides > 0) accepted.toDouble() / totalRides * 100 else 0.0),
                        Brand.High
                    )
                    RowStat("Recusadas", rejected.toString(), Brand.Coral)
                    RowStat("Recusas automáticas", autoRejected.toString(), Brand.Medium)
                }

                SectionCard(
                    title = "Ganhos por dia",
                    subtitle = "Últimos 14 dias",
                    icon = Icons.Default.BarChart
                ) {
                    val max = history.maxOfOrNull { it.totalGrossEarnings }?.coerceAtLeast(1.0) ?: 1.0
                    history.take(14).reversed().forEach { day ->
                        DayBar(day = day, max = max)
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroMetric(label: String, value: String) {
    Column {
        Text(label, fontSize = 9.sp, color = Color.White.copy(alpha = 0.72f))
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
    }
}

@Composable
private fun DayBar(day: DailySummary, max: Double) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            day.formattedDate.take(5),
            fontSize = 10.sp,
            modifier = Modifier.width(40.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Box(
            Modifier
                .weight(1f)
                .height(16.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(5.dp))
        ) {
            val fraction = (day.totalGrossEarnings / max).coerceIn(0.0, 1.0).toFloat()
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .height(16.dp)
                    .background(
                        Brush.horizontalGradient(listOf(Brand.EmeraldDark, Brand.Emerald)),
                        RoundedCornerShape(5.dp)
                    )
            )
        }
        Text(
            String.format("R$ %.0f", day.totalGrossEarnings),
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.width(64.dp),
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun EmptyStatistics() {
    Column(
        Modifier.fillMaxWidth().padding(40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
                .padding(22.dp)
        ) {
            Icon(Icons.Default.BarChart, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
        Text("Sem histórico ainda", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text(
            "Simule ou registre corridas para ver suas estatísticas dos últimos 30 dias.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
