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
        // Nossa própria notificação carrega "Uber · R$ ..." no texto (é o card
        // espelhado) e era lida de volta como se fosse uma oferta nova.
        if (packageName == this.packageName) return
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

        // Os botões da própria notificação ("Aceitar"/"Recusar") são a prova
        // mais forte de que é uma oferta — mesmo quando o texto vem só com o valor.
        val actionTitles = sbn.notification?.actions
            ?.mapNotNull { it.title?.toString() }
            .orEmpty()
        val hasOfferActions = actionTitles.any { title ->
            val t = OfferParser.compact(title)
            t.contains("aceit") || t.contains("accept") ||
                t.contains("recus") || t.contains("rejeit") || t.contains("decline")
        }

        DiagLog.i(
            TAG,
            "📬 [${platform.label}] ações=${actionTitles.joinToString("/")} '${truncate(raw)}'"
        )
        // A notificação chega junto com o cartão na tela: força uma leitura
        // agora para o card do MMRota não esperar o próximo ciclo de captura.
        ScreenCaptureService.requestImmediateFrame()

        val offer = parseFromNotification(raw, platform, hasOfferActions)
        if (offer == null) {
            // Sem números na notificação, ela vira gatilho: o cartão na tela tem
            // os dados completos (embarque, nota, duração).
            if (hasOfferActions || OfferParser.isLikelyOffer(raw)) {
                DiagLog.i(TAG, "📬 [${platform.label}] oferta sem números — lendo a tela agora")
                OfferActionBridge.requestImmediateScan()
            }
            return
        }
        // O cartão pode estar na tela com mais dados (embarque/nota); a leitura
        // por evento complementa em milissegundos e o dedupe evita card duplo.
        OfferActionBridge.requestImmediateScan()

        DiagLog.i(
            TAG,
            "🎯 Oferta detectada: ${platform.label} R$ ${"%.2f".format(offer.estimatedEarnings)} " +
                "${"%.1f".format(offer.distanceKm)}km ${offer.estimatedDurationMinutes}min"
        )
        OfferProcessor.submit(offer, "notification")
    }

    private fun parseFromNotification(
        text: String,
        platform: com.mmrota.data.model.Platform,
        hasOfferActions: Boolean
    ): com.mmrota.data.model.RideOffer? {
        // Com botões de aceitar na notificação, o valor já basta como evidência:
        // o texto costuma vir truncado ("Nova solicitação de viagem · R$ 14,46").
        val ok = if (hasOfferActions) {
            OfferParser.signals(text).hasValue && !OfferParser.isActiveTripScreen(text)
        } else {
            OfferParser.isStrongOffer(text, requireActionButtons = false)
        }
        if (!ok) return null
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
