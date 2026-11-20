package com.mmrota.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.concurrent.ConcurrentHashMap

/**
 * Escuta notificações do sistema em tempo real e detecta ofertas de corrida
 * dos apps Uber, 99, inDrive, Bolt, Cabify e Máximo.
 *
 * O NotificationListener captura a oferta mesmo com a tela bloqueada ou o
 * motorista navegando. A oferta segue para o [OfferProcessor], que calcula,
 * persiste, notifica e publica para a interface uma única vez.
 */
class RideNotificationListener : NotificationListenerService() {

    private val TAG = "MMRotaNotif"

    /** Evita que o replay de reconexão dispare ofertas antigas de corridas já respondidas. */
    private val seenNotifications = ConcurrentHashMap<String, Long>()

    private var lastReplayAt = 0L

    override fun onListenerConnected() {
        super.onListenerConnected()
        // O Android replaya todas as notificações pendentes na conexão.
        // Ignora esse replays por 2s para não processar ofertas antigas/já encerradas.
        lastReplayAt = System.currentTimeMillis()
        seenNotifications.clear()
        DiagLog.i(TAG, "✅ Listener conectado — ignora replay por 2s")
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        DiagLog.w(TAG, "❌ Listener desconectado")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        processNotification(sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        // Corridas aceitas/recusadas removem a notificação; nada a fazer aqui.
    }

    private fun processNotification(sbn: StatusBarNotification) {
        val packageName = sbn.packageName ?: return
        val notifId = sbn.id
        val tag = sbn.tag ?: ""
        val key = "${packageName}|$tag|$notifId"
        val postTime = sbn.postTime

        // Rejeita notificações antigas que vieram no replay de reconexão do sistema.
        if (System.currentTimeMillis() - lastReplayAt < 2000L) {
            seenNotifications[key] = System.currentTimeMillis()
            DiagLog.i(TAG, "⏭ [replay] ignorada $key pkg=$packageName post=$postTime")
            return
        }
        // Notificação já vista dentro da janela do player anterior — dedupe rápido.
        val lastSeen = seenNotifications[key] ?: 0L
        if (lastSeen != 0L && System.currentTimeMillis() - lastSeen < 15_000L) {
            DiagLog.i(TAG, "⏭ [já vista] $key pkg=$packageName post=$postTime")
            return
        }
        seenNotifications[key] = System.currentTimeMillis()
        if (seenNotifications.size > 64) {
            val now = System.currentTimeMillis()
            seenNotifications.keys.removeAll { k ->
                seenNotifications[k]?.let { now - it > 30_000L } ?: false
            }
        }

        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim()
        val ticker = sbn.notification?.tickerText?.toString()?.trim()
        val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.joinToString(" ") { it.toString().trim() }
            ?.trim()

        val raw = listOfNotNull(title, text, subText, bigText, textLines, ticker)
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(" ")

        if (raw.isEmpty()) {
            DiagLog.w(TAG, "⚠ Notificação vazia de $packageName — pulando")
            return
        }

        // Atribui a plataforma pelo pacote e, quando o push vem de um serviço
        // genérico (ex.: SystemUI), pela marca no texto.
        val platform = OfferParser.platformFor(packageName)
            ?: OfferParser.platformFromText(raw)
            ?: return

        DiagLog.i(TAG, "📬 [${platform.label}] '${truncate(raw)}'")
        // A notificação chega junto com o cartão na tela: força uma leitura
        // agora para o card do MMRota não esperar o próximo ciclo de captura.
        ScreenCaptureService.requestImmediateFrame()

        val offer = parseFromNotification(raw, platform)
        if (offer == null) {
            // Só registra como aviso quando o texto parecia oferta; caso contrário
            // o log enche com toda notificação de WhatsApp/banco.
            if (OfferParser.isLikelyOffer(raw)) {
                DiagLog.w(TAG, "⚠ Notificação [${platform.label}] não correspondeu a uma oferta válida")
            }
            return
        }

        DiagLog.i(
            TAG,
            "🎯 Oferta detectada: ${platform.label} R$ ${"%.2f".format(offer.estimatedEarnings)} " +
                "${"%.1f".format(offer.distanceKm)}km ${offer.estimatedDurationMinutes}min"
        )
        OfferProcessor.submit(offer, "notification")
    }

    private fun parseFromNotification(
        text: String,
        platform: com.mmrota.data.model.Platform
    ): com.mmrota.data.model.RideOffer? {
        if (!OfferParser.isStrongOffer(text, requireActionButtons = false)) return null
        return try {
            OfferParser.parse(text, platform)?.takeIf { it.estimatedEarnings > 0.0 }
        } catch (e: Exception) {
            DiagLog.e(TAG, "Erro ao processar notificação [${platform.label}]: ${e.message}", e)
            null
        }
    }

    private fun truncate(s: String, maxLen: Int = 160): String =
        if (s.length <= maxLen) s else "${s.take(maxLen)}…(${s.length} chars)"

    companion object {
        /** Mantido por compatibilidade. A deduplicação real vive no OfferProcessor. */
        const val DEDUPE_MS = 12_000L

        /** Mantido por compatibilidade: delega ao mapa de pacotes do parser. */
        val KNOWN_PACKAGES: Set<String> get() = OfferParser.monitoredPackages().toSet()
    }
}
