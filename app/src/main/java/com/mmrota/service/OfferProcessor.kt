package com.mmrota.service

import android.content.Context
import android.provider.Settings
import com.mmrota.data.SettingsStore
import com.mmrota.data.db.AppDatabase
import com.mmrota.data.model.RideOffer
import com.mmrota.data.model.SummaryBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale

/**
 * Pipeline único de processamento de ofertas.
 *
 * Recebe a oferta crua do AccessibilityService, do NotificationListener ou da
 * simulação, e faz — uma única vez — tudo o que depende de configuração:
 *
 * 1. deduplicação (a mesma oferta chega por vários canais)
 * 2. cálculo de lucro/custo e recusa automática
 * 3. persistência no Room
 * 4. atualização do resumo do dia
 * 5. notificação e overlay flutuante
 * 6. publicação no [OfferBus] para a interface
 *
 * Roda fora do ViewModel para continuar funcionando com o app fechado.
 */
object OfferProcessor {

    private const val TAG = "MMRotaProcessor"
    private const val DEDUPE_WINDOW_MS = 12_000L

    private var appContext: Context? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val calculation = RideCalculationService()

    private val dedupeLock = Any()
    private val recent = LinkedHashMap<String, Long>()

    @Volatile
    private var notifier: NotificationService? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        // Abre o Room e as preferências agora, em segundo plano: a primeira
        // oferta do dia pagava a inicialização do banco antes de mostrar o card.
        scope.launch {
            runCatching {
                SettingsStore.read(context)
                AppDatabase.getInstance(context).rideDao()
            }
        }
    }

    fun submit(offer: RideOffer, origin: String = "desconhecido") {
        val context = appContext
        if (context == null) {
            // Sem Application inicializada (testes JVM): segue só para a UI.
            // Usa a assinatura já calculada para evitar que a UI receba oferta bruta não processada.
            OfferBus.publish(offer)
            return
        }

        val signature = signatureOf(offer)
        if (isDuplicate(signature)) {
            DiagLog.i(TAG, "🔁 oferta duplicada ignorada [$origin] $signature")
            return
        }

        scope.launch {
            try {
                val settings = SettingsStore.read(context)
                val metrics = calculation.calculateRideMetrics(offer, settings)
                val (shouldReject, reason) = calculation.shouldAutoReject(metrics, settings)

                val finalRide = if (settings.autoRejectEnabled && shouldReject) {
                    metrics.copy(
                        isRejected = true,
                        autoRejected = true,
                        rejectionReason = reason?.label
                    )
                } else {
                    metrics
                }

                // Card e notificação primeiro, banco depois: são eles que o
                // motorista precisa ver antes da oferta expirar.
                if (settings.overlayEnabled) {
                    if (Settings.canDrawOverlays(context)) {
                        runCatching { RideOverlayService.show(context, finalRide) }
                            .onFailure { DiagLog.w(TAG, "Falha no overlay: ${it.message}") }
                    } else {
                        DiagLog.w(TAG, "Overlay habilitado, mas sem permissão de sobreposição")
                    }
                }

                if (settings.notificationsEnabled && settings.showRideNotification) {
                    runCatching {
                        (notifier ?: NotificationService(context).also { notifier = it })
                            .showRideOfferNotification(finalRide, settings)
                    }.onFailure { DiagLog.w(TAG, "Falha na notificação: ${it.message}") }
                }

                val dao = AppDatabase.getInstance(context).rideDao()
                dao.insertRide(finalRide)

                DiagLog.i(
                    TAG,
                    "✅ [$origin] ${finalRide.platform.label} R$ ${"%.2f".format(finalRide.estimatedEarnings)} " +
                        "${"%.1f".format(finalRide.distanceKm)}km ${finalRide.estimatedDurationMinutes}min " +
                        "líquido=R$ ${"%.2f".format(finalRide.netProfit)}" +
                        if (finalRide.autoRejected) " (auto-recusada: ${finalRide.rejectionReason})" else ""
                )

                // Resumo do dia por último: são consultas em todas as corridas do
                // dia e não podem segurar a exibição da oferta.
                updateTodaySummary(context)
                OfferBus.publish(finalRide)
            } catch (e: Exception) {
                DiagLog.e(TAG, "Falha ao processar oferta [$origin]: ${e.message}", e)
            }
        }
    }

    /**
     * Atualiza a oferta depois que o motorista toca em Aceitar/Recusar no
     * overlay ou na notificação. A ação real no app da plataforma é feita
     * pelo AccessibilityService via [OfferActionBridge].
     */
    fun markAction(rideId: String, accepted: Boolean) {
        val context = appContext ?: return
        if (rideId.isEmpty()) return
        scope.launch {
            runCatching {
                val dao = AppDatabase.getInstance(context).rideDao()
                // O card aparece antes de gravar: se o motorista responder muito
                // rápido, espera a gravação terminar em vez de perder a ação.
                var ride = dao.getRideById(rideId)
                if (ride == null) {
                    kotlinx.coroutines.delay(350)
                    ride = dao.getRideById(rideId)
                }
                ride ?: return@runCatching
                val updated = ride.copy(
                    isAccepted = accepted,
                    isRejected = !accepted,
                    autoRejected = false
                )
                dao.updateRide(updated)
                updateTodaySummary(context)
                // Remove a notificação da oferta respondida — antes ela ficava
                // presa na gaveta mesmo depois de aceitar/recusar no overlay.
                runCatching {
                    (notifier ?: NotificationService(context).also { notifier = it })
                        .cancelRideNotification(rideId)
                }
                DiagLog.i(
                    TAG,
                    "✅ Ação registrada: ${ride.platform.label} R$ ${"%.2f".format(ride.estimatedEarnings)} " +
                        if (accepted) "ACEITA" else "RECUSADA"
                )
            }.onFailure { DiagLog.w(TAG, "Falha ao registrar ação: ${it.message}") }
        }
    }

    private suspend fun updateTodaySummary(context: Context) {
        runCatching {
            val dao = AppDatabase.getInstance(context).rideDao()
            val now = System.currentTimeMillis()
            val rides = dao.getRidesByDateRange(startOfDay(now), now)
            dao.insertDailySummary(SummaryBuilder.build(rides))
        }.onFailure { DiagLog.w(TAG, "Falha ao atualizar resumo: ${it.message}") }
    }

    /**
     * Assinatura da oferta: plataforma + valor + distância da viagem.
     * A distância de embarque fica de fora porque a notificação raramente a traz
     * e a mesma oferta chegava por dois canais com assinaturas diferentes.
     */
    private fun signatureOf(offer: RideOffer): String = String.format(
        Locale.US,
        "%s|%.2f|%.1f",
        offer.platform.id,
        offer.estimatedEarnings,
        offer.distanceKm
    )

    private fun isDuplicate(signature: String): Boolean {
        synchronized(dedupeLock) {
            val now = System.currentTimeMillis()
            recent.entries.removeAll { now - it.value > DEDUPE_WINDOW_MS }
            val previous = recent[signature]
            if (previous != null && now - previous < DEDUPE_WINDOW_MS) return true
            recent[signature] = now
            if (recent.size > 32) {
                val oldest = recent.entries.minByOrNull { it.value }?.key
                if (oldest != null) recent.remove(oldest)
            }
            return false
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
}
