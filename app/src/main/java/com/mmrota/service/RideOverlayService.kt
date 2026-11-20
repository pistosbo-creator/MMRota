package com.mmrota.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.mmrota.R
import com.mmrota.data.model.RideOffer
import com.mmrota.ui.main.MainActivity
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Foreground Service com overlay TYPE_APPLICATION_OVERLAY.
 * Mostra ofertas capturadas em tempo real e fornece acesso rápido às configurações necessárias.
 */
class RideOverlayService : Service() {

    private val TAG = "MMRotaOverlay"
    private val CHANNEL_ID = "ride_overlay_channel"
    private val NOTIFICATION_ID = 1003

    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var currentRide: RideOffer? = null
    private var isVisible = false
    private var autoHideRunnable: Runnable? = null
    private var countdownLabel: TextView? = null
    private val uiHandler = Handler(Looper.getMainLooper())
    /** Última oferta exibida — a mesma oferta chega por 3 caminhos (a11y, ViewModel, tela). */
    private var lastShownId: String? = null
    private var lastShownAt = 0L
    /** Impede reexibição da mesma oferta por 60s após qualquer hide (resposta ou auto-hide). */
    private var suppressedUntil = 0L
    // Não pode ser inicializado no construtor: o Context só é anexado em attachBaseContext(),
    // então `resources` ainda é null quando o Android instancia o Service (crash no onCreate).
    private val density: Float
        get() = resources.displayMetrics.density

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SHOW -> {
                val json = intent.getStringExtra(EXTRA_RIDE)
                json?.let { Json.decodeFromString(RideOffer.serializer(), it) }
                    ?.also { showOverlay(it) }
            }
            ACTION_ACCEPT -> respondToOffer(accept = true)
            ACTION_REJECT -> respondToOffer(accept = false)
            ACTION_DIAGNOSTIC -> showDiagnosticCard()
            ACTION_HIDE -> hideOverlay()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        hideOverlay()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    // ── Channel / notificação foreground ───────────────────────────

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel(CHANNEL_ID, "Overlay", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Ofertas de corrida em sobreposição"
                enableLights(false)
                enableVibration(false)
                setSound(null, null)
            }.also {
                getSystemService(NotificationManager::class.java).createNotificationChannel(it)
            }
        }
    }

    private fun buildForegroundNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("MMRota • Overlay ativo")
            .setContentText("Toque para abrir o app")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pi)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
    }

    // ── Overlay principal (oferta) ────────────────────────────────

    private fun showOverlay(ride: RideOffer) {
        logI("showOverlay: ${ride.platform.label} R$ ${"%.2f".format(ride.estimatedEarnings)} overlayPerm=${isOverlayPermissionGranted()}")
        if (!isOverlayPermissionGranted()) {
            logW("Permissão de overlay não concedida")
            Toast.makeText(this, "Conceda permissão de sobreposição nas Configurações", Toast.LENGTH_LONG).show()
            return
        }
        // Dedupe: a oferta chega pelo serviço de acessibilidade, pelo ViewModel e pela UI.
        // Sem isso o card pisca 3x e o auto-hide é reagendado em cima da hora.
        // Supressão persistente: após resposta ou auto-hide, ignora reexibição por 60s.
        val now = System.currentTimeMillis()
        if (ride.id == lastShownId && now - lastShownAt < DEDUPE_WINDOW_MS) {
            logI("showOverlay ignorado (transitório ${ride.id.take(8)})")
            return
        }
        if (now < suppressedUntil && ride.id == lastShownId) {
            logI("showOverlay ignorado (suprimido ${ride.id.take(8)})")
            return
        }
        lastShownId = ride.id
        lastShownAt = now
        hideOverlay()
        currentRide = ride
        isVisible = true

        val d = density
        fun dp(v: Int) = (v * d).toInt()
        val screenWidth = resources.displayMetrics.widthPixels
        val cardWidth = minOf(screenWidth - dp(24), dp(384)).coerceAtLeast(dp(272))
        val accent = ride.profitabilityLevel.color
        val auto = ride.autoRejected

        // Card branco no estilo do app de motorista: valor grande, detalhes
        // objetivos e dois botões grandes de resposta.
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(4), dp(10), dp(8))
            elevation = dp(18).toFloat()
            background = GradientDrawable().apply {
                cornerRadius = dp(26).toFloat()
                setColor(Color.WHITE)
                setStroke(dp(1), Color.parseColor("#E5E7EB"))
            }
        }

        // Alça de arraste (só ela move o card; toques nos botões não arrastam)
        val handle = View(this).apply {
            background = rounded(Color.parseColor("#D1D5DB"), dp(3).toFloat())
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(2)
                bottomMargin = dp(6)
            }
        }
        card.addView(handle)

        // Cabeçalho compacto
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(makePlatformBadge(ride.platform.label, ride.platform.color, dp(32)))
        header.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(8), 1) })

        val titleCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(makeText("NOVA OFERTA", 8f, Color.parseColor("#9CA3AF"), bold = true))
        val chips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        chips.addView(makePill(ride.platform.label, ride.platform.color, Color.WHITE))
        chips.addView(makePillSpace())
        chips.addView(makePill(ride.profitabilityLevel.label, withAlpha(accent, 0x22), accent))
        titleCol.addView(chips)
        if (auto) {
            titleCol.addView(makeText(
                "F: ${ride.rejectionReason ?: "recusar"}",
                8f, Color.parseColor("#B91C1C"), bold = true
            ).apply {
                setSingleLine()
            })
        }
        header.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val countdown = makeText("Oc. ${AUTO_HIDE_SECONDS}s", 9f, Color.parseColor("#9CA3AF"), bold = true)
        countdownLabel = countdown
        header.addView(countdown)
        header.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(6), 1) })
        header.addView(makeCloseButton())
        card.addView(header)

        // Valor em destaque
        card.addView(makeText(ride.formattedEarnings, 28f, Color.parseColor("#0B0B0B"), bold = true).apply {
            setPadding(0, dp(4), 0, 0)
        })

        // Métricas que decidem a corrida (mesmo padrão do GigU):
        // quanto por km, quanto por hora e o que sobra no bolso.
        val br = Locale("pt", "BR")
        card.addView(
            makeMetricRow(
                Triple("R$/KM", String.format(br, "R$ %.2f", ride.earningsPerKm), accent),
                Triple("R$/HORA", String.format(br, "R$ %.0f", ride.earningsPerHour), accent),
                Triple(
                    "LÍQUIDO",
                    ride.formattedNetProfit,
                    if (ride.netProfit >= 0) Color.parseColor("#16A34A") else Color.parseColor("#DC2626")
                )
            )
        )

        // Linha secundária: tempo, distância, embarque e nota do passageiro.
        val details = buildString {
            append(ride.formattedDuration)
            append("  ·  ")
            append(ride.formattedDistance)
            if (ride.pickupDistanceKm > 0.0) {
                append("  ·  embarque ")
                append(String.format(br, "%.1f km", ride.pickupDistanceKm))
            }
            if (ride.passengerRating > 0.0) {
                append("  ·  ")
                append(ride.formattedPassengerRating)
            }
        }
        card.addView(makeText(details, 10f, Color.parseColor("#4B5563")).apply {
            setPadding(0, dp(3), 0, 0)
        })

        // Recomendação em uma linha — o “semáforo” de decisão.
        card.addView(makeText(
            "${ride.profitabilityLevel.label.uppercase()} · ${ride.profitabilityLevel.description}",
            9f, accent, bold = true
        ).apply { setPadding(0, dp(4), 0, 0) })

        // Ações reais
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, 0)
        }
        val reject = makeOverlayButton("Recusar", Color.parseColor("#F3F4F6"), Color.parseColor("#111827")) {
            respondToOffer(accept = false)
        }
        reject.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            .apply { marginEnd = dp(8) }
        val accept = makeOverlayButton("Aceitar", Color.parseColor("#0B0B0B"), Color.WHITE) {
            respondToOffer(accept = true)
        }
        accept.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        actions.addView(reject)
        actions.addView(accept)
        card.addView(actions)

        val lp = WindowManager.LayoutParams(
            cardWidth, ViewGroup.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (screenWidth - cardWidth) / 2
            y = statusBarHeight() + dp(4)
        }

        attachDrag(handle, card)

        startAsForeground()
        runCatching { windowManager?.addView(card, lp) }
            .onFailure { e: Throwable -> logE("Falha ao adicionar overlay", e as? Exception) }
            .onSuccess {
                overlayView = card
                params = lp
                logI("Overlay exibido com sucesso")
                updateOverlayGeometry(card)
                scheduleAutoHide(card)
            }
    }

    /** Agenda o fechamento do card e atualiza o contador do cabeçalho. */
    private fun scheduleAutoHide(card: View) {
        autoHideRunnable?.let { uiHandler.removeCallbacks(it) }
        var remaining = AUTO_HIDE_SECONDS
        countdownLabel?.text = "Oc. ${remaining}s"
        val runnable = object : Runnable {
            override fun run() {
                if (overlayView !== card) return
                remaining--
                if (remaining <= 0) {
                    hideOverlay()
                    return
                }
                countdownLabel?.text = "Oc. ${remaining}s"
                uiHandler.postDelayed(this, 1000L)
            }
        }
        autoHideRunnable = runnable
        uiHandler.postDelayed(runnable, 1000L)
    }

    /**
     * Esconde o overlay antes de agir. Isso é essencial: o card pode cobrir o
     * botão real do Uber/99 e o toque por coordenadas acabaria acertando o
     * próprio MMRota. Depois tenta duas vezes, com um pequeno intervalo.
     */
    private fun respondToOffer(accept: Boolean) {
        val ride = currentRide
        hideOverlay()
        if (!OfferActionBridge.isAvailable()) {
            finishResponse(ride, accept, clicked = false)
            return
        }
        attemptAction(ride, accept, attempt = 0)
    }

    /**
     * Tenta responder até ter as coordenadas reais do botão. Cada falha pede
     * uma leitura imediata da tela (o OCR leva ~200-400 ms), em vez de tocar
     * num ponto estimado — que no Uber caía no botão Aceitar.
     */
    private fun attemptAction(ride: RideOffer?, accept: Boolean, attempt: Int) {
        uiHandler.postDelayed({
            if (tryAction(accept)) {
                finishResponse(ride, accept, clicked = true)
                return@postDelayed
            }
            if (attempt >= MAX_ACTION_ATTEMPTS) {
                finishResponse(ride, accept, clicked = false)
                return@postDelayed
            }
            attemptAction(ride, accept, attempt + 1)
        }, if (attempt == 0) 120L else 220L)
    }

    private fun tryAction(accept: Boolean): Boolean = runCatching {
        if (accept) OfferActionBridge.accept() else OfferActionBridge.reject()
    }.getOrDefault(false)

    private fun finishResponse(ride: RideOffer?, accept: Boolean, clicked: Boolean) {
        if (ride != null) {
            if (clicked) OfferProcessor.markAction(ride.id, accept)
            // Fecha a notificação da oferta assim que o motorista responde no
            // card, mesmo quando o toque no app da plataforma falhou.
            runCatching { NotificationService(this).cancelRideNotification(ride.id) }
        }
        val message = when {
            clicked && accept -> "Aceite enviado ao app"
            clicked -> "Recusa enviada ao app"
            else -> "Não consegui responder. Responda no app da plataforma."
        }
        logI("Resposta $accept: clicked=$clicked ride=${ride?.id?.take(8)}")
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        // Não abre mais o MMRota sozinho: antes o fallback trocava de app no
        // meio da oferta e atrapalhava a resposta no Uber/99.
    }

    // ── Card diagnóstico ──────────────────────────────────────────

    private fun showDiagnosticCard() {
        hideOverlay()
        isVisible = true
        val d = density
        fun dp(v: Int) = (v * d).toInt()

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#DD1A1A2E"))
                setStroke(dp(1), Color.parseColor("#7C4DFF"))
            }
        }

        // Título
        card.addView(makeLabel("🔍 Diagnóstico MMRota", 14f, Color.parseColor("#B39DDB"), dp(0), dp(0), dp(0), dp(4)))

        // Acessibilidade
        val accActive = isAccessibilityServiceEnabled(this)
        card.addView(makeStatusRow("Serviço de acessibilidade", if (accActive) "✅ Ativo" else "❌ Inativo", if (accActive) Color.GREEN else Color.RED))

        // Permissões
        val bgDraw = Settings.canDrawOverlays(this)
        card.addView(makeStatusRow("Sobreposição (overlay)", if (bgDraw) "✅ Liberado" else "❌ Pendente", if (bgDraw) Color.GREEN else Color.YELLOW))

        // Última leitura: mostra o que o leitor viu por último (janela + trecho do texto).
        val lastRead = com.mmrota.service.DiagLog.lastSnapshot
        card.addView(makeLabel(
            if (lastRead.isBlank()) "Última leitura: nenhuma ainda" else "Última leitura:\n${lastRead.take(220)}",
            10f, Color.parseColor("#BBBBBB"), 0, 4, 0, 4
        ))

        // Botões de ação
        card.addView(makeActionButton("Abrir configurações de acessibilidade", bgColor = Color.parseColor("#1565C0")) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })
        card.addView(makeActionButton("Abrir configurações de sobreposição", bgColor = Color.parseColor("#1565C0")) {
            startActivity(Intent("android.settings.ACTION_MANAGE_OVERLAY_SETTINGS", Uri.parse("package:$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })

        // Compartilhar o log do leitor: é assim que dá para diagnosticar sem PC.
        card.addView(makeActionButton("Compartilhar log de leitura", bgColor = Color.parseColor("#2E7D32")) {
            val log = DiagLog.read()
            if (log.isBlank()) {
                Toast.makeText(this, "Ainda não há leitura registrada", Toast.LENGTH_SHORT).show()
                return@makeActionButton
            }
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "MMRota • log do leitor de ofertas")
                putExtra(Intent.EXTRA_TEXT, log)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(Intent.createChooser(send, "Compartilhar log").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })
        card.addView(makeActionButton("Fechar", bgColor = Color.parseColor("#E53935")) { hideOverlay() })

        // Layout params
        val lp = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(12); y = dp(200) }

        runCatching { windowManager?.addView(card, lp) }
            .onSuccess { overlayView = card; params = lp; startAsForeground() }
    }

    // ── Helpers de UI ─────────────────────────────────────────────

    private fun makeText(text: String, sizeSp: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            setTextColor(color)
            textSize = sizeSp
            if (bold) setTypeface(null, Typeface.BOLD)
        }

    private fun rounded(color: Int, radiusPx: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radiusPx
        }

    private fun makePlatformBadge(text: String, bgColor: Int, sizePx: Int): TextView =
        TextView(this).apply {
            this.text = if (text.length <= 2) text else text.take(1).uppercase()
            setTextColor(Color.WHITE)
            textSize = if (this.text.length > 1) 12f else 17f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(bgColor)
            }
            layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
        }

    private fun makeCloseButton(): TextView =
        TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#9CA3AF"))
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(2), dp(2), dp(2))
            setOnClickListener { hideOverlay() }
        }

    /** Linha com métricas lado a lado (rótulo pequeno em cima, valor embaixo). */
    private fun makeMetricRow(vararg cells: Triple<String, String, Int>): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, 0)
            cells.forEachIndexed { index, cell ->
                addView(LinearLayout(this@RideOverlayService).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        .apply { marginEnd = if (index < cells.lastIndex) dp(6) else 0 }
                    addView(makeText(cell.first, 8f, Color.parseColor("#9CA3AF"), bold = true))
                    addView(makeText(cell.second, 14f, cell.third, bold = true).apply {
                        setPadding(0, dp(1), 0, 0)
                    })
                })
            }
        }

    private fun makeDetailRow(vararg items: Pair<String, String>): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
            items.forEach { (label, value) ->
                addView(LinearLayout(this@RideOverlayService).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    addView(makeText(label, 8.5f, Color.parseColor("#9CA3AF"), bold = true))
                    addView(makeText(value, 15f, Color.parseColor("#111827"), bold = true).apply {
                        setPadding(0, dp(2), 0, 0)
                    })
                })
            }
        }

    private fun makeOverlayButton(
        text: String,
        bgColor: Int,
        textColor: Int,
        onClick: () -> Unit
    ): TextView =
        TextView(this).apply {
            this.text = text
            setTextColor(textColor)
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(bgColor)
            }
            setOnClickListener { onClick() }
        }

    private fun makeLabel(text: String, sizeSp: Float, color: Int, padL: Int, padT: Int, padR: Int, padB: Int): TextView =
        TextView(this).apply {
            this.text = text; setTextColor(color)
            textSize = sizeSp
            setPadding(dp(padL), dp(padT), dp(padR), dp(padB))
        }

    private fun makeValue(text: String, sizeSp: Float, color: Int, padL: Int, padT: Int, padR: Int, padB: Int): TextView =
        TextView(this).apply {
            this.text = text; setTextColor(color)
            textSize = sizeSp; setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            gravity = Gravity.CENTER
            setPadding(dp(padL), dp(padT), dp(padR), dp(padB))
        }

    private fun makeXButton(onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = "✕"; setTextColor(Color.parseColor("#99FFFFFF")); textSize = 16f
            setPadding(dp(8), dp(0), dp(0), dp(0)); gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { onClick() }
        }

    private fun makeDiagButton(): TextView =
        TextView(this).apply {
            text = "⚙ Diagnóstico"; setTextColor(Color.parseColor("#90CAF9")); textSize = 11f
            setPadding(dp(0), dp(4), dp(0), dp(0))
            setOnClickListener {
                startService(Intent(this@RideOverlayService, RideOverlayService::class.java).apply { action = ACTION_DIAGNOSTIC })
            }
        }

    private fun makeStatusRow(label: String, status: String, statusColor: Int): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(makeLabel(label, 12f, Color.WHITE, 0, 2, 0, 2))
            addView(makeLabel(status, 12f, statusColor, 0, 2, 0, 2))
        }

    private fun makeActionButton(text: String, bgColor: Int = Color.parseColor("#3700B3"), onClick: () -> Unit): TextView =
        TextView(this).apply {
            this.text = text; setTextColor(Color.WHITE); textSize = 13f; setTypeface(null, Typeface.BOLD)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundDrawable(GradientDrawable().apply { cornerRadius = dp(8).toFloat(); setColor(bgColor) })
            setOnClickListener { onClick() }
        }

    private fun makePill(text: String, bgColor: Int, textColor: Int = Color.WHITE): TextView =
        TextView(this).apply {
            this.text = text
            textSize = 10f
            setTextColor(textColor)
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(9), dp(4), dp(9), dp(4))
            background = GradientDrawable().apply {
                cornerRadius = dp(50).toFloat()
                setColor(bgColor)
            }
        }

    private fun makePillSpace(): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(6), 1)
    }

    private fun makePillButton(text: String, bgColor: Int, onClick: () -> Unit): TextView =
        TextView(this).apply {
            this.text = text
            textSize = 11f
            setTextColor(Color.parseColor("#07110D"))
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(bgColor)
            }
            setOnClickListener { onClick() }
        }

    private fun makeMetric(label: String, value: String, valueColor: Int): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addView(makeLabel(label, 8f, Color.parseColor("#7F8C99"), 0, 0, 0, 0))
            addView(makeLabel(value, 13f, valueColor, 0, dp(1), 0, 0).apply {
                setTypeface(null, Typeface.BOLD)
            })
        }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or (alpha shl 24)

    private fun attachDrag(handle: View, card: View) {
        handle.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    params?.let { p ->
                        initialX = p.x
                        initialY = p.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params?.let { p ->
                        p.x = initialX + (event.rawX - initialTouchX).toInt()
                        p.y = initialY + (event.rawY - initialTouchY).toInt()
                        windowManager?.updateViewLayout(card, p)
                        updateOverlayGeometry(card)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> true
                else -> true
            }
        }
    }

    private fun statusBarHeight(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dp(24)
    }

    private fun updateOverlayGeometry(view: View) {
        view.post {
            val location = IntArray(2)
            runCatching { view.getLocationOnScreen(location) }
            if (location[1] > 0) {
                OverlayGeometry.update(location[1], location[1] + view.height)
            }
        }
    }

    private fun openApp() {
        hideOverlay()
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        )
    }

    private fun dp(v: Int) = (v * density).toInt()

    private fun isAccessibilityServiceEnabled(ctx: Context): Boolean {
        val pkg = "${ctx.packageName}/${com.mmrota.service.OfferAccessibilityService::class.java.name}"
        val enabled = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabled.split(":").any { it.equals(pkg, ignoreCase = true) }
    }

    // ── Remover overlay ───────────────────────────────────────────

    private fun hideOverlay() {
        logI("hideOverlay")
        autoHideRunnable?.let { uiHandler.removeCallbacks(it) }
        autoHideRunnable = null
        countdownLabel = null
        overlayView?.let { try { windowManager?.removeView(it) } catch (_: Exception) {} }
        suppressedUntil = System.currentTimeMillis() + SUPPRESS_WINDOW_MS
        overlayView = null; params = null; currentRide = null; isVisible = false
        try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Exception) {}
    }

    private fun isOverlayPermissionGranted() = Settings.canDrawOverlays(this)

    /**
     * targetSdk 34 recusa startForeground() sem tipo — o SO lança
     * MissingForegroundServiceTypeException e o serviço perde o status de foreground
     * (morre em background, overlay desaparece). Overlay se declara como specialUse.
     */
    private fun startAsForeground() {
        val notification = buildForegroundNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            logW("Falha startForeground: ${e.message}")
        }
    }

    private fun logI(msg: String) = Log.i(TAG, msg)
    private fun logW(msg: String) = Log.w(TAG, msg)
    private fun logE(msg: String, e: Exception? = null) {
        if (e != null) Log.e(TAG, msg, e) else Log.e(TAG, msg)
    }

    companion object {
        /** ~1,7 s no pior caso, aguardando as coordenadas reais dos botões. */
        private const val MAX_ACTION_ATTEMPTS = 8
        private const val ACTION_SHOW = "show_overlay"
        private const val ACTION_HIDE = "hide_overlay"
        private const val ACTION_ACCEPT = "accept_offer"
        private const val ACTION_REJECT = "reject_offer"
        private const val ACTION_DIAGNOSTIC = "show_diagnostic"
        private const val EXTRA_RIDE = "ride"
        /** Janela transitória contra bursts da mesma oferta (a11y + ViewModel + tela). */
        private const val DEDUPE_WINDOW_MS = 30_000L
        /** Janela persistente após qualquer hide (resposta ou auto-hide). */
        private const val SUPPRESS_WINDOW_MS = 60_000L
        private const val AUTO_HIDE_SECONDS = 25

        var initialX = 0; var initialY = 0; var initialTouchX = 0f; var initialTouchY = 0f

        /** Mostra um overlay flutuante com os dados da oferta. */
        fun show(ctx: Context, ride: RideOffer) {
            ctx.startForegroundService(Intent(ctx, RideOverlayService::class.java).apply {
                action = ACTION_SHOW
                putExtra(EXTRA_RIDE, Json.encodeToString(RideOffer.serializer(), ride))
            })
        }

        /** Abre o card de diagnóstico. */
        fun showDiagnostic(ctx: Context) {
            ctx.startForegroundService(Intent(ctx, RideOverlayService::class.java).apply { action = ACTION_DIAGNOSTIC })
        }

        fun hide(ctx: Context) {
            ctx.startForegroundService(Intent(ctx, RideOverlayService::class.java).apply { action = ACTION_HIDE })
        }
    }
}
