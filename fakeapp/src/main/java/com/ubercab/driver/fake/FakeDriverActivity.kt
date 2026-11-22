package com.ubercab.driver.fake

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat

/**
 * Réplica do cartão de oferta do Uber Driver para testes do MMRota.
 *
 * Estrutura copiada do cartão real (o mesmo texto que o OCR do MMRota lê):
 *
 *   Nova solicitação de viagem
 *   R$ 14,46            <- valor
 *   2 min   12 min      <- embarque / viagem
 *   0,8 km  5,3 km
 *   4,9 ★
 *   [X]  [Aceitar]
 *
 * O botão de recusar é só um "X" sem texto, com contentDescription "Recusar",
 * igual ao app real — é o caso que o MMRota precisa observar pelo toque.
 *
 * Extras: --es valor "18,90" e --es km "7,1" mudam a oferta (útil para testar
 * que duas ofertas diferentes com números diferentes não caem no dedupe).
 */
class FakeDriverActivity : Activity() {

    private val TAG = "FakeUber"
    private var sheet: View? = null

    // Valores configuráveis por intent (--es valor "18,90"), para o roteiro
    // e2e gerar ofertas diferentes sem cair no dedupe de "mesmo valor e km".
    private var earnings = "R$ 14,46"
    private var tripKm = "5,3 km"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createChannel()
        setContentView(buildRoot())
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        intent?.let { handleIntent(it) }
    }

    private fun handleIntent(intent: Intent) {
        intent.getStringExtra("valor")?.let { earnings = "R$ $it" }
        intent.getStringExtra("km")?.let { tripKm = "$it km" }
        when (intent.getStringExtra("screen")) {
            "trip" -> showTripScreen()
            "offer" -> showOfferScreen()
            "none" -> hideSheet()
        }
        if (intent.getBooleanExtra("notify", false)) {
            sheet?.postDelayed({ postOfferNotification() }, 800)
        }
    }

    // ── UI ──────────────────────────────────────────────────────

    private fun buildRoot(): View {
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#2B2B2E"))
        }

        // Barra de controle (só do app de teste).
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(8, 24, 8, 8)
        }
        controls.addView(button("Oferta") { showOfferScreen() })
        controls.addView(button("Viagem") { showTripScreen() })
        controls.addView(button("Notificar") { postOfferNotification() })
        root.addView(
            controls,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            )
        )
        return root
    }

    private fun button(label: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(20, 12, 20, 12)
            background = rounded(Color.parseColor("#3C3C40"), 18f)
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun showOfferScreen() {
        hideSheet()
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 40, 48, 48)
            background = rounded(Color.parseColor("#101012"), 28f)
        }

        layout.addView(label("Nova solicitação de viagem", 14f, "#9A9AA0"))
        layout.addView(label(earnings, 34f, "#FFFFFF", bold = true).apply {
            setPadding(0, 10, 0, 18)
        })

        val metrics = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        metrics.addView(metricColumn("2 min", "0,8 km", "até o passageiro"))
        metrics.addView(metricColumn("12 min", tripKm, "viagem"))
        layout.addView(metrics)

        layout.addView(
            label("4,9 ★  ·  Passageiro", 14f, "#C9C9CF").apply {
                setPadding(0, 18, 0, 8)
            }
        )
        // Endereços como o Uber mostra no cartão expandido — é o que o MMRota
        // passa a exibir para o motorista decidir.
        layout.addView(
            label("Embarque: Av. Paulista, 1000", 13f, "#C9C9CF").apply {
                setPadding(0, 2, 0, 2)
            }
        )
        layout.addView(
            label("Destino: Rua das Palmeiras, 120", 13f, "#C9C9CF").apply {
                setPadding(0, 2, 0, 14)
            }
        )

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        // Recusar: “X” sem texto, com descrição acessível — como no Uber.
        val reject = TextView(this).apply {
            text = "✕"
            contentDescription = "Recusar"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            gravity = Gravity.CENTER
            background = rounded(Color.parseColor("#2C2C30"), 40f)
            isClickable = true
            setOnClickListener { respond(accepted = false) }
        }
        actions.addView(reject, LinearLayout.LayoutParams(dp(64), dp(64)))

        val accept = TextView(this).apply {
            text = "Aceitar"
            setTextColor(Color.BLACK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            background = rounded(Color.parseColor("#FFFFFF"), 40f)
            isClickable = true
            setOnClickListener { respond(accepted = true) }
        }
        actions.addView(
            accept,
            LinearLayout.LayoutParams(0, dp(64), 1f).apply { leftMargin = dp(12) }
        )

        layout.addView(actions)
        attachSheet(layout)
        Log.i(TAG, "TELA: oferta exibida")
    }

    private fun showTripScreen() {
        hideSheet()
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 40, 48, 48)
            background = rounded(Color.parseColor("#101012"), 28f)
        }
        layout.addView(label("Em viagem", 14f, "#9A9AA0"))
        layout.addView(label(earnings, 34f, "#FFFFFF", bold = true).apply {
            setPadding(0, 10, 0, 18)
        })
        layout.addView(label("12 min (5,3 km)", 16f, "#C9C9CF"))
        layout.addView(label("4,9 ★  ·  Passageiro", 14f, "#C9C9CF").apply {
            setPadding(0, 8, 0, 22)
        })
        layout.addView(
            label("Finalizar viagem", 17f, "#000000", bold = true).apply {
                gravity = Gravity.CENTER
                background = rounded(Color.parseColor("#FFFFFF"), 40f)
                setPadding(0, dp(18), 0, dp(18))
            }
        )
        layout.addView(label("Navegar", 15f, "#FFFFFF").apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, 0)
        })
        attachSheet(layout)
        Log.i(TAG, "TELA: viagem em andamento")
    }

    private fun metricColumn(value: String, sub: String, caption: String): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addView(label(value, 22f, "#FFFFFF", bold = true))
            addView(label(sub, 15f, "#C9C9CF"))
            addView(label(caption, 12f, "#7A7A80"))
        }

    private fun attachSheet(content: View) {
        val root = findViewById<FrameLayout>(android.R.id.content).getChildAt(0) as FrameLayout
        val wrapper = FrameLayout(this).apply {
            setPadding(dp(16), 0, dp(16), dp(24))
        }
        wrapper.addView(content)
        root.addView(
            wrapper,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        )
        sheet = wrapper
    }

    private fun hideSheet() {
        val root = window.decorView as FrameLayout
        sheet?.let { root.removeView(it) }
        sheet = null
    }

    private fun respond(accepted: Boolean) {
        Log.i(TAG, "AÇÃO: ${if (accepted) "ACEITAR" else "RECUSAR"}")
        Toast.makeText(this, if (accepted) "Corrida aceita" else "Corrida recusada", Toast.LENGTH_SHORT).show()
        hideSheet()
        cancelNotification()
    }

    private fun label(text: String, sizeSp: Float, color: String, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            setTextColor(Color.parseColor(color))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    private fun rounded(color: Int, radiusDp: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radiusDp * resources.displayMetrics.density
        }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    // ── Notificação (push de oferta) ─────────────────────────────

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Ofertas de teste",
                NotificationManager.IMPORTANCE_HIGH
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun postOfferNotification() {
        val acceptIntent = Intent(this, ActionReceiver::class.java).putExtra("action", "accept")
        val rejectIntent = Intent(this, ActionReceiver::class.java).putExtra("action", "reject")
        val acceptPending = PendingIntent.getBroadcast(
            this, 101, acceptIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val rejectPending = PendingIntent.getBroadcast(
            this, 102, rejectIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("Nova solicitação de viagem")
            .setContentText("R$ 14,46 · 12 min · 5,3 km")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("Nova solicitação de viagem R$ 14,46 12 min (5,3 km) 4,9 ★")
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .addAction(0, "Recusar", rejectPending)
            .addAction(0, "Aceitar", acceptPending)
            .build()
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
        Log.i(TAG, "NOTIFICAÇÃO: oferta publicada")
    }

    private fun cancelNotification() {
        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    companion object {
        private const val CHANNEL_ID = "fake_offers"
        private const val NOTIFICATION_ID = 5001
    }
}
