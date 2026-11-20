package com.mmrota.ui.screen

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mmrota.ui.components.BackTopBar
import com.mmrota.ui.components.SectionCard
import com.mmrota.ui.theme.Brand
import com.mmrota.ui.viewmodel.MainViewModel
import kotlinx.coroutines.launch

@Composable
fun ExportScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit
) {
    val rides by viewModel.rides.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var format by remember { mutableStateOf("csv") }
    var status by remember { mutableStateOf<String?>(null) }
    var exporting by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        BackTopBar("Exportar dados", onNavigateBack, "CSV para planilhas ou backup JSON")

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            SectionCard(
                title = "Formato",
                subtitle = "Escolha como compartilhar",
                icon = Icons.Default.FileDownload
            ) {
                FormatRow(
                    title = "CSV — planilhas",
                    subtitle = "Abre no Excel ou Google Sheets",
                    icon = Icons.Default.TableChart,
                    value = "csv",
                    selected = format
                ) { format = it }
                FormatRow(
                    title = "JSON — backup completo",
                    subtitle = "Configurações + corridas + resumos",
                    icon = Icons.Default.DataObject,
                    value = "json",
                    selected = format
                ) { format = it }
                Text(
                    "Arquivo gerado a partir de ${rides.size} corridas registradas hoje.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            SectionCard(
                title = "Exportar",
                subtitle = "O arquivo é enviado pela folha de compartilhamento",
                icon = Icons.Default.FileDownload
            ) {
                Button(
                    onClick = {
                        if (exporting) return@Button
                        exporting = true
                        status = "Gerando arquivo..."
                        scope.launch {
                            try {
                                val file = viewModel.exportData(context, format)
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    file
                                )
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = if (format == "json") "application/json" else "text/csv"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    putExtra(Intent.EXTRA_SUBJECT, "MMRota — exportação")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(
                                    Intent.createChooser(share, "Compartilhar exportação")
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                                status = "Arquivo gerado: ${file.name}"
                            } catch (e: Exception) {
                                status = "Falha ao exportar: ${e.message}"
                            } finally {
                                exporting = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    enabled = !exporting
                ) {
                    Text(if (exporting) "Gerando..." else "Exportar e compartilhar")
                }

                status?.let {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(Brand.Emerald.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        Text(it, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun FormatRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    value: String,
    selected: String,
    onSelect: (String) -> Unit
) {
    val isSelected = selected == value
    Row(
        Modifier
            .fillMaxWidth()
            .background(
                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                else MaterialTheme.colorScheme.surfaceContainer,
                RoundedCornerShape(12.dp)
            )
            .selectable(selected = isSelected, onClick = { onSelect(value) })
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.compose.material3.Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(end = 10.dp)
        )
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        RadioButton(selected = isSelected, onClick = { onSelect(value) })
    }
}
