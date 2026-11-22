package com.mmrota.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.content.Context
import android.content.Intent
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.mmrota.data.model.Platform
import com.mmrota.data.model.UserSettings
import com.mmrota.data.model.RideOffer
import com.mmrota.service.OverlayGeometry

/**
 * Leitor de ofertas de corrida via AccessibilityService.
 *
 * Estratégia de captura (ver PLANO.md):
 * 1. Escuta eventos de janela e de conteúdo dos apps de motorista conhecidos.
 * 2. A cada evento relevante varre **todas as janelas** (`windows`), não apenas a
 *    janela ativa. Isso é o que permite ler o cartão de oferta do Uber/99 mesmo
 *    quando o motorista está no Waze/Maps e o cartão aparece em janela flutuante.
 * 3. Agrupa o texto por plataforma e tenta o parse uma única vez por plataforma.
 * 4. Deduplica por assinatura de conteúdo.
 *
 * Todo log é assíncrono ([DiagLog]); nada de I/O no caminho quente.
 */
class OfferAccessibilityService : AccessibilityService() {

    private val TAG = "MMRotaAccess"

    private var lastScanAt = 0L
    private var lastSignature = ""
    private var lastEmitAt = 0L
    private var lastForegroundPackage = ""
    private var retryRunnable: Runnable? = null
    private var retryCount = 0
    private var lastOfferPlatformId: String? = null


    /**
     * Assinatura do cartão que está na tela agora, por plataforma.
     *
     * Só é liberada quando a oferta é resolvida (aceita, recusada ou expirada).
     * Antes ela era apagada quando o cartão "sumia" da árvore — e o card do
     * próprio MMRota cobre a tela do app da plataforma, o que fazia a mesma
     * oferta ser lida e registrada de novo alguns segundos depois.
     */
    private val lastSignatures = HashMap<String, Pair<String, Long>>()

    private val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.Builder().build())
    private var isOcrRunning = false
    private var lastOcrAt = 0L
    private var lastOcrText = ""
    private var lastOcrTextAt = 0L
    private val ocrHandler = Handler(Looper.getMainLooper())
    /** Executor do OCR: mantém captura/reconhecimento fora da thread principal. */
    private val ocrExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()

    // ── Ciclo de vida ─────────────────────────────────────────────

    override fun onServiceConnected() {
        super.onServiceConnected()
        DiagLog.attach(filesDir)
        OfferActionBridge.register(this)
        instance = this

        OverlayGeometry.init(applicationContext)

        // Reforça as flags em runtime: OEMs costumam ignorar parte do XML.
        serviceInfo = (serviceInfo ?: AccessibilityServiceInfo()).apply {
            eventTypes = eventTypes or
                AccessibilityEvent.TYPE_WINDOWS_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
                // Sem TYPE_VIEW_CLICKED não dá para observar em qual botão o
                // motorista tocou no app da plataforma (aceite/recusa).
                AccessibilityEvent.TYPE_VIEW_CLICKED
            flags = flags or
                AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
            notificationTimeout = NOTIFICATION_TIMEOUT_MS
        }

        DiagLog.i(TAG, "🔌 Serviço conectado (pkg=${packageName})")
        DiagLog.i(TAG, "   flags=${serviceInfo?.flags} eventTypes=${serviceInfo?.eventTypes}")
        DiagLog.i(TAG, "   Pacotes monitorados: ${OfferParser.monitoredPackages().joinToString()}")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        DiagLog.i(TAG, "🔌 Serviço desconectado")
        OfferActionBridge.unregister(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        OfferActionBridge.unregister(this)
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onInterrupt() {
        DiagLog.w(TAG, "❌ onInterrupt chamado")
    }

    // ── Eventos ───────────────────────────────────────────────────

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString().orEmpty()
        val platform = OfferParser.platformFor(pkg)
        val isWindowEvent = event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && pkg.isNotEmpty()) {
            lastForegroundPackage = pkg
        }

        // Ignora eventos de pacotes irrelevantes, exceto mudanças de janela
        // (a oferta pode ter surgido numa janela flutuante de outro pacote).
        if (platform == null && !isWindowEvent) return

        // O motorista decidiu no app da plataforma: o MMRota só observa o toque
        // e registra o que ele escolheu — não clica em nada.
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED && platform != null) {
            observeDecision(event, platform)
        }

        val now = System.currentTimeMillis()
        // Com a oferta já na tela o app não precisa varrer a árvore 10x/s — o
        // Uber repinta o mapa o tempo todo e cada varredura custa caro.
        val throttle = if (now - lastEmitAt < OFFER_HOLD_MS) {
            QUIET_SCAN_THROTTLE_MS
        } else {
            SCAN_THROTTLE_MS
        }
        if (now - lastScanAt < throttle) return
        lastScanAt = now

        if (platform != null) {
            DiagLog.i(TAG, "📡 ${eventName(event.eventType)} pkg=$pkg")
        }

        // Caminho rápido: se o evento traz a fonte, tenta ela antes de varrer tudo.
        val sourceOffer = platform?.let { p ->
            event.source?.let { src -> tryParse(collectFrom(src), p, "event.source") }
        }
        val parsed = sourceOffer != null || scanAllWindows()
        if (!parsed && platform != null) scheduleRetryScan()
    }

    /**
     * Lê o texto do controle que o motorista tocou no app da plataforma e, se
     * for aceitar/recusar, avisa o [OfferProcessor]. Funciona para o botão de
     * aceite e para o “X” quando ele tem descrição acessível.
     */
    private fun observeDecision(event: AccessibilityEvent, platform: Platform) {
        val text = buildString {
            event.text?.joinToString(" ")?.let { append(it) }
            event.contentDescription?.let { append(' ').append(it) }
        }
        val compact = OfferParser.compact(text)
        if (compact.isEmpty()) return
        val accepted = ACCEPT_TOKENS.any { compact.contains(it) }
        val rejected = REJECT_TOKENS.any { compact.contains(it) }
        if (!accepted && !rejected) return
        DiagLog.i(
            TAG,
            "👁 toque no app: ${if (accepted) "ACEITAR" else "RECUSAR"} " +
                "('${text.trim().take(32)}', ${platform.label})"
        )
        OfferProcessor.recordOutcome(platform, accepted)
    }

    /**
     * Varre todas as janelas visíveis e agrupa o texto por plataforma.
     *
     * Agrupar evita perder ofertas cujo texto está dividido entre a janela do app e
     * uma janela flutuante da mesma plataforma.
     */
    private fun scanAllWindows(): Boolean {
        val textsByPlatform = LinkedHashMap<Platform, MutableSet<String>>()
        val roots = ArrayList<AccessibilityNodeInfo>(4)
        val windowDump = StringBuilder()

        val windows = try { windows } catch (e: Exception) { null }
        windows?.forEach { w ->
            val root = try { w.root } catch (e: Exception) { null } ?: return@forEach
            roots.add(root)
        }
        // Alguns aparelhos não retornam `windows`; usa a janela ativa como fallback.
        if (roots.isEmpty()) rootInActiveWindow?.let { roots.add(it) }
        DiagLog.i(TAG, "🔎 scan foco=${lastForegroundPackage.ifEmpty { "?" }} janelas=${roots.size}")

        for (root in roots) {
            val pkg = root.packageName?.toString().orEmpty()
            if (pkg == packageName) continue // ignora nossas próprias janelas/overlay
            val platform = OfferParser.platformFor(pkg)
            val bounds = Rect()
            runCatching { root.getBoundsInScreen(bounds) }
            windowDump.append(
                "[window pkg=$pkg platform=${platform?.id ?: "-"} bounds=${bounds.toShortString()}]\n"
            )
            if (platform == null) {
                // Janela flutuante de pacote não mapeado (cartão do Uber sobre o
                // Waze): só vale a pena ler quando a navegação está em foco —
                // evita varrer a árvore do launcher a cada evento.
                if (lastForegroundPackage !in navigationPackages) continue
                val unknown = LinkedHashSet<String>()
                collectTexts(root, unknown, depth = 0, budget = intArrayOf(MAX_NODES_PER_SCAN))
                val joined = unknown.joinToString(" ")
                val inferred = OfferParser.platformFromText(joined)
                val signals = OfferParser.signals(joined)
                if (inferred != null && signals.hasValue && signals.hasOfferButtonLike &&
                    (signals.hasDistance || signals.hasDuration)
                ) {
                    textsByPlatform.getOrPut(inferred) { LinkedHashSet() }.addAll(unknown)
                    windowDump.append("  -> inferida ${inferred.id} pelo texto\n")
                }
                continue
            }

            val texts = textsByPlatform.getOrPut(platform) { LinkedHashSet() }
            collectTexts(root, texts, depth = 0, budget = intArrayOf(MAX_NODES_PER_SCAN))
            windowDump.append("  textos=${texts.size}\n")
            // Não capturamos mais coordenadas de botões: o MMRota não toca no
            // app da plataforma. Essa segunda varredura da árvore só custava tempo.
        }

        if (textsByPlatform.isEmpty()) {
            DiagLog.snapshot("Nenhuma janela de plataforma encontrada.\n$windowDump")
            triggerOcrFallback()
            return false
        }

        var parsedAny = false
        for ((platform, texts) in textsByPlatform) {
            val joined = texts.joinToString(" ")
            DiagLog.snapshot(
                "pkg-alvo=${platform.id} janelas:\n$windowDump" +
                    "textos=${texts.size} únicos\n---\n${trimmed(joined, 1200)}"
            )
            if (!OfferParser.isLikelyOffer(joined)) {
                DiagLog.i(TAG, "⏭ [${platform.label}] texto não parece oferta (${texts.size} textos)")
                // A assinatura NÃO é liberada aqui: com o card do MMRota na tela,
                // a árvore do app da plataforma fica ilegível e a mesma oferta
                // seria registrada de novo. Quem libera é clearDedupe(), chamado
                // quando a oferta é decidida.
                continue
            }
            if (tryParse(texts, platform, "windows") != null) parsedAny = true
        }
        if (!parsedAny) triggerOcrFallback()
        return parsedAny
    }

    /**
     * Agenda uma segunda varredura quando o cartão ainda estava carregando.
     * Isso resolve as ofertas que aparecem sem valor/km no primeiro evento.
     */
    private fun scheduleRetryScan() {
        if (retryRunnable != null) return
        retryCount = 0
        scheduleNextRetry(0L)
    }

    /**
     * Nova tentativa rápida (200 ms). Se a árvore ainda não tiver o cartão,
     * dispara um screenshot na hora — o loop da captura de tela é só vigia.
     */
    private fun scheduleNextRetry(delay: Long) {
        val runnable = Runnable {
            retryRunnable = null
            if (scanAllWindows()) return@Runnable
            triggerOcrFallback()
            retryCount++
            if (retryCount < MAX_RETRY_SCANS) scheduleNextRetry(RETRY_SCAN_MS)
        }
        retryRunnable = runnable
        ocrHandler.postDelayed(runnable, delay)
    }

    /**
     * Leitura imediata pedida de fora (notificação de plataforma chegou).
     * O cartão costuma aparecer no mesmo instante, então não esperamos evento.
     */
    fun requestImmediateScan() {
        ocrHandler.post {
            lastScanAt = 0
            retryCount = 0
            if (!scanAllWindows()) {
                triggerOcrFallback()
                scheduleRetryScan()
            }
        }
    }

    // ── Parse + dedupe ────────────────────────────────────────────

    private fun tryParse(
        texts: Collection<String>,
        platform: Platform,
        origin: String
    ): RideOffer? {
        val joined = texts.joinToString(" ")
        if (joined.isBlank()) return null
        if (!OfferParser.isLikelyOffer(joined)) return null
        // O cartão prévio de corrida não contém botão aceitar/recusar visível —
        // só aparece DEPOIS que o motorista clica em aceitar. Portanto exigimos
        // km+min+R$ (score≥3) quando não há ação no texto, mas permitimos aceitação
        // com apenas km+R$ ou min+R$ se a plataforma for conhecida (Uber/99).
        val signals = OfferParser.signals(joined)
        // Veto antecipado: tela de viagem em andamento também tem R$ + km + min.
        if (OfferParser.isActiveTripScreen(joined)) {
            DiagLog.i(TAG, "⏭ [$origin/${platform.label}] viagem em andamento — não é oferta")
            // Viagem começou: se havia uma oferta em aberto dessa plataforma, o
            // motorista aceitou no app dele. É assim que o aceite é registrado
            // quando o toque não é capturado como evento de clique.
            OfferProcessor.recordAcceptedByTrip(platform)
            return null
        }
        val hasAction = signals.hasAction
        val ctx = signals.hasDistance && signals.hasDuration
        val strongEnough = if (hasAction) {
            signals.score >= 2
        } else if (ctx) {
            // Distância E duração presentes = cartão pós-aceite do driver
            signals.score >= 2
        } else if (signals.hasBrand) {
            // Plataforma conhecida (Uber/99/inDrive/Bolt): basta um sinal estrutural + marca
            (signals.hasDistance || signals.hasDuration) && signals.score >= 1
        } else {
            false
        }
        if (!strongEnough) {
            DiagLog.i(
                TAG,
                "⏭ [$origin/${platform.label}] baixa confiança " +
                    "(score=${signals.score}, ação=${hasAction}, km=${signals.hasDistance}, " +
                    "min=${signals.hasDuration}, nota=${signals.hasRating})"
            )
            return null
        }

        val offer = OfferParser.parse(joined, platform) ?: run {
            DiagLog.w(TAG, "❌ Parser não extraiu oferta [$origin/${platform.label}]")
            return null
        }

        val sig = "${platform.id}|${"%.2f".format(offer.estimatedEarnings)}|${"%.1f".format(offer.distanceKm)}"
        val now = System.currentTimeMillis()
        // Enquanto o MESMO cartão está na tela, as varreduras repetidas são a
        // mesma oferta — não importa quanto tempo ele fique aberto. O registro
        // é apagado quando o cartão desaparece (scanAllWindows), então uma nova
        // oferta com os mesmos números volta a ser exibida.
        val firstSeen = lastSignatures[platform.id]
        val isSame = firstSeen?.first == sig && now - firstSeen.second < MAX_OFFER_LIFE_MS
        if (isSame) {
            DiagLog.i(TAG, "🔁 Oferta duplicada ignorada: $sig")
            return offer
        }
        lastSignatures[platform.id] = sig to now
        lastEmitAt = now
        lastOfferPlatformId = platform.id

        DiagLog.i(
            TAG,
            "🎯 OFERTA [$origin] ${platform.label} R$ ${"%.2f".format(offer.estimatedEarnings)} " +
                "${"%.1f".format(offer.distanceKm)}km ${offer.estimatedDurationMinutes}min " +
                "pickup=${"%.1f".format(offer.pickupDistanceKm)}km"
        )

        // Um único ponto de processamento: cálculo, banco, resumo, overlay,
        // notificação e publicação para a UI. Funciona com o app fechado.
        OfferProcessor.submit(offer, origin)
        return offer
    }

    // ── OCR de fallback (API 30+) ────────────────────────────────

    /**
     * O cartão de oferta fica na parte de baixo da tela. Cortar o topo evita
     * ler barra de status, notificações e o próprio overlay do MMRota.
     */
    private fun ocrCropTop(height: Int): Int {
        val overlayBottom = OverlayGeometry.bottomPx
        val top = if (overlayBottom in 1 until (height * 0.62f).toInt()) {
            overlayBottom + 8
        } else {
            (height * 0.22f).toInt()
        }
        return top.coerceIn(0, height / 2)
    }

    @SuppressLint("NewApi")
    private fun triggerOcrFallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        // OCR lê a tela inteira, sem saber de qual app veio. Rodar em qualquer app
        // (Instagram, WhatsApp, banco) gera falso positivo e gasto de bateria.
        // Só faz sentido quando o app em foco é um app de corrida ou um navegador —
        // cenário típico do cartão flutuante que não expõe texto na árvore.
        val active = rootInActiveWindow?.packageName?.toString().orEmpty()
        val fg = active.ifEmpty { lastForegroundPackage }
        val fgPlatform = OfferParser.platformFor(fg)
        if (fg == packageName || ignoredPackages.contains(fg)) {
            DiagLog.i(TAG, "📸 OCR ignorado (app em foco: ${fg.ifEmpty { "?" }})")
            return
        }
        // SystemUI entra na lista porque a notificação do Uber/99 pode estar na
        // gaveta. O texto do OCR ainda precisa conter a marca para virar oferta.
        if (fgPlatform == null && fg !in navigationPackages && fg != SYSTEM_UI_PACKAGE) {
            DiagLog.i(TAG, "📸 OCR ignorado (fora de app de corrida/navegação: $fg)")
            return
        }
        val now = System.currentTimeMillis()
        if (isOcrRunning || now - lastOcrAt < OCR_THROTTLE_MS) return
        // Oferta recém-lida na árvore: não vale gastar 250 ms de captura. Era
        // isso que atrasava o card — o OCR ocupava a thread principal.
        if (now - lastEmitAt < OCR_SKIP_AFTER_OFFER_MS) return
        lastOcrAt = now
        isOcrRunning = true
        DiagLog.i(TAG, "📸 OCR fallback iniciado (foco=$fg)")
        try {
            // Fora da thread principal: a captura + cópia do bitmap custavam
            // ~250 ms e seguravam o desenho do card.
            takeScreenshot(Display.DEFAULT_DISPLAY, ocrExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(result: ScreenshotResult) {
                        var cropped: Bitmap? = null
                        try {
                            val bitmap = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                            if (bitmap == null) { result.hardwareBuffer.close(); isOcrRunning = false; return }
                            val sw = bitmap.copy(Bitmap.Config.ARGB_8888, false)
                            bitmap.recycle(); result.hardwareBuffer.close()
                            if (sw == null) { isOcrRunning = false; return }
                            val cropTop = ocrCropTop(sw.height)
                            cropped = if (cropTop > 0) {
                                Bitmap.createBitmap(sw, 0, cropTop, sw.width, sw.height - cropTop).also { sw.recycle() }
                            } else {
                                sw
                            }
                            DiagLog.i(
                                TAG,
                                "📸 OCR frame ${cropped.width}x${cropped.height} " +
                                    "cropTop=$cropTop overlay=${OverlayGeometry.topPx}..${OverlayGeometry.bottomPx}"
                            )
                            val image = InputImage.fromBitmap(cropped, 0)
                            textRecognizer.process(image)
                                .addOnSuccessListener(ocrExecutor) { visionText ->
                                    cropped?.recycle()
                                    val lines = visionText.textBlocks.flatMap { it.lines.map { l -> l.text } }
                                    val joined = lines.joinToString(" ")
                                    val now = System.currentTimeMillis()
                                    DiagLog.snapshot("OCR: ${lines.size} linhas\n${joined.take(1000)}")

                                    // Se a máscara falhar e o overlay entrar no frame, descarta.
                                    if (joined.contains("MMRota") || joined.contains("resposta é enviada")) {
                                        DiagLog.i(TAG, "OCR: frame contém o próprio overlay — descartado")
                                        isOcrRunning = false
                                        return@addOnSuccessListener
                                    }
                                    if (joined == lastOcrText && now - lastOcrTextAt < 3000L) {
                                        DiagLog.i(TAG, "OCR: texto idêntico ao anterior — ignorado")
                                        isOcrRunning = false
                                        return@addOnSuccessListener
                                    }
                                    lastOcrText = joined
                                    lastOcrTextAt = now

                                    // O texto do OCR pode conter a marca. Se não contiver,
                                    // usa a plataforma do app em foco (ex.: Uber em primeiro plano).
                                    val platform = OfferParser.platformFromText(joined) ?: fgPlatform
                                    val signals = OfferParser.signals(joined)
                                    DiagLog.i(
                                        TAG,
                                        "OCR: ${lines.size} linhas, ${joined.length} chars, " +
                                            "score=${signals.score} ação=${signals.hasAction} " +
                                            "km=${signals.hasDistance} min=${signals.hasDuration} " +
                                            "nota=${signals.hasRating} plataforma=${platform?.id ?: "?"}"
                                    )
                                    if (platform == null) {
                                        DiagLog.w(TAG, "OCR: não foi possível inferir a plataforma")
                                    } else if (!OfferParser.isLikelyOffer(joined)) {
                                        DiagLog.i(TAG, "OCR: texto não parece oferta")
                                    } else if (tryParse(lines, platform, "ocr") == null) {
                                        DiagLog.i(TAG, "OCR: nenhuma oferta extraída (${platform.label})")
                                    }
                                    isOcrRunning = false
                                }
                                .addOnFailureListener(ocrExecutor) { e ->
                                    cropped?.recycle()
                                    DiagLog.w(TAG, "OCR falhou: ${e.message}")
                                    isOcrRunning = false
                                }
                        } finally {
                            // Não reciclar aqui: `textRecognizer.process()` é assíncrono e
                            // ainda lê o bitmap. Reciclar neste ponto fazia o ML Kit falhar
                            // com "Failed to run text recognizer" no aparelho real.
                            // O recycle acontece nos callbacks de sucesso/falha.
                            isOcrRunning = false
                        }
                    }
                    override fun onFailure(errorCode: Int) {
                        DiagLog.w(TAG, "Screenshot falhou: code=$errorCode")
                        isOcrRunning = false
                    }
                }
            )
        } catch (e: Exception) {
            DiagLog.w(TAG, "takeScreenshot erro: ${e.message}")
            isOcrRunning = false
        }
    }

    /** Pacote da janela ativa agora (mais confiável que o último evento). */
    fun activePackage(): String = runCatching {
        rootInActiveWindow?.packageName?.toString().orEmpty()
    }.getOrDefault("")

    /** Pacote realmente em foco, inclusive o próprio MMRota (para a captura de tela). */
    fun foregroundPackage(): String = lastForegroundPackage

    /**
     * Plataforma de um app de corrida visível agora (para a captura de tela).
     *
     * Olha todas as janelas antes do "último pacote em foco": com o cartão do
     * Uber flutuando sobre o Waze, o foco é o Waze e a leitura da tela ficava
     * sem plataforma — e era descartada.
     */
    fun foregroundPlatform(): Platform? {
        OfferParser.platformFor(lastForegroundPackage)?.let { return it }
        val visible = runCatching {
            windows?.firstNotNullOfOrNull { w ->
                w.root?.packageName?.toString()?.let { OfferParser.platformFor(it) }
            }
        }.getOrNull()
        if (visible != null) return visible
        return lastOfferPlatformId?.let { id -> Platform.values().firstOrNull { it.id == id } }
    }

    // ── Coleta de texto ───────────────────────────────────────────

    private fun collectFrom(node: AccessibilityNodeInfo): Set<String> {
        val out = LinkedHashSet<String>()
        collectTexts(node, out, depth = 0, budget = intArrayOf(MAX_NODES_PER_SCAN))
        return out
    }

    /** Coleta textos recursivamente com limite de profundidade e de nós. */
    private fun collectTexts(
        node: AccessibilityNodeInfo,
        out: MutableSet<String>,
        depth: Int,
        budget: IntArray
    ) {
        if (depth > MAX_DEPTH || budget[0] <= 0) return
        budget[0]--

        node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        node.hintText?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectTexts(child, out, depth + 1, budget)
        }
    }

    // ── Helpers ───────────────────────────────────────────────────

    private fun eventName(type: Int): String = when (type) {
        AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> "WINDOW_STATE"
        AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> "CONTENT"
        AccessibilityEvent.TYPE_WINDOWS_CHANGED -> "WINDOWS"
        AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> "TEXT"
        else -> "OTHER($type)"
    }

    private fun trimmed(s: String, maxLen: Int): String =
        if (s.length <= maxLen) s else "${s.take(maxLen)}…[${s.length} chars]"

    companion object {
        @Volatile
        private var instance: OfferAccessibilityService? = null

        /**
         * A oferta em tela foi decidida (ou expirou): o dedupe da plataforma
         * pode ser liberado, então a próxima oferta é registrada mesmo que
         * tenha o mesmo valor e a mesma distância.
         */
        fun clearDedupe(platform: Platform) {
            instance?.lastSignatures?.remove(platform.id)
        }

        /** Eventos do Uber são frequentes; 90 ms evita perder o cartão. */
        const val SCAN_THROTTLE_MS = 90L
        const val DEDUPE_WINDOW_MS = 15_000L
        /** Depois de emitir uma oferta, varre menos para poupar bateria. */
        /** Depois de ler uma oferta, não gasta captura de tela por este tempo. */
        private const val OCR_SKIP_AFTER_OFFER_MS = 6_000L
        /**
         * Um cartão de oferta real não fica mais que isto na tela. Passado o
         * prazo, valor+km iguais contam como oferta nova (o motorista pode
         * receber a mesma rota duas vezes).
         */
        private const val MAX_OFFER_LIFE_MS = 20_000L
        const val OFFER_HOLD_MS = 8_000L
        const val QUIET_SCAN_THROTTLE_MS = 700L

        /** Rótulos (sem acento/pontuação) que significam aceite/recusa no app. */
        private val ACCEPT_TOKENS = listOf(
            "aceitar", "aceite", "aceito", "accept", "confirmar", "confirm"
        )
        private val REJECT_TOKENS = listOf(
            "recusar", "recuso", "recusa", "declinar", "decline", "rejeitar", "naoaceitar", "cancelar"
        )
        /** O cartão leva ~300 ms para renderizar: 3 tentativas cobrem isso. */
        const val RETRY_SCAN_MS = 200L
        const val MAX_RETRY_SCANS = 3
        const val OCR_THROTTLE_MS = 350L
        const val SYSTEM_UI_PACKAGE = "com.android.systemui"

        const val NOTIFICATION_TIMEOUT_MS = 120L
        const val MAX_DEPTH = 60
        const val MAX_NODES_PER_SCAN = 4000

        /** Compatibilidade com o comportamento antigo exposto em testes/logs. */
        const val PARSE_THROTTLE_MS = SCAN_THROTTLE_MS

        /** Navegadores onde o cartão da oferta pode estar flutuando. */
        val navigationPackages = setOf(
            "com.waze",
            "com.google.android.apps.maps",
            "com.google.android.apps.navigation",
            "com.android.chrome",
            "ru.yandex.yandexnavi",
            "com.mapfactor.navigator",
            "com.sygic.aura"
        )

        /** Pacotes onde OCR de tela inteira só produz falso positivo (launcher, sistema, nós). */
        val ignoredPackages = setOf(
            "com.mmrota",
            "com.google.android.apps.nexuslauncher",
            "com.android.launcher3",
            "com.android.settings"
        )
    }
}
