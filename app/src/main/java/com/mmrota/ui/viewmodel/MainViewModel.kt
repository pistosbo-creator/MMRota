package com.mmrota.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mmrota.data.SettingsStore
import com.mmrota.data.model.DailySummary
import com.mmrota.data.model.Platform
import com.mmrota.data.model.RideOffer
import com.mmrota.data.model.SummaryBuilder
import com.mmrota.data.model.UserSettings
import com.mmrota.data.repository.RideRepository
import com.mmrota.service.DiagLog
import com.mmrota.service.OfferActionBridge
import com.mmrota.service.OfferBus
import com.mmrota.service.OfferProcessor
import com.mmrota.service.RideCalculationService
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate
import java.util.Calendar
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    private val repository: RideRepository,
    private val calculationService: RideCalculationService,
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    private val _settings = MutableStateFlow(UserSettings())
    val settings = _settings.asStateFlow()

    private val _currentRide = MutableStateFlow<RideOffer?>(null)
    val currentRide = _currentRide.asStateFlow()

    private val _rides = MutableStateFlow<List<RideOffer>>(emptyList())
    val rides = _rides.asStateFlow()

    private val _todaySummary = MutableStateFlow<DailySummary?>(null)
    val todaySummary = _todaySummary.asStateFlow()

    private val _dailyHistory = MutableStateFlow<List<DailySummary>>(emptyList())
    val dailyHistory = _dailyHistory.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading = _isLoading.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()

    /** Emite a corrida que deve ser exibida no overlay flutuante. */
    private val _overlayRide = MutableSharedFlow<RideOffer>()
    val overlayRide = _overlayRide.asSharedFlow()

    init {
        refreshData()
        observeOffers()
    }

    /**
     * O pipeline ([OfferProcessor]) entrega a oferta já calculada, persistida e
     * com overlay/notificação disparados. Aqui só atualizamos a interface.
     */
    private fun observeOffers() {
        viewModelScope.launch {
            OfferBus.offers.collect { offer ->
                val alreadyListed = _rides.value.any { it.id == offer.id }
                if (!alreadyListed) {
                    _rides.value = listOf(offer) + _rides.value
                    _currentRide.value = offer
                    _todaySummary.value = SummaryBuilder.build(_rides.value)
                    persistSummary()
                    DiagLog.i("MMRotaVM", "📥 UI atualizada: ${offer.platform.label} ${offer.formattedEarnings}")
                }
            }
        }
    }

    fun refreshData() {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val loaded = repository.getSettings()
                _settings.value = loaded
                SettingsStore.save(appContext, loaded)

                val now = System.currentTimeMillis()
                val todayRides = repository.getRidesByDateRange(startOfDay(now), now)
                _rides.value = todayRides
                _todaySummary.value = SummaryBuilder.build(todayRides)

                val start = LocalDate.now().minusDays(29).toString()
                val end = LocalDate.now().toString()
                _dailyHistory.value = repository.getDailySummariesByRange(start, end)
            } catch (e: Exception) {
                _message.value = "Erro ao carregar dados: ${e.message}"
            } finally {
                _isLoading.value = false
            }
        }
    }

    private fun startOfDay(timestamp: Long): Long {
        val calendar = Calendar.getInstance()
        calendar.timeInMillis = timestamp
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        return calendar.timeInMillis
    }

    fun buildSummary(rides: List<RideOffer>): DailySummary = SummaryBuilder.build(rides)

    private suspend fun persistSummary() {
        val summary = SummaryBuilder.build(_rides.value)
        _todaySummary.value = summary
        if (summary.totalRides > 0) {
            runCatching { repository.insertDailySummary(summary) }
        }
    }

    fun onRideAccepted(rideId: String) {
        val clicked = runCatching { OfferActionBridge.accept() }.getOrDefault(false)
        viewModelScope.launch {
            val ride = _rides.value.find { it.id == rideId } ?: return@launch
            val updated = ride.copy(
                isAccepted = true,
                isRejected = false,
                autoRejected = false,
                rejectionReason = null
            )
            repository.updateRide(updated)
            _rides.value = _rides.value.map { if (it.id == rideId) updated else it }
            _currentRide.value = updated
            persistSummary()
            _message.value = if (clicked) {
                "Aceite enviado ao app da plataforma"
            } else {
                "Corrida marcada como aceita (responda no app da plataforma)"
            }
        }
    }

    fun onRideRejected(rideId: String, reason: String = "Recusa manual") {
        val clicked = runCatching { OfferActionBridge.reject() }.getOrDefault(false)
        viewModelScope.launch {
            val ride = _rides.value.find { it.id == rideId } ?: return@launch
            val updated = ride.copy(isRejected = true, isAccepted = false, rejectionReason = reason)
            repository.updateRide(updated)
            _rides.value = _rides.value.map { if (it.id == rideId) updated else it }
            _currentRide.value = updated
            persistSummary()
            _message.value = if (clicked) {
                "Recusa enviada ao app da plataforma"
            } else {
                "Corrida marcada como recusada"
            }
        }
    }

    fun dismissCurrentRide() {
        _currentRide.value = null
    }

    fun updateSettings(newSettings: UserSettings) {
        viewModelScope.launch {
            repository.updateSettings(newSettings)
            _settings.value = newSettings
            SettingsStore.save(appContext, newSettings)
            _message.value = "Configurações salvas"
            DiagLog.i(
                "MMRotaVM",
                "⚙ Settings: overlay=${newSettings.overlayEnabled} " +
                    "notif=${newSettings.notificationsEnabled} autoReject=${newSettings.autoRejectEnabled}"
            )
        }
    }

    fun toggleAutoReject() {
        val newSettings = _settings.value.copy(autoRejectEnabled = !_settings.value.autoRejectEnabled)
        updateSettings(newSettings)
    }

    fun clearMessage() {
        _message.value = null
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.deleteOldRides(Long.MAX_VALUE)
            repository.deleteOldDailySummaries("9999-12-31")
            _rides.value = emptyList()
            _todaySummary.value = null
            _dailyHistory.value = emptyList()
            _currentRide.value = null
            _message.value = "Histórico apagado"
        }
    }

    fun getRideById(id: String): RideOffer? = _rides.value.find { it.id == id }

    @Serializable
    data class ExportBundle(
        val exportedAt: Long = System.currentTimeMillis(),
        val settings: UserSettings,
        val rides: List<RideOffer>,
        val dailySummaries: List<DailySummary>
    )

    suspend fun exportData(context: Context, format: String): File {
        val now = System.currentTimeMillis()
        val rides = repository.getRidesByDateRange(0L, now)
        val summaries = repository.getDailySummariesByRange("0000-01-01", "9999-12-31")
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }

        return if (format == "json") {
            val bundle = ExportBundle(settings = _settings.value, rides = rides, dailySummaries = summaries)
            val file = File(dir, "mmrota_backup_$now.json")
            file.writeText(Json { prettyPrint = true }.encodeToString(bundle))
            file
        } else {
            val file = File(dir, "mmrota_corridas_$now.csv")
            val header = "id;data;plataforma;distancia_km;duracao_min;ganho_bruto;nota;aceita;recusada;auto_recusada;motivo;custo;lucro_liquido;por_km;por_hora\n"
            val rows = rides.joinToString("\n") { ride ->
                listOf(
                    ride.id,
                    java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale("pt", "BR")).format(java.util.Date(ride.timestamp)),
                    ride.platform.label,
                    String.format("%.2f", ride.distanceKm),
                    ride.estimatedDurationMinutes.toString(),
                    String.format("%.2f", ride.estimatedEarnings),
                    String.format("%.1f", ride.passengerRating),
                    if (ride.isAccepted) "sim" else "nao",
                    if (ride.isRejected) "sim" else "nao",
                    if (ride.autoRejected) "sim" else "nao",
                    ride.rejectionReason.orEmpty(),
                    String.format("%.2f", ride.operationalCosts),
                    String.format("%.2f", ride.netProfit),
                    String.format("%.2f", ride.earningsPerKm),
                    String.format("%.2f", ride.earningsPerHour)
                ).joinToString(";")
            }
            file.writeText(header + rows)
            file
        }
    }

    fun testFilters(distance: Double, duration: Int, earnings: Double, rating: Double):
        Triple<RideOffer, Boolean, String?> {
        val ride = calculationService.calculateRideMetrics(
            RideOffer(
                id = "test",
                platform = Platform.UBER,
                distanceKm = distance,
                estimatedDurationMinutes = duration,
                pickupLocation = "Teste",
                dropoffLocation = "Teste",
                estimatedEarnings = earnings,
                passengerRating = rating,
                passengerName = "Teste"
            ),
            _settings.value
        )
        val (reject, reason) = calculationService.shouldAutoReject(ride, _settings.value)
        return Triple(ride, reject, reason?.label)
    }
}
