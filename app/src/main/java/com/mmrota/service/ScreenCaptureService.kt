package com.mmrota.service

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.mmrota.R
import com.mmrota.ui.main.MainActivity
import java.text.Normalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Estado observável pela UI (a permissão de captura não sobrevive ao processo). */
object ScreenCaptureState {
    private val _active = MutableStateFlow(false)
    val active = _active.asStateFlow()
    internal fun set(value: Boolean) { _active.value = value }
}

/**
 * Leitura por MediaProjection (espelhamento da tela).
 *
 * É um reforço opcional ao AccessibilityService: funciona quando o cartão é
 * desenhado em canvas e não expõe texto na árvore. Exige consentimento do
 * Android, mostra notificação permanente e consome mais bateria — por isso
 * roda a ~1 frame/s, recortando só a região do cartão.
 */
class ScreenCaptureService : Service() {

    companion object {
        private const val TAG = "MMRotaScreen"
        private const val CHANNEL_ID = "screen_capture"
        private const val NOTIFICATION_ID = 1004
        /** ~2 leituras por segundo: o card precisa aparecer antes da oferta expirar. */
        private const val FRAME_INTERVAL_MS = 600L
        private const val MAX_OCR_WIDTH = 1080

        const val ACTION_START = "start_screen_capture"
        const val ACTION_STOP = "stop_screen_capture"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "result_data"

        private val OWN_APP_MARKERS = listOf(
            "mmrota",
            "respostaeenviada",
            "gerarofertadeteste",
            "verleitura",
            "ultimaleitura",
            "diagnostico",
            "naoconseguiresponder",
            "seusdadosficam",
            "exportarcorridas",
            "compartilharjson"
        )

        fun start(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_DATA, data)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, ScreenCaptureService::class.java).apply { action = ACTION_STOP }
            )
        }
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var handlerThread: HandlerThread? = null
    private var handler: Handler? = null
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.Builder().build())
    private var isProcessing = false
    private var lastFrameAt = 0L
    private var width = 0
    private var height = 0
    private var isStopped = false

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                startForegroundInternal()
                val code = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                @Suppress("DEPRECATION")
                val data = intent.getParcelableExtra<Intent>(EXTRA_DATA)
                if (code == Activity.RESULT_OK && data != null) {
                    startCapture(code, data)
                } else {
                    DiagLog.w(TAG, "Permissão de captura não concedida")
                    stopCapture()
                }
            }
            ACTION_STOP -> stopCapture()
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }

    // ── Captura ───────────────────────────────────────────────────

    private fun startCapture(resultCode: Int, data: Intent) {
        if (mediaProjection != null) return
        isStopped = false
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = runCatching { manager.getMediaProjection(resultCode, data) }.getOrNull()
        if (projection == null) {
            DiagLog.w(TAG, "getMediaProjection retornou null")
            stopCapture()
            return
        }
        mediaProjection = projection
        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                DiagLog.i(TAG, "MediaProjection encerrado pelo sistema/usuário")
                stopCapture()
            }
        }, Handler(Looper.getMainLooper()))

        val metrics = resources.displayMetrics
        width = metrics.widthPixels
        height = metrics.heightPixels

        val thread = HandlerThread("MMRotaCapture").also { it.start() }
        handlerThread = thread
        handler = Handler(thread.looper)

        imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2).apply {
            setOnImageAvailableListener({ reader -> onFrame(reader) }, handler)
        }
        virtualDisplay = projection.createVirtualDisplay(
            "MMRotaCapture",
            width,
            height,
            metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface,
            null,
            handler
        )
        ScreenCaptureState.set(true)
        DiagLog.i(TAG, "Captura iniciada ${width}x${height} @ ${FRAME_INTERVAL_MS}ms")
    }

    private fun onFrame(reader: ImageReader) {
        val now = System.currentTimeMillis()
        if (isProcessing || now - lastFrameAt < FRAME_INTERVAL_MS) {
            reader.acquireLatestImage()?.close()
            return
        }
        val image = reader.acquireLatestImage() ?: return
        lastFrameAt = now
        isProcessing = true
        var full: Bitmap? = null
        var cropped: Bitmap? = null
        var scaled: Bitmap? = null
        try {
            val plane = image.planes[0]
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val paddedWidth = (width + (rowStride - pixelStride * width) / pixelStride)
                .coerceAtLeast(width)
            full = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888)
            full.copyPixelsFromBuffer(plane.buffer)

            val cropTop = cropTopFor(height)
            cropped = Bitmap.createBitmap(full, 0, cropTop, width, height - cropTop)
            full.recycle()
            full = null

            val ratio = if (cropped.width > MAX_OCR_WIDTH) MAX_OCR_WIDTH.toFloat() / cropped.width else 1f
            if (ratio < 1f) {
                scaled = Bitmap.createScaledBitmap(
                    cropped,
                    (cropped.width * ratio).toInt(),
                    (cropped.height * ratio).toInt(),
                    true
                )
                cropped.recycle()
            } else {
                scaled = cropped
            }
            cropped = null

            val target = scaled
            DiagLog.i(
                TAG,
                "Frame ${width}x${height} cropTop=$cropTop overlay=${OverlayGeometry.topPx}..${OverlayGeometry.bottomPx}"
            )
            recognizer.process(InputImage.fromBitmap(target, 0))
                .addOnSuccessListener { text ->
                    handleText(text, target.width, target.height, cropTop)
                }
                .addOnFailureListener { e -> DiagLog.w(TAG, "OCR falhou: ${e.message}") }
                .addOnCompleteListener {
                    target.recycle()
                    isProcessing = false
                }
        } catch (e: Exception) {
            DiagLog.w(TAG, "Falha no frame: ${e.message}")
            full?.recycle()
            cropped?.recycle()
            scaled?.recycle()
            isProcessing = false
        } finally {
            image.close()
        }
    }

    private fun handleText(text: Text, frameWidth: Int, frameHeight: Int, cropTop: Int) {
        val joined = text.text.replace('\n', ' ').trim()
        if (joined.isBlank()) return

        // A captura de tela não informa o pacote: usa o foco do accessibility e
        // marcadores normalizados (o OCR quebra "MMRota" em "MM Rot a").
        val foreground = OfferActionBridge.activePackage()
            .ifEmpty { OfferActionBridge.foregroundPackage() }
        if (foreground == packageName || foreground == "com.android.systemui") {
            DiagLog.i(TAG, "Frame do próprio MMRota/sistema descartado (foco=$foreground)")
            return
        }
        val compact = normalizeForMatch(joined)
        if (OWN_APP_MARKERS.any { compact.contains(it) } ||
            joined.contains("NOVA OFERTA")
        ) {
            DiagLog.i(TAG, "Frame contém marcador do MMRota — descartado")
            return
        }
        val platform = OfferParser.platformFromText(joined) ?: OfferActionBridge.currentPlatform()
        val signals = OfferParser.signals(joined)
        DiagLog.snapshot("CAPTURA ${frameWidth}x$frameHeight crop=$cropTop\n${joined.take(1200)}")
        DiagLog.i(TAG, "OCR texto: ${joined.take(320)}")
        DiagLog.i(
            TAG,
            "OCR ${joined.length} chars score=${signals.score} ação=${signals.hasAction} " +
                "km=${signals.hasDistance} min=${signals.hasDuration} nota=${signals.hasRating} " +
                "plataforma=${platform?.id ?: "?"}"
        )
        if (platform == null) return
        // OCR às vezes captura o cartão PRÉ-aceite onde só aparecem km/min sem botão.
        // Nesse caso, exige-se pelo menos R$ + km ou R$ + min + marca da plataforma.
        val needsValue = !signals.hasDistance && !signals.hasDuration
        if (needsValue && !(signals.hasValue && (signals.hasBrand || signals.hasRating))) return
        // Para cenários normais (cartão pós-aceite com botões), exige km + duração.
        if (!needsValue && !signals.hasDistance) return
        if (!OfferParser.isStrongOffer(joined, requireActionButtons = needsValue)) return
        storeActionPoints(text, frameWidth, cropTop)
        val offer = OfferParser.parse(joined, platform) ?: return
        DiagLog.i(
            TAG,
            "🎯 Oferta por captura: ${platform.label} R$ ${"%.2f".format(offer.estimatedEarnings)} " +
                "${"%.1f".format(offer.distanceKm)}km ${offer.estimatedDurationMinutes}min"
        )
        OfferProcessor.submit(offer, "screen-capture")
    }

    /**
     * ML Kit devolve coordenadas na imagem reduzida. Converte para a tela real
     * (largura do display, topo do recorte) para o toque do accessibility.
     */
    private fun storeActionPoints(text: Text, frameWidth: Int, cropTop: Int) {
        val scale = if (frameWidth > 0) frameWidth.toFloat() / width else 1f
        var accept: Rect? = null
        var reject: Rect? = null
        for (block in text.textBlocks) {
            for (line in block.lines) {
                // Elementos separados = cada botão tem seu próprio retângulo.
                for (element in line.elements) {
                    val label = element.text.lowercase()
                    val box = element.boundingBox ?: continue
                    when {
                        label.contains("aceitar") && label.contains("recusar") -> {
                            val mid = (box.left + box.right) / 2
                            reject = toScreen(Rect(box.left, box.top, mid, box.bottom), scale, cropTop)
                            accept = toScreen(Rect(mid, box.top, box.right, box.bottom), scale, cropTop)
                        }
                        label.contains("aceitar") -> accept = toScreen(box, scale, cropTop)
                        label.contains("recusar") -> reject = toScreen(box, scale, cropTop)
                    }
                }
                // Fallback: linha inteira, mas só quando há um único rótulo.
                val lineLabel = line.text.lowercase()
                val lineBox = line.boundingBox
                if (lineBox != null) {
                    val hasAccept = lineLabel.contains("aceitar")
                    val hasReject = lineLabel.contains("recusar")
                    if (hasAccept && !hasReject && accept == null) {
                        accept = toScreen(lineBox, scale, cropTop)
                    }
                    if (hasReject && !hasAccept && reject == null) {
                        reject = toScreen(lineBox, scale, cropTop)
                    }
                }
            }
        }
        ActionPointStore.update(accept, reject)
    }

    private fun toScreen(box: Rect, scale: Float, cropTop: Int): Rect {
        val safeScale = if (scale <= 0f) 1f else scale
        return Rect(
            (box.left / safeScale).toInt().coerceIn(0, width - 1),
            (cropTop + box.top / safeScale).toInt().coerceIn(0, height - 1),
            (box.right / safeScale).toInt().coerceIn(1, width),
            (cropTop + box.bottom / safeScale).toInt().coerceIn(1, height)
        )
    }

    private fun normalizeForMatch(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase()
            .replace(Regex("[^a-z0-9]"), "")

    private fun cropTopFor(height: Int): Int {
        val overlayBottom = OverlayGeometry.bottomPx
        val top = if (overlayBottom in 1 until (height * 0.62f).toInt()) {
            overlayBottom + 8
        } else {
            (height * 0.18f).toInt()
        }
        return top.coerceIn(0, height / 2)
    }

    // ── Ciclo de vida ─────────────────────────────────────────────

    private fun stopCapture() {
        if (isStopped) return
        isStopped = true
        runCatching { virtualDisplay?.release() }
        runCatching { imageReader?.close() }
        virtualDisplay = null
        imageReader = null
        val projection = mediaProjection
        mediaProjection = null
        runCatching { projection?.stop() }
        handlerThread?.quitSafely()
        handlerThread = null
        handler = null
        ScreenCaptureState.set(false)
        DiagLog.i(TAG, "Captura encerrada")
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun startForegroundInternal() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this, 0, openIntent, PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, ScreenCaptureService::class.java).apply { action = ACTION_STOP }
        val stopPending = PendingIntent.getService(
            this, 1, stopIntent, PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("MMRota • leitura por captura")
            .setContentText("Lendo a tela dos apps de corrida")
            .setContentIntent(openPending)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "Parar", stopPending)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Captura de tela",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Leitura da tela como reforço ao leitor de acessibilidade"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}
