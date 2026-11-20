package com.mmrota.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mmrota.ui.components.BackTopBar
import com.mmrota.ui.components.NumberField
import com.mmrota.ui.components.SectionCard
import com.mmrota.ui.components.ToggleRow
import com.mmrota.ui.theme.Brand
import com.mmrota.ui.viewmodel.MainViewModel

@Composable
fun FiltersScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var testResult by remember { mutableStateOf<String?>(null) }
    var testRejected by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        BackTopBar("Filtros de recusa", onNavigateBack, "Defina o que vale a pena para você")

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            SectionCard(
                title = "Limites mínimos",
                subtitle = "Ofertas abaixo destes valores são sinalizadas",
                icon = Icons.Default.Tune
            ) {
                NumberField("Ganho mínimo por km", settings.minEarningsPerKm, "R$/km") {
                    viewModel.updateSettings(settings.copy(minEarningsPerKm = it))
                }
                NumberField("Ganho mínimo por hora", settings.minEarningsPerHour, "R$/h") {
                    viewModel.updateSettings(settings.copy(minEarningsPerHour = it))
                }
                NumberField("Nota mínima do passageiro", settings.minPassengerRating, "★") {
                    viewModel.updateSettings(settings.copy(minPassengerRating = it.coerceIn(0.0, 5.0)))
                }
                NumberField("Lucro líquido mínimo", settings.minNetProfit, "R$") {
                    viewModel.updateSettings(settings.copy(minNetProfit = it))
                }
                NumberField("Distância máxima até o passageiro", settings.maxPickupDistanceKm, "km") {
                    viewModel.updateSettings(settings.copy(maxPickupDistanceKm = it))
                }
            }

            SectionCard(
                title = "Regras de recusa automática",
                subtitle = "Marque a oferta como recusada quando…",
                icon = Icons.Default.Block
            ) {
                ToggleRow("Recusa automática ligada", null, settings.autoRejectEnabled) {
                    viewModel.updateSettings(settings.copy(autoRejectEnabled = it))
                }
                ToggleRow("Ganho por km baixo", null, settings.autoRejectLowEarningsPerKm) {
                    viewModel.updateSettings(settings.copy(autoRejectLowEarningsPerKm = it))
                }
                ToggleRow("Ganho por hora baixo", null, settings.autoRejectLowEarningsPerHour) {
                    viewModel.updateSettings(settings.copy(autoRejectLowEarningsPerHour = it))
                }
                ToggleRow("Nota do passageiro baixa", null, settings.autoRejectLowPassengerRating) {
                    viewModel.updateSettings(settings.copy(autoRejectLowPassengerRating = it))
                }
                ToggleRow("Lucro líquido baixo", null, settings.autoRejectLowNetProfit) {
                    viewModel.updateSettings(settings.copy(autoRejectLowNetProfit = it))
                }
                ToggleRow("Busca longa", null, settings.autoRejectLongPickup) {
                    viewModel.updateSettings(settings.copy(autoRejectLongPickup = it))
                }
            }

            SectionCard(
                title = "Testar filtros",
                subtitle = "Simula R$ 12,00 · 5 km · 10 min · nota 4,8",
                icon = Icons.Default.PlayArrow
            ) {
                Text(
                    "Usa os limites acima para mostrar se essa oferta seria aceita ou sinalizada.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = {
                        val (ride, reject, reason) = viewModel.testFilters(5.0, 10, 12.0, 4.8)
                        testRejected = reject
                        testResult = if (reject) {
                            "Sinalizaria: $reason\n(R$ ${"%.2f".format(ride.earningsPerKm)}/km • R$ ${"%.2f".format(ride.earningsPerHour)}/h)"
                        } else {
                            "Boa oferta: R$ ${"%.2f".format(ride.earningsPerKm)}/km • R$ ${"%.2f".format(ride.earningsPerHour)}/h • líquido R$ ${"%.2f".format(ride.netProfit)}"
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Testar agora") }

                testResult?.let { result ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(
                                (if (testRejected) Brand.Coral else Brand.High).copy(alpha = 0.12f),
                                RoundedCornerShape(12.dp)
                            )
                            .padding(12.dp)
                    ) {
                        Text(
                            result,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (testRejected) Brand.Coral else Brand.High
                        )
                    }
                }
            }

            Row(Modifier.fillMaxWidth().padding(16.dp)) {
                Button(onClick = onNavigateBack, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Text("Salvar e voltar")
                }
            }
        }
    }
}
