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
        instance = this
        createNotificationChannel()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        hideOverlay()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    /**
     * Chamado quando o motorista respondeu no app da plataforma: o card já
     * cumpriu o papel, então some na hora (e avisa o que foi registrado).
     */
    fun onObservedDecision(accepted: Boolean) {
        uiHandler.post {
            if (!isVisible) return@post
            hideOverlay()
            Toast.makeText(
                this,
                if (accepted) "✅ Aceite registrado" else "✅ Recusa registrada",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SHOW -> {
                val json = intent.getStringExtra(EXTRA_RIDE)
                json?.let { Json.decodeFromString(RideOffer.serializer(), it) }
                    ?.also { showOverlay(it) }
            }
            ACTION_DIAGNOSTIC -> showDiagnosticCard()
            ACTION_HIDE -> hideOverlay()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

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

    // ── Overlay principal (oferta) ────────────────────────────────

    /**
     * Card montado uma única vez e reaproveitado. Antes cada oferta criava
     * ~30 views novas (~380 ms entre detectar e aparecer na tela).
     */
    private var card: OfferCardView? = null
    private var cardAttached = false

    private fun showOverlay(ride: RideOffer) {
        val arrival = System.currentTimeMillis()
        logI("showOverlay: ${ride.platform.label} R$ ${"%.2f".format(ride.estimatedEarnings)} overlayPerm=${isOverlayPermissionGranted()}")
        if (!isOverlayPermissionGranted()) {
            logW("Permissão de overlay não concedida")
            Toast.makeText(this, "Conceda permissão de sobreposição nas Configurações", Toast.LENGTH_LONG).show()
            return
        }
        // Dedupe: a mesma oferta chega pelo serviço de acessibilidade, pelo
        // ViewModel e pela tela. Sem isso o card pisca e o auto-hide reinicia.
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
        currentRide = ride
        isVisible = true

        val d = density
        fun dp(v: Int) = (v * d).toInt()
        val screenWidth = resources.displayMetrics.widthPixels
        val cardWidth = minOf(screenWidth - dp(16), dp(400)).coerceAtLeast(dp(280))

        val holder = card ?: OfferCardView(this).also { card = it }
        holder.onClose = { hideOverlay() }
        holder.bind(ride)
        countdownLabel = holder.countdown
        val boundAt = System.currentTimeMillis()

        val lp = params ?: WindowManager.LayoutParams(
            cardWidth, ViewGroup.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }
        lp.width = cardWidth
        lp.x = (screenWidth - cardWidth) / 2
        // Não no topo: a notificação da plataforma (heads-up) cai exatamente ali
        // e cobria o valor. O meio-alto fica livre entre a notificação e o
        // cartão de oferta do app, e o driver ainda arrasta pelo handle.
        val screenHeight = resources.displayMetrics.heightPixels
        lp.y = maxOf(statusBarHeight() + dp(8), (screenHeight * 0.27f).toInt())

        attachDrag(holder.handle, holder.root)
        startAsForeground()

        val view = holder.root
        if (cardAttached && overlayView === view) {
            runCatching { windowManager?.updateViewLayout(view, lp) }
            holder.animateIn()
        } else {
            overlayView?.let { runCatching { windowManager?.removeView(it) } }
            cardAttached = false
            runCatching { windowManager?.addView(view, lp) }
                .onFailure { e -> logE("Falha ao adicionar overlay", e as? Exception) }
                .onSuccess {
                    cardAttached = true
                    holder.animateIn()
                }
        }
        overlayView = view
        params = lp

        val shownAt = System.currentTimeMillis()
        // Este log é a medida do atraso: da leitura da oferta até o card na tela.
        logI(
            "Overlay exibido · leitura→card ${shownAt - ride.timestamp} ms " +
                "(fila ${arrival - ride.timestamp} ms, bind ${boundAt - arrival} ms, janela ${shownAt - boundAt} ms)"
        )
        updateOverlayGeometry(view)
        scheduleAutoHide(view)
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
        // O card fica montado (só desanexado) para a próxima oferta aparecer rápido.
        cardAttached = false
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
        private const val ACTION_SHOW = "show_overlay"
        private const val ACTION_HIDE = "hide_overlay"
        private const val ACTION_DIAGNOSTIC = "show_diagnostic"
        private const val EXTRA_RIDE = "ride"
        /** Janela transitória contra bursts da mesma oferta (a11y + ViewModel + tela). */
        private const val DEDUPE_WINDOW_MS = 30_000L
        /** Janela persistente após qualquer hide (resposta ou auto-hide). */
        private const val SUPPRESS_WINDOW_MS = 60_000L
        private const val AUTO_HIDE_SECONDS = 25

        var initialX = 0; var initialY = 0; var initialTouchX = 0f; var initialTouchY = 0f

        /** Instância viva do serviço: evita o custo de subir o serviço a cada oferta. */
        @Volatile
        private var instance: RideOverlayService? = null

        /** Mostra um overlay flutuante com os dados da oferta. */
        fun show(ctx: Context, ride: RideOffer) {
            val live = instance
            if (live != null) {
                live.uiHandler.post { live.showOverlay(ride) }
                return
            }
            ctx.startForegroundService(Intent(ctx, RideOverlayService::class.java).apply {
                action = ACTION_SHOW
                putExtra(EXTRA_RIDE, Json.encodeToString(RideOffer.serializer(), ride))
            })
        }

        /** Avisa o card que o motorista já decidiu no app da plataforma. */
        fun notifyDecision(accepted: Boolean) {
            instance?.onObservedDecision(accepted)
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
