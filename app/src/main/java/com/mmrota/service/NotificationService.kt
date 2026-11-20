package com.mmrota.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.mmrota.R
import com.mmrota.data.model.RideOffer
import com.mmrota.data.model.UserSettings
import com.mmrota.ui.main.MainActivity
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NotificationService @Inject constructor(
    private val context: Context
) {
    companion object {
        const val CHANNEL_RIDE_OFFERS = "ride_offers"
        const val CHANNEL_SUMMARY = "summary"
        const val CHANNEL_OVERLAY = "overlay"
        const val NOTIFICATION_ID_RIDE = 1001
        const val NOTIFICATION_ID_SUMMARY = 1002
        const val NOTIFICATION_ID_OVERLAY = 1003
    }

    init {
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val rideChannel = NotificationChannel(
                CHANNEL_RIDE_OFFERS,
                "Ofertas de Corrida",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notificações de novas ofertas de corrida"
                enableVibration(true)
                enableLights(true)
                lightColor = Color.GREEN
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            val summaryChannel = NotificationChannel(
                CHANNEL_SUMMARY,
                "Resumos Diários",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Resumos periódicos de ganhos"
                enableVibration(false)
                enableLights(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            val overlayChannel = NotificationChannel(
                CHANNEL_OVERLAY,
                "Sobreposição de Corrida",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Informações da corrida em sobreposição"
                enableVibration(false)
                enableLights(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            manager.createNotificationChannels(listOf(rideChannel, summaryChannel, overlayChannel))
        }
    }

    @SuppressLint("MissingPermission")
    fun showRideOfferNotification(ride: RideOffer, settings: UserSettings) {
        if (!canPostNotifications()) return
        if (!settings.notificationsEnabled || !settings.showRideNotification) return

        val profitabilityColor = when (ride.profitabilityLevel) {
            com.mmrota.data.model.ProfitabilityLevel.HIGH -> Color.parseColor("#00B894")
            com.mmrota.data.model.ProfitabilityLevel.MEDIUM -> Color.parseColor("#00CEC9")
            com.mmrota.data.model.ProfitabilityLevel.LOW -> Color.parseColor("#FDCB6E")
            com.mmrota.data.model.ProfitabilityLevel.LOSS -> Color.parseColor("#E17055")
        }

        val platformColor = ride.platform.color

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("ride_id", ride.id)
        }

        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        fun actionPendingIntent(action: String, offset: Int): PendingIntent {
            val actionIntent = Intent(context, NotificationDismissReceiver::class.java).apply {
                this.action = action
                putExtra("ride_id", ride.id)
            }
            return PendingIntent.getBroadcast(
                context, ride.id.hashCode() + offset, actionIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }

        val acceptPendingIntent = actionPendingIntent(NotificationDismissReceiver.ACTION_ACCEPT, 1)
        val rejectPendingIntent = actionPendingIntent(NotificationDismissReceiver.ACTION_REJECT, 2)

        val notification = NotificationCompat.Builder(context, CHANNEL_RIDE_OFFERS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("${ride.platform.label} • ${ride.formattedEarnings}")
            .setContentText("${ride.formattedEarningsPerKm} · ${ride.formattedEarningsPerHour} · ${ride.formattedDistance} · ${ride.formattedDuration}")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(
                        "💰 Ganho bruto: ${ride.formattedEarnings}\n" +
                        "📈 ${ride.formattedEarningsPerKm} | ${ride.formattedEarningsPerHour}\n" +
                        "💚 Lucro líquido: ${ride.formattedNetProfit}\n" +
                        "⏱ ${ride.formattedDistance} • ${ride.formattedDuration} • embarque ${"%.1f".format(ride.pickupDistanceKm)} km\n" +
                        "⭐ Nota do passageiro: ${ride.formattedPassengerRating}\n" +
                        "🏷 ${ride.profitabilityLevel.label} — ${ride.profitabilityLevel.description}"
                    )
                    .setBigContentTitle("${ride.platform.label} • Nova oferta")
            )
            .setSubText("MMRota • leitura em tempo real")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setColor(profitabilityColor)
            .setColorized(true)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .addAction(
                NotificationCompat.Action.Builder(
                    android.R.drawable.checkbox_on_background,
                    "Aceitar",
                    acceptPendingIntent
                ).build()
            )
            .addAction(
                NotificationCompat.Action.Builder(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    "Recusar",
                    rejectPendingIntent
                ).build()
            )
            .setVibrate(longArrayOf(0, 200, 100, 200))
            .build()

        NotificationManagerCompat.from(context).notify(ride.id.hashCode(), notification)
    }

    @SuppressLint("MissingPermission")
    fun showSummaryNotification(summary: com.mmrota.data.model.DailySummary, settings: UserSettings) {
        if (!canPostNotifications()) return
        if (!settings.notificationsEnabled || !settings.showSummaryNotification) return

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("show_summary", true)
        }

        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_SUMMARY)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Resumo do Dia: ${summary.formattedDate}")
            .setContentText("${summary.acceptedRides} corridas • ${summary.formattedGrossEarnings} • ${summary.formattedNetProfit}")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(
                        "📊 Resumo de ${summary.formattedDate} (${summary.dayOfWeek})\n\n" +
                        "✅ Corridas aceitas: ${summary.acceptedRides}\n" +
                        "❌ Corridas recusadas: ${summary.rejectedRides}\n" +
                        "🤖 Recusas automáticas: ${summary.autoRejectedRides}\n" +
                        "📈 Taxa de aceitação: ${String.format("%.1f%%", summary.acceptanceRate)}\n\n" +
                        "🛣 Distância total: ${summary.formattedTotalDistance}\n" +
                        "⏱ Tempo total: ${summary.formattedTotalDuration}\n" +
                        "💰 Ganhos brutos: ${summary.formattedGrossEarnings}\n" +
                        "💚 Lucro líquido: ${summary.formattedNetProfit}\n" +
                        "📉 Margem de lucro: ${String.format("%.1f%%", summary.profitMargin)}\n\n" +
                        "💵 Média km: ${summary.formattedAvgEarningsPerKm}\n" +
                        "💵 Média hora: ${summary.formattedAvgEarningsPerHour}\n" +
                        "⭐ Média nota: ${String.format("%.1f ⭐", summary.averagePassengerRating)}"
                    )
                    .setBigContentTitle("Resumo Diário")
            )
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_SUMMARY, notification)
    }

    private fun canPostNotifications(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

    fun cancelRideNotification(rideId: String) {
        NotificationManagerCompat.from(context).cancel(rideId.hashCode())
    }

    fun cancelAllNotifications() {
        NotificationManagerCompat.from(context).cancelAll()
    }
}

class NotificationDismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val rideId = intent.getStringExtra("ride_id") ?: ""
        when (intent.action) {
            ACTION_ACCEPT -> respond(context, rideId, accept = true)
            ACTION_REJECT -> respond(context, rideId, accept = false)
            "DISMISS_RIDE" -> {
                if (rideId.isNotEmpty()) {
                    NotificationManagerCompat.from(context).cancel(rideId.hashCode())
                }
            }
        }
    }

    private fun respond(context: Context, rideId: String, accept: Boolean) {
        val clicked = if (accept) OfferActionBridge.accept() else OfferActionBridge.reject()
        if (clicked && rideId.isNotEmpty()) {
            OfferProcessor.markAction(rideId, accept)
        }
        val message = when {
            clicked && accept -> "Aceite enviado ao app"
            clicked -> "Recusa enviada ao app"
            else -> "Abra o app da plataforma para responder"
        }
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        if (rideId.isNotEmpty()) {
            NotificationManagerCompat.from(context).cancel(rideId.hashCode())
        }
    }

    companion object {
        const val ACTION_ACCEPT = "ACCEPT_RIDE"
        const val ACTION_REJECT = "REJECT_RIDE"
    }
}