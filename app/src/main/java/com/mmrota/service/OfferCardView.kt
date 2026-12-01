package com.mmrota.service

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.mmrota.data.model.ProfitabilityLevel
import com.mmrota.data.model.RideOffer
import java.util.Locale

/**
 * Card de consulta do MMRota.
 *
 * Mostra o máximo de informação da oferta para o motorista decidir, e **não**
 * tem botão de aceitar/recusar: a resposta continua sendo dada no app da
 * plataforma, onde o MMRota apenas observa o que ele escolheu.
 *
 * A árvore de views é montada uma única vez e reutilizada entre ofertas —
 * recriar ~30 views a cada oferta custava ~380 ms entre detectar e aparecer.
 */
class OfferCardView(private val context: Context) {

    private val density = context.resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()
    private val br = Locale("pt", "BR")

    val root: LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        elevation = dp(22).toFloat()
        background = GradientDrawable().apply {
            cornerRadius = dp(26).toFloat()
            setColor(Color.WHITE)
            setStroke(dp(2), Color.parseColor("#00B894"))
        }
    }

    // ── Faixa de topo (cor do semáforo) ───────────────────────────
    private val banner: LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(4), dp(14), dp(10))
        background = GradientDrawable().apply {
            cornerRadii = floatArrayOf(
                dp(24).toFloat(), dp(24).toFloat(),
                dp(24).toFloat(), dp(24).toFloat(),
                0f, 0f, 0f, 0f
            )
            setColor(Color.parseColor("#00B894"))
        }
    }

    /** Alça de arraste (só ela move o card). */
    val handle: View = View(context).apply {
        background = GradientDrawable().apply {
            cornerRadius = dp(3).toFloat()
            setColor(Color.parseColor("#80FFFFFF"))
        }
        layoutParams = LinearLayout.LayoutParams(dp(34), dp(4)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(8)
        }
    }

    private val badge: TextView = TextView(context).apply {
        setTextColor(Color.WHITE)
        textSize = 18f
        setTypeface(null, Typeface.BOLD)
        gravity = Gravity.CENTER
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.BLACK)
            setStroke(dp(2), Color.parseColor("#66FFFFFF"))
        }
        layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
    }

    private val platformPill: TextView = pill(10f)
    private val levelPill: TextView = pill(10f)

    val countdown: TextView = TextView(context).apply {
        setTextColor(Color.parseColor("#CCFFFFFF"))
        textSize = 10f
        setTypeface(null, Typeface.BOLD)
        text = "Oc. 25s"
    }

    private val value: TextView = TextView(context).apply {
        setTextColor(Color.WHITE)
        textSize = 32f
        setTypeface(null, Typeface.BOLD)
        setPadding(0, dp(6), 0, 0)
    }

    private val valueHint: TextView = TextView(context).apply {
        setTextColor(Color.parseColor("#CCFFFFFF"))
        textSize = 10f
        setPadding(0, 0, 0, 0)
    }

    // ── Corpo ─────────────────────────────────────────────────────
    private val body: LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(10), dp(14), dp(10))
    }

    private val perKmValue: TextView = metricValue()
    private val perHourValue: TextView = metricValue()
    private val netValue: TextView = metricValue()
    private val perKmChip: LinearLayout = metricChip("R$/KM", perKmValue)
    private val perHourChip: LinearLayout = metricChip("R$/HORA", perHourValue)
    private val netChip: LinearLayout = metricChip("LÍQUIDO", netValue)

    private val detailLine: TextView = TextView(context).apply {
        setTextColor(Color.parseColor("#374151"))
        textSize = 11.5f
        setPadding(0, dp(9), 0, 0)
        singleLineCompact()
    }

    private val routeBox: LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(9), dp(7), dp(9), dp(7))
        background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(Color.parseColor("#F8FAFC"))
            setStroke(dp(1), Color.parseColor("#E2E8F0"))
        }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) }
    }

    private val pickupRow: LinearLayout = routeRow("#22C55E", "EMBARQUE")
    private val pickupValue: TextView = pickupRow.getChildAt(1).let { (it as LinearLayout).getChildAt(1) as TextView }
    private val dropoffRow: LinearLayout = routeRow("#EF4444", "DESTINO")
    private val dropoffValue: TextView = dropoffRow.getChildAt(1).let { (it as LinearLayout).getChildAt(1) as TextView }


    private val recommendation: TextView = TextView(context).apply {
        textSize = 11f
        setTypeface(null, Typeface.BOLD)
        gravity = Gravity.CENTER
        setPadding(dp(10), dp(7), dp(10), dp(7))
        background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(Color.parseColor("#1A00B894"))
        }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(9) }
    }


    init {
        val headRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        headRow.addView(badge)
        headRow.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(dp(9), 1) })
        val titleCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        titleCol.addView(TextView(context).apply {
            text = "NOVA OFERTA"
            setTextColor(Color.parseColor("#E6FFFFFF"))
            textSize = 9f
            setTypeface(null, Typeface.BOLD)
        })
        val chips = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(3), 0, 0)
        }
        chips.addView(platformPill)
        chips.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(dp(6), 1) })
        chips.addView(levelPill)
        titleCol.addView(chips)
        headRow.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        headRow.addView(countdown)
        headRow.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(dp(8), 1) })
        headRow.addView(TextView(context).apply {
            text = "✕"
            setTextColor(Color.parseColor("#E6FFFFFF"))
            textSize = 20f
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(2), dp(2), dp(2))
            setOnClickListener { onClose?.invoke() }
        })

        val valueRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
        }
        valueRow.addView(value, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        valueRow.addView(valueHint, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = dp(8); bottomMargin = dp(6) })

        banner.addView(handle)
        banner.addView(headRow)
        banner.addView(valueRow)
        root.addView(banner)

        val metrics = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        metrics.addView(perKmChip, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        metrics.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(dp(6), 1) })
        metrics.addView(perHourChip, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        metrics.addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(dp(6), 1) })
        metrics.addView(netChip, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        body.addView(metrics)
        body.addView(detailLine)
        routeBox.addView(pickupRow)
        routeBox.addView(dropoffRow)
        body.addView(routeBox)
        body.addView(recommendation)
        root.addView(body)
    }

    /** Chamado pelo serviço quando o ✕ é tocado. */
    var onClose: (() -> Unit)? = null

    /** Preenche o card com uma oferta. Só mexe em texto/visibilidade. */
    fun bind(ride: RideOffer) {
        val accent = ride.profitabilityLevel.color
        val dark = darken(accent, 0.72f)

        (root.background as? GradientDrawable)?.setStroke(dp(2), accent)
        (banner.background as? GradientDrawable)?.let { bg ->
            bg.colors = intArrayOf(accent, dark)
            bg.gradientType = GradientDrawable.LINEAR_GRADIENT
            bg.orientation = GradientDrawable.Orientation.TL_BR
        }

        badge.text = ride.platform.label.take(1).uppercase()
        (badge.background as? GradientDrawable)?.setColor(ride.platform.color)

        platformPill.text = ride.platform.label
        platformPill.setTextColor(ride.platform.color)
        (platformPill.background as? GradientDrawable)?.setColor(Color.WHITE)

        levelPill.text = ride.profitabilityLevel.label.uppercase()
        levelPill.setTextColor(Color.WHITE)
        (levelPill.background as? GradientDrawable)?.setColor(Color.parseColor("#33FFFFFF"))

        countdown.text = "Oc. 25s"
        value.text = ride.formattedEarnings
        valueHint.text = String.format(br, "R$ %.0f/h", ride.earningsPerHour)

        perKmValue.text = String.format(br, "R$ %.2f", ride.earningsPerTotalKm)
        tintChip(perKmChip, accent)
        perHourValue.text = String.format(br, "R$ %.0f", ride.earningsPerHour)
        tintChip(perHourChip, accent)
        netValue.text = ride.formattedNetProfit
        tintChip(netChip, if (ride.netProfit >= 0) Color.parseColor("#16A34A") else Color.parseColor("#DC2626"))

        val details = StringBuilder()
        details.append(ride.formattedDuration)
        details.append("  ·  ").append(ride.formattedDistance)
        if (ride.pickupDistanceKm > 0.0) {
            details.append("  ·  embarque ").append(String.format(br, "%.1f km", ride.pickupDistanceKm))
        }
        if (ride.surgeMultiplier > 1.0) {
            details.append("  ·  ").append(String.format(br, "%.1fx", ride.surgeMultiplier))
        }
        if (ride.passengerRating > 0.0) {
            details.append("  ·  ").append(ride.formattedPassengerRating)
        }
        val hasPickup = ride.pickupAddress.isNotBlank()
        val hasDropoff = ride.dropoffAddress.isNotBlank()
        pickupRow.visibility = if (hasPickup) View.VISIBLE else View.GONE
        dropoffRow.visibility = if (hasDropoff) View.VISIBLE else View.GONE
        pickupValue.text = ride.pickupAddress
        dropoffValue.text = ride.dropoffAddress
        routeBox.visibility = if (hasPickup || hasDropoff) View.VISIBLE else View.GONE

        // Total com embarque entra na própria linha de detalhes para o card
        // ficar mais baixo (o app da plataforma ocupa a parte de baixo).
        detailLine.text = details.append("  ·  total ").append(String.format(br, "%.1f km", ride.totalDistanceKm)).toString()

        recommendation.text = "${emojiFor(ride.profitabilityLevel)} " +
            "${ride.profitabilityLevel.label.uppercase()} · ${ride.profitabilityLevel.description} · " +
            "decida no app"
        recommendation.setTextColor(accent)
        (recommendation.background as? GradientDrawable)?.setColor(withAlpha(accent, 0x1F))

        root.visibility = View.VISIBLE
    }

    /** Animação rápida de entrada (não bloqueia a exibição). */
    fun animateIn() {
        root.alpha = 0f
        root.translationY = -dp(14).toFloat()
        root.scaleX = 0.97f
        root.scaleY = 0.97f
        root.animate()
            .alpha(1f)
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(130L)
            .start()
    }

    // ── Builders ──────────────────────────────────────────────────

    private fun pill(sizeSp: Float): TextView = TextView(context).apply {
        textSize = sizeSp
        setTypeface(null, Typeface.BOLD)
        setPadding(dp(9), dp(3), dp(9), dp(3))
        background = GradientDrawable().apply {
            cornerRadius = dp(50).toFloat()
            setColor(Color.parseColor("#33FFFFFF"))
        }
    }

    private fun metricChip(label: String, valueView: TextView): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(5), dp(8), dp(5))
            background = GradientDrawable().apply {
                cornerRadius = dp(13).toFloat()
                setColor(Color.parseColor("#F1F5F9"))
            }
            addView(TextView(context).apply {
                text = label
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 8f
                setTypeface(null, Typeface.BOLD)
            })
            addView(valueView)
        }

    private fun metricValue(): TextView = TextView(context).apply {
        setTextColor(Color.BLACK)
        textSize = 15f
        setTypeface(null, Typeface.BOLD)
        setPadding(0, dp(1), 0, 0)
        singleLineCompact()
    }

    private fun routeRow(dotColor: String, label: String): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(2), 0, dp(2))
            addView(View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor(dotColor))
                }
                layoutParams = LinearLayout.LayoutParams(dp(7), dp(7)).apply { marginEnd = dp(8) }
            })
            val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            column.addView(TextView(context).apply {
                text = label
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 7.5f
                setTypeface(null, Typeface.BOLD)
            })
            column.addView(TextView(context).apply {
                setTextColor(Color.parseColor("#0F172A"))
                textSize = 11.5f
                setSingleLine()
                ellipsize = TextUtils.TruncateAt.END
            })
            addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }

    private fun tintChip(chip: LinearLayout, color: Int) {
        (chip.background as? GradientDrawable)?.setColor(withAlpha(color, 0x1F))
        val valueView = chip.getChildAt(1) as? TextView ?: return
        valueView.setTextColor(color)
    }

    private fun emojiFor(level: ProfitabilityLevel): String = when (level) {
        ProfitabilityLevel.HIGH -> "🔥"
        ProfitabilityLevel.MEDIUM -> "👍"
        ProfitabilityLevel.LOW -> "⚠️"
        ProfitabilityLevel.LOSS -> "🚫"
    }

    private fun darken(color: Int, factor: Float): Int {
        val r = ((color shr 16 and 0xFF) * factor).toInt().coerceIn(0, 255)
        val g = ((color shr 8 and 0xFF) * factor).toInt().coerceIn(0, 255)
        val b = ((color and 0xFF) * factor).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or (alpha shl 24)

    private fun TextView.singleLineCompact() {
        setSingleLine()
        ellipsize = TextUtils.TruncateAt.END
    }
}
