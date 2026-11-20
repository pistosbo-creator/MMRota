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
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mmrota.data.model.costPerKm
import com.mmrota.data.model.estimatedHourlyCost
import com.mmrota.ui.components.BackTopBar
import com.mmrota.ui.components.NumberField
import com.mmrota.ui.components.RowStat
import com.mmrota.ui.components.SectionCard
import com.mmrota.ui.theme.Brand
import com.mmrota.ui.viewmodel.MainViewModel

@Composable
fun VehicleCostsScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        BackTopBar("Custos do veículo", onNavigateBack, "Base do cálculo de lucro líquido")

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            SectionCard(
                title = "Combustível e manutenção",
                subtitle = "Custos que variam com a distância",
                icon = Icons.Default.LocalGasStation
            ) {
                NumberField("Preço do combustível", settings.fuelPricePerLiter, "R$/L") {
                    viewModel.updateSettings(settings.copy(fuelPricePerLiter = it))
                }
                NumberField("Consumo do veículo", settings.vehicleConsumptionKmPerLiter, "km/L") {
                    viewModel.updateSettings(settings.copy(vehicleConsumptionKmPerLiter = it.coerceAtLeast(1.0)))
                }
                NumberField("Manutenção", settings.maintenanceCostPerKm, "R$/km") {
                    viewModel.updateSettings(settings.copy(maintenanceCostPerKm = it))
                }
                NumberField("Depreciação", settings.depreciationCostPerKm, "R$/km") {
                    viewModel.updateSettings(settings.copy(depreciationCostPerKm = it))
                }
            }

            SectionCard(
                title = "Custos fixos mensais",
                subtitle = "Seguro, IPVA, aluguel e outros",
                icon = Icons.Default.Payments
            ) {
                NumberField("Seguro", settings.insuranceCostPerMonth, "R$/mês") {
                    viewModel.updateSettings(settings.copy(insuranceCostPerMonth = it))
                }
                NumberField("Outros custos fixos", settings.otherFixedCostsPerMonth, "R$/mês") {
                    viewModel.updateSettings(settings.copy(otherFixedCostsPerMonth = it))
                }
            }

            SectionCard(
                title = "Resultado",
                subtitle = "Aplicado a cada oferta",
                icon = Icons.Default.Calculate
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(14.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Custo por km", fontSize = 13.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(
                            String.format("R$ %.2f/km", settings.costPerKm),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = Brand.EmeraldDark
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Custo estimado por hora", fontSize = 13.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(
                            String.format("R$ %.2f/h", settings.estimatedHourlyCost),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = Brand.EmeraldDark
                        )
                    }
                }
                Text(
                    "Esses valores são descontados do ganho bruto para calcular o lucro líquido de cada oferta.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onNavigateBack, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Text("Salvar e voltar")
                }
            }
        }
    }
}
