package com.mmrota.service

import com.mmrota.data.model.Platform
import java.lang.ref.WeakReference

/**
 * Ponte entre o overlay/notificação e o AccessibilityService.
 *
 * O overlay é um Service separado e não pode executar ações na árvore de
 * acessibilidade de outro app. O AccessibilityService registra-se aqui e,
 * quando o motorista toca em Aceitar/Recusar, procuramos o botão real da
 * plataforma (Uber, 99, etc.) e disparamos ACTION_CLICK — com toque por
 * coordenadas como fallback.
 */
object OfferActionBridge {

    @Volatile
    private var serviceRef: WeakReference<OfferAccessibilityService>? = null

    fun register(service: OfferAccessibilityService) {
        serviceRef = WeakReference(service)
    }

    fun unregister(service: OfferAccessibilityService) {
        if (serviceRef?.get() === service) serviceRef = null
    }

    fun isAvailable(): Boolean = serviceRef?.get() != null

    /** Pede ao serviço uma varredura imediata (usado quando chega notificação de oferta). */
    fun requestImmediateScan() {
        serviceRef?.get()?.requestImmediateScan()
    }

    fun accept(): Boolean = serviceRef?.get()?.performOfferAction(accept = true) ?: false

    fun reject(): Boolean = serviceRef?.get()?.performOfferAction(accept = false) ?: false

    /** Pacote da janela ativa agora. */
    fun activePackage(): String = serviceRef?.get()?.activePackage().orEmpty()

    /** Pacote em foco (a captura usa para nunca ler a própria tela do MMRota). */
    fun foregroundPackage(): String = serviceRef?.get()?.foregroundPackage().orEmpty()

    /** Plataforma do app em foco, usada pela captura de tela para atribuir a oferta. */
    fun currentPlatform(): Platform? = serviceRef?.get()?.foregroundPlatform()
}
