package com.mmrota.data

import android.content.Context
import com.mmrota.data.model.UserSettings
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Espelho leve das configurações em SharedPreferences.
 *
 * O [com.mmrota.service.OfferProcessor] roda também quando o app está fechado
 * (via AccessibilityService / NotificationListener), sem acesso ao Hilt nem ao
 * ViewModel. Guardar o objeto inteiro em JSON evita a lista de "flags soltas"
 * ficar incompleta e mantém o cálculo de custos/filtros idêntico ao da interface.
 */
object SettingsStore {

    private const val PREFS = "mmrota"
    private const val KEY_SETTINGS_JSON = "settings_json"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /**
     * Última configuração lida, para o [com.mmrota.service.OfferProcessor]
     * mostrar o card sem esperar leitura de disco (eram ~300 ms de atraso).
     */
    @Volatile
    private var cached: UserSettings? = null

    fun save(context: Context, settings: UserSettings) {
        cached = settings
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_SETTINGS_JSON, json.encodeToString(settings))
            .putBoolean("overlay_enabled", settings.overlayEnabled)
            .putBoolean("notifications_enabled", settings.notificationsEnabled)
            .putBoolean("show_ride_notification", settings.showRideNotification)
            .putBoolean("auto_reject_enabled", settings.autoRejectEnabled)
            .apply()
    }

    /** Configuração em memória; lê do disco só na primeira vez. */
    fun peek(context: Context): UserSettings = cached ?: read(context).also { cached = it }

    fun read(context: Context): UserSettings {
        cached?.let { return it }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_SETTINGS_JSON, null)
        if (!raw.isNullOrBlank()) {
            runCatching { return json.decodeFromString<UserSettings>(raw).also { cached = it } }
        }
        // Compatibilidade com versões antigas que só gravavam as flags booleanas.
        return UserSettings(
            overlayEnabled = prefs.getBoolean("overlay_enabled", true),
            notificationsEnabled = prefs.getBoolean("notifications_enabled", true),
            showRideNotification = prefs.getBoolean("show_ride_notification", true),
            autoRejectEnabled = prefs.getBoolean("auto_reject_enabled", false)
        )
    }
}
