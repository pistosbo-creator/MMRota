package com.mmrota.service

import android.graphics.Rect

/**
 * Coordenadas dos botões reais (Aceitar/Recusar) descobertas pela captura de
 * tela. É o último fallback do [OfferAccessibilityService] para cartões que o
 * app desenha em canvas e não expõe na árvore de acessibilidade.
 *
 * TTL curto de propósito: coordenadas antigas não podem vazar para outra tela.
 */
object ActionPointStore {

    private const val TTL_MS = 20_000L

    private data class Points(val accept: Rect?, val reject: Rect?, val at: Long)

    @Volatile
    private var current: Points? = null

    fun update(accept: Rect?, reject: Rect?) {
        if (accept == null && reject == null) return
        current = Points(accept, reject, System.currentTimeMillis())
        DiagLog.i(
            "MMRotaAction",
            "Coordenadas por captura: aceitar=${accept?.toShortString() ?: "-"} " +
                "recusar=${reject?.toShortString() ?: "-"}"
        )
    }

    fun accept(): Rect? = fresh()?.accept

    fun reject(): Rect? = fresh()?.reject

    fun clear() {
        current = null
    }

    private fun fresh(): Points? =
        current?.takeIf { System.currentTimeMillis() - it.at <= TTL_MS }
}
