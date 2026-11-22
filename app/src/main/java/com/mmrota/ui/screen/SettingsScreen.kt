package com.mmrota.ui.screen

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.provider.Settings
import android.text.TextUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mmrota.data.model.Platform
import com.mmrota.service.ScreenCaptureService
import com.mmrota.service.ScreenCaptureState
import com.mmrota.ui.components.BackTopBar
import com.mmrota.ui.components.PlatformBadge
import com.mmrota.ui.components.SectionCard
import com.mmrota.ui.components.ToggleRow
import com.mmrota.ui.theme.Brand
import com.mmrota.ui.viewmodel.MainViewModel

private fun isAccessibilityServiceEnabled(context: Context): Boolean {
    val expected = "${context.packageName}/${com.mmrota.service.OfferAccessibilityService::class.java.name}"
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

private fun isNotificationListenerEnabled(context: Context): Boolean {
    return try {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        enabled.contains(context.packageName)
    } catch (_: Exception) {
        false
    }
}

@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToVehicleCosts: () -> Unit,
    onNavigateToFilters: () -> Unit,
    onNavigateToExport: () -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var accessibilityActive by remember { mutableStateOf(isAccessibilityServiceEnabled(context)) }
    var notificationListenerActive by remember { mutableStateOf(isNotificationListenerEnabled(context)) }
    var overlayActive by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var showLogDialog by remember { mutableStateOf(false) }
    val captureActive by ScreenCaptureState.active.collectAsStateWithLifecycle()

    val captureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            ScreenCaptureService.start(context, result.resultCode, data)
        } else {
            Toast.makeText(context, "Captura de tela não autorizada", Toast.LENGTH_SHORT).show()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                accessibilityActive = isAccessibilityServiceEnabled(context)
                notificationListenerActive = isNotificationListenerEnabled(context)
                overlayActive = Settings.canDrawOverlays(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(Modifier.fillMaxSize()) {
        BackTopBar("Configurações", onNavigateBack, "Leitura, alertas e aparência")

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            SectionCard(
                title = "Permissões do sistema",
                subtitle = "Necessárias para ler ofertas e mostrar o overlay",
                icon = Icons.Default.Security
            ) {
                PermissionStatusRow(
                    label = "Leitor de tela (Acessibilidade)",
                    subtitle = if (accessibilityActive) "Lendo a tela dos apps de corrida" else "Sem acesso à tela dos apps",
                    active = accessibilityActive,
                    actionLabel = "Ativar",
                    onAction = {
                        context.startActivity(
                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                )
                PermissionStatusRow(
                    label = "Leitura de notificações",
                    subtitle = if (notificationListenerActive) "Ofertas push capturadas" else "Ofertas push não capturadas",
                    active = notificationListenerActive,
                    actionLabel = "Ativar",
                    onAction = {
                        context.startActivity(
                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                )
                PermissionStatusRow(
                    label = "Sobreposição flutuante",
                    subtitle = if (overlayActive) "Card sobre outros apps liberado" else "Card flutuante bloqueado",
                    active = overlayActive,
                    actionLabel = "Permitir",
                    onAction = {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                android.net.Uri.parse("package:${context.packageName}")
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                )
            }

            SectionCard(
                title = "Leitura por captura de tela",
                subtitle = "Reforço opcional para cartões desenhados em canvas",
                icon = Icons.Default.Sensors
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Captura de tela (MediaProjection)",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            if (captureActive) "Ativa — lendo a região do cartão ~1x/s"
                            else "Inativa — a acessibilidade continua sendo a leitura principal",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            if (captureActive) {
                                ScreenCaptureService.stop(context)
                            } else {
                                val manager = context.getSystemService(
                                    Context.MEDIA_PROJECTION_SERVICE
                                ) as MediaProjectionManager
                                captureLauncher.launch(manager.createScreenCaptureIntent())
                            }
                        }
                    ) {
                        Text(if (captureActive) "Parar" else "Ativar", fontSize = 12.sp)
                    }
                }
                Text(
                    "O Android pede autorização e mostra um aviso permanente. " +
                        "Use quando o cartão da plataforma não expõe texto para a acessibilidade. " +
                        "A leitura por captura consome mais bateria e pode ser encerrada pelo sistema.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            SectionCard(
                title = "Plataformas monitoradas",
                subtitle = "Pacotes reconhecidos pelo leitor",
                icon = Icons.Default.Sensors
            ) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    listOf(
                        Platform.UBER, Platform.NINETY_NINE, Platform.IN_DRIVER,
                        Platform.BOLT, Platform.CABIFY, Platform.MAXIMO
                    ).forEach { platform ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            PlatformBadge(platform, size = 36)
                            Text(
                                platform.label,
                                fontSize = 9.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }
                Text(
                    "A leitura combina a árvore de acessibilidade (mesmo com Waze/Maps em primeiro plano), notificações push e OCR de fallback.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            SectionCard(
                title = "Aparência",
                subtitle = "Tema do aplicativo",
                icon = Icons.Default.Palette
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.useSystemTheme,
                        onClick = {
                            viewModel.updateSettings(
                                settings.copy(useSystemTheme = true)
                            )
                        },
                        label = { Text("Sistema", fontSize = 12.sp) }
                    )
                    FilterChip(
                        selected = !settings.useSystemTheme && settings.useDarkTheme,
                        onClick = {
                            viewModel.updateSettings(
                                settings.copy(useSystemTheme = false, useDarkTheme = true)
                            )
                        },
                        label = { Text("Escuro", fontSize = 12.sp) }
                    )
                    FilterChip(
                        selected = !settings.useSystemTheme && !settings.useDarkTheme,
                        onClick = {
                            viewModel.updateSettings(
                                settings.copy(useSystemTheme = false, useDarkTheme = false)
                            )
                        },
                        label = { Text("Claro", fontSize = 12.sp) }
                    )
                }
            }

            SectionCard(
                title = "Cálculo e filtros",
                subtitle = "Custos do veículo e limites de recusa",
                icon = Icons.Default.Calculate
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onNavigateToVehicleCosts, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.DirectionsCar, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                        Text("Custos", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = onNavigateToFilters, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                        Text("Filtros", fontSize = 12.sp)
                    }
                }
                ToggleRow(
                    "Recusa automática",
                    "Marca ofertas abaixo dos limites (você decide se aceita ou não)",
                    settings.autoRejectEnabled
                ) { viewModel.updateSettings(settings.copy(autoRejectEnabled = it)) }
                Text(
                    "O MMRota não clica nem recusa na sua conta: ele apenas calcula e sinaliza. O aceite continua sendo seu.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            SectionCard(
                title = "Alertas",
                subtitle = "Como o app avisa sobre uma oferta",
                icon = Icons.Default.NotificationsActive
            ) {
                ToggleRow("Notificações", null, settings.notificationsEnabled) {
                    viewModel.updateSettings(settings.copy(notificationsEnabled = it))
                }
                ToggleRow("Notificar ofertas", null, settings.showRideNotification) {
                    viewModel.updateSettings(settings.copy(showRideNotification = it))
                }
                ToggleRow(
                    "Sobreposição flutuante",
                    "Mostra o resumo sobre Uber, 99, Waze e outros apps",
                    settings.overlayEnabled
                ) { viewModel.updateSettings(settings.copy(overlayEnabled = it)) }
                ToggleRow("Vibração", null, settings.vibrationEnabled) {
                    viewModel.updateSettings(settings.copy(vibrationEnabled = it))
                }
            }

            SectionCard(
                title = "Diagnóstico",
                subtitle = "Veja o que o leitor está capturando",
                icon = Icons.Default.BugReport
            ) {
                val last = com.mmrota.service.DiagLog.lastSnapshot
                Text(
                    if (last.isBlank()) "Nenhuma leitura registrada ainda. Abra o Uber/99 e aguarde uma oferta."
                    else "Última leitura:\n${last.take(180)}",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = FontFamily.Monospace
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showLogDialog = true },
                        modifier = Modifier.weight(1f),
                        enabled = last.isNotBlank()
                    ) { Text("Ver leitura", fontSize = 12.sp) }
                    OutlinedButton(
                        onClick = {
                            val log = com.mmrota.service.DiagLog.read()
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "MMRota • log do leitor")
                                putExtra(Intent.EXTRA_TEXT, log.ifBlank { "Sem log disponível." })
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(
                                Intent.createChooser(send, "Compartilhar log")
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Compartilhar", fontSize = 12.sp) }
                }
            }

            SectionCard(
                title = "Dados",
                subtitle = "Tudo fica no aparelho",
                icon = Icons.Default.Storage
            ) {
                OutlinedButton(onClick = onNavigateToExport, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.IosShare, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                    Text("Exportar corridas (CSV / JSON)")
                }
                Button(
                    onClick = { viewModel.clearHistory() },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Brand.Coral)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                    Text("Apagar histórico")
                }
            }

            Text(
                "MMRota 1.4.0 • Sem login • Seus dados ficam só neste aparelho\nDesenvolvido por Rafael Breviglieri",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                modifier = Modifier.fillMaxWidth().padding(16.dp)
            )
        }
    }

    if (showLogDialog) {
        AlertDialog(
            onDismissRequest = { showLogDialog = false },
            title = { Text("Última leitura", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        com.mmrota.service.DiagLog.lastSnapshot.ifBlank { "Nenhuma leitura registrada." },
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showLogDialog = false }) { Text("Fechar") }
            }
        )
    }
}

@Composable
private fun PermissionStatusRow(
    label: String,
    subtitle: String,
    active: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = !active) { onAction() }.padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (active) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = Brand.High,
                    modifier = Modifier.padding(end = 4.dp)
                )
                Text("Ativo", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Brand.High)
            }
        } else {
            OutlinedButton(onClick = onAction) {
                Text(actionLabel, fontSize = 12.sp)
            }
        }
    }
}
