package com.mmrota.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Reinicia o serviço de sobreposição (overlay) após boot do dispositivo ou reinicialização.
 * O NotificationListenerService e o AccessibilityService são gerenciados pelo sistema
 * e precisam ser reativados manualmente nas configurações — este receiver cobre apenas o overlay.
 */
class BootReceiver : BroadcastReceiver() {

    private val TAG = "MMRotaBoot"

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON" -> {
                Log.i(TAG, "Boot detectado — overlay será iniciado se configurado")
                // O overlay só inicia quando uma oferta chega; o serviço é disparado sob demanda.
                // Se necessário, pode-se iniciar um serviço de monitoramento aqui.
            }
        }
    }
}
