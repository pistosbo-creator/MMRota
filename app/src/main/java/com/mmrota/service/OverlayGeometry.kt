package com.mmrota.service

import android.content.Context
import android.graphics.Rect
import android.util.DisplayMetrics
import android.view.WindowManager

/**
 * Posição do overlay na tela. O OCR usa isso para ler apenas a região
 * abaixo do card e não interpretar o próprio texto do MMRota como oferta.
 */
object OverlayGeometry {
    @Volatile
    var topPx: Int = 0
        private set
    @Volatile
    var bottomPx: Int = 0
        private set

    /** Coordenadas prováveis dos botões de ação da plataforma (aceitar/recusar).
     *  Preenchido por detectCanvasButtons() quando os botões são renderizados
     *  em Canvas e não aparecem na árvore de acessibilidade. */
    @Volatile var canvasRejectRect: Rect? = null
    @Volatile var canvasAcceptRect: Rect? = null

    @Volatile private var appCtx: Context? = null
    val isVisible: Boolean get() = bottomPx > 0

    fun init(context: Context) {
        appCtx = context.applicationContext
    }

    fun update(top: Int, bottom: Int) {
        topPx = top
        bottomPx = bottom
        detectCanvasButtons()
    }

    /**
     * Estima posições dos botões ACEITAR / RECUSAR com base no geometry do overlay.
     *
     * Motivo: o Uber Driver renderiza esses botões em Canvas, fora da árvore de
     * AccessibilityNodeInfo — searchActionNode() sempre retorna null.
     *
     * Layout observado: dois botões lado a lado, ocupando ~85% da largura da
     * tela, centralizados horizontalmente, ancorados logo abaixo do overlay.
     */
    fun detectCanvasButtons() {
        if (!isVisible) return
        val wm = appCtx?.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val metrics = DisplayMetrics().also { wm.defaultDisplay.getRealMetrics(it) }
        val sw = metrics.widthPixels.coerceAtLeast(1)
        val sh = metrics.heightPixels.coerceAtLeast(1)

        val btnY = bottomPx + 16                // margem entre card e botões
        val btnH = (sh - btnY).coerceAtLeast(40) // cada botão ocupa ~metade do resto
        val gap  = (sw * 0.04f).toInt()
        val totalW = (sw * 0.90f).toInt()       // botões usam 90% da largura
        val btnW = (totalW - gap).coerceAtLeast(80)
        val startX = (sw - totalW) / 2

        canvasAcceptRect = Rect(startX,               btnY, startX + btnW,              btnY + btnH)
        canvasRejectRect = Rect(startX + btnW + gap,   btnY, startX + btnW + gap + btnW, btnY + btnH)
        val w = canvasRejectRect!!.right
        canvasRejectRect = Rect(startX + btnW + gap, btnY, w.coerceAtMost(sw), btnY + btnH)
    }

    fun clear() {
        topPx = 0
        bottomPx = 0
        canvasAcceptRect = null
        canvasRejectRect = null
    }
}
