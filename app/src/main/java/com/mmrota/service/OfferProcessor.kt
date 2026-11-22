package com.mmrota.service

import android.content.Context
import android.provider.Settings
import com.mmrota.data.SettingsStore
import com.mmrota.data.db.AppDatabase
import com.mmrota.data.model.Platform
import com.mmrota.data.model.RideOffer
import com.mmrota.data.model.RideOutcome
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
    /** Só junta os canais da MESMA oferta (chegam em milissegundos). */
    private const val DEDUPE_WINDOW_MS = 5_000L
    /** Tempo típico de vida do card de oferta: depois disso, consideramos perdida. */
    private const val PENDING_TIMEOUT_MS = 20_000L
    /** Janela para casar um toque que chegou antes de o MMRota ler a oferta. */
    private const val EARLY_DECISION_WINDOW_MS = 5_000L
    /** Cliques do mesmo toque chegam em rajada (nó e container). */
    private const val BURST_WINDOW_MS = 1_200L

    private var appContext: Context? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val calculation = RideCalculationService()

    private val dedupeLock = Any()
    private val recent = LinkedHashMap<String, Long>()

    /**
     * Oferta exibida e ainda sem decisão, por plataforma. É contra ela que o
     * serviço de acessibilidade cruza o toque do motorista no app.
     */
    private val pendingLock = Any()
    private val pending = LinkedHashMap<Platform, RideOffer>()
    private val earlyLock = Any()
    private val early = LinkedHashMap<Platform, Pair<Boolean, Long>>()

    @Volatile
    private var notifier: NotificationService? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        // Abre o Room e as preferências agora, em segundo plano: a primeira
        // oferta do dia pagava a inicialização do banco antes de mostrar o card.
        scope.launch {
            runCatching {
                SettingsStore.read(context)
                val dao = AppDatabase.getInstance(context).rideDao()
                // Fecha ofertas que ficaram em aberto quando o app morreu.
                dao.expirePendingOffers(
                    cutoff = System.currentTimeMillis() - PENDING_TIMEOUT_MS,
                    now = System.currentTimeMillis()
                )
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

        // ── 1) Card na tela o quanto antes ────────────────────────
        // Antes, settings e banco eram lidos antes de mostrar o card: ~318 ms
        // de fila. Agora as configurações vêm do espelho em memória e o card
        // sai primeiro; persistir é problema do passo 2.
        val settings = runCatching { SettingsStore.peek(context) }
            .getOrDefault(SettingsStore.read(context))
        val metrics = calculation.calculateRideMetrics(offer, settings)
        val (shouldReject, reason) = calculation.shouldAutoReject(metrics, settings)

        // O app não responde mais pela corrida: o filtro só marca a
        // recomendação. Quem aceita/recusa é o motorista, no app dele.
        val finalRide = if (settings.autoRejectEnabled && shouldReject) {
            metrics.copy(autoRejected = true, rejectionReason = reason?.label)
        } else {
            metrics
        }

        if (settings.overlayEnabled) {
            if (Settings.canDrawOverlays(context)) {
                runCatching { RideOverlayService.show(context, finalRide) }
                    .onFailure { DiagLog.w(TAG, "Falha no overlay: ${it.message}") }
            } else {
                DiagLog.w(TAG, "Overlay habilitado, mas sem permissão de sobreposição")
            }
        }
        markPending(finalRide)

        DiagLog.i(
            TAG,
            "✅ [$origin] ${finalRide.platform.label} R$ ${"%.2f".format(finalRide.estimatedEarnings)} " +
                "${"%.1f".format(finalRide.distanceKm)}km ${finalRide.estimatedDurationMinutes}min " +
                "líquido=R$ ${"%.2f".format(finalRide.netProfit)}" +
                if (finalRide.autoRejected) " (recomendação de recusa: ${finalRide.rejectionReason})" else ""
        )

        // ── 2) Persistência, notificação e resumo ─────────────────
        scope.launch {
            try {
                if (settings.notificationsEnabled && settings.showRideNotification) {
                    runCatching {
                        (notifier ?: NotificationService(context).also { notifier = it })
                            .showRideOfferNotification(finalRide, settings)
                    }.onFailure { DiagLog.w(TAG, "Falha na notificação: ${it.message}") }
                }

                val dao = AppDatabase.getInstance(context).rideDao()
                dao.insertRide(finalRide)
                applyEarlyDecision(finalRide)

                // Resumo do dia por último: são consultas em todas as corridas do
                // dia e não podem segurar a exibição da oferta.
                updateTodaySummary(context)
                OfferBus.publish(finalRide)
            } catch (e: Exception) {
                DiagLog.e(TAG, "Falha ao processar oferta [$origin]: ${e.message}", e)
            }
        }
    }

    // ── Observação da decisão do motorista ────────────────────────

    private fun markPending(ride: RideOffer) {
        val previous = synchronized(pendingLock) {
            val old = pending[ride.platform]
            pending[ride.platform] = ride
            old
        }
        // Uma oferta nova na mesma plataforma significa que a anterior deixou de
        // existir: sem isso ela ficava "pendente" para sempre nos relatórios.
        if (previous != null && previous.id != ride.id) {
            DiagLog.i(TAG, "⏭ oferta anterior substituída: ${previous.platform.label} ${previous.formattedEarnings}")
            resolve(previous.id, RideOutcome.EXPIRED, "substituída", releaseDedupe = false)
        }
        scope.launch {
            kotlinx.coroutines.delay(PENDING_TIMEOUT_MS)
            expireIfPending(ride.id)
        }
    }

    /**
     * O motorista respondeu no app da plataforma. O MMRota não toca em nada:
     * só cruza o toque observado com a oferta que está na tela.
     */
    fun recordOutcome(platform: Platform, accepted: Boolean, source: String = "clique") {
        val ride = synchronized(pendingLock) { pending[platform] }
        if (ride == null) {
            // Só o clique do motorista pode chegar antes da leitura: a tela de
            // viagem é vista a cada varredura e não pode ficar guardada como
            // decisão para a próxima oferta (isso marcaria aceite sozinho).
            if (source.startsWith("clique")) bufferEarlyDecision(platform, accepted)
            return
        }
        resolve(ride.id, if (accepted) RideOutcome.ACCEPTED else RideOutcome.REJECTED, source)
    }

    private fun bufferEarlyDecision(platform: Platform, accepted: Boolean) {
        val now = System.currentTimeMillis()
        synchronized(earlyLock) {
            val previous = early[platform]
            // Rajada de cliques do mesmo toque (nó + container) não conta várias vezes.
            if (previous != null && now - previous.second < BURST_WINDOW_MS) return
            early[platform] = accepted to now
        }
        DiagLog.i(TAG, "⏳ decisão observada antes da oferta (${platform.label}): aguardando leitura")
    }

    /** Aplica uma decisão que chegou antes da oferta ser lida. */
    private fun applyEarlyDecision(ride: RideOffer) {
        val (accepted, at) = synchronized(earlyLock) { early.remove(ride.platform) } ?: return
        val age = System.currentTimeMillis() - at
        if (age > EARLY_DECISION_WINDOW_MS) return
        DiagLog.i(TAG, "↩ decisão adiantada aplicada (${age} ms): ${ride.platform.label} ${if (accepted) "aceita" else "recusada"}")
        resolve(
            ride.id,
            if (accepted) RideOutcome.ACCEPTED else RideOutcome.REJECTED,
            "clique (antes da leitura)"
        )
    }

    /** A viagem começou: se havia oferta em aberto nessa plataforma, foi aceita. */
    fun recordAcceptedByTrip(platform: Platform) {
        // Sem oferta em aberto não há o que concluir: a tela de viagem aparece
        // em toda varredura e não pode virar um "aceite" solto.
        val ride = synchronized(pendingLock) { pending[platform] } ?: return
        resolve(ride.id, RideOutcome.ACCEPTED, "viagem iniciada")
    }

    private fun expireIfPending(rideId: String) {
        val stillPending = synchronized(pendingLock) { pending.values.any { it.id == rideId } }
        if (!stillPending) return
        resolve(rideId, RideOutcome.EXPIRED, "tempo esgotado")
    }

    private fun resolve(
        rideId: String,
        outcome: String,
        source: String,
        releaseDedupe: Boolean = true
    ) {
        val context = appContext ?: return
        val ride = synchronized(pendingLock) {
            val entry = pending.entries.firstOrNull { it.value.id == rideId }
            if (entry != null) pending.remove(entry.key) else null
        } ?: return
        // Oferta decidida: libera o dedupe para a próxima oferta da plataforma.
        // Na substituição por uma oferta nova, não: a assinatura em memória já
        // é a da oferta nova e liberá-la faria ela ser registrada de novo.
        if (releaseDedupe) OfferAccessibilityService.clearDedupe(ride.platform)
        scope.launch {
            runCatching {
                val dao = AppDatabase.getInstance(context).rideDao()
                var stored = dao.getRideById(rideId)
                if (stored == null) {
                    // O card aparece antes de gravar: se a resposta vier muito
                    // rápido, espera a gravação terminar em vez de perder.
                    kotlinx.coroutines.delay(350)
                    stored = dao.getRideById(rideId)
                }
                val decidedAt = System.currentTimeMillis()
                val updated = (stored ?: ride).copy(
                    outcome = outcome,
                    decidedAt = decidedAt,
                    decisionLatencyMs = (decidedAt - ride.timestamp).coerceAtLeast(0),
                    isAccepted = outcome == RideOutcome.ACCEPTED,
                    isRejected = outcome == RideOutcome.REJECTED || outcome == RideOutcome.EXPIRED
                )
                dao.updateRide(updated)
                updateTodaySummary(context)
                runCatching {
                    (notifier ?: NotificationService(context).also { notifier = it })
                        .cancelRideNotification(rideId)
                }
                RideOverlayService.notifyDecision(outcome == RideOutcome.ACCEPTED)
                DiagLog.i(
                    TAG,
                    "👁 ${updated.platform.label} R$ ${"%.2f".format(updated.estimatedEarnings)} " +
                        "${updated.outcomeLabel.uppercase()} (observado: $source, ${updated.decisionLatencyMs} ms)"
                )
            }.onFailure { DiagLog.w(TAG, "Falha ao registrar decisão: ${it.message}") }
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
