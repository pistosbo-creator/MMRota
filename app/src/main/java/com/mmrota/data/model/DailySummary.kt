package com.mmrota.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable
import java.time.LocalDate

@Entity(tableName = "daily_summaries")
@Serializable
data class DailySummary(
    @PrimaryKey val date: String, // YYYY-MM-DD
    val totalRides: Int = 0,
    val acceptedRides: Int = 0,
    val rejectedRides: Int = 0,
    val autoRejectedRides: Int = 0,
    val totalDistanceKm: Double = 0.0,
    val totalDurationMinutes: Int = 0,
    val totalGrossEarnings: Double = 0.0,
    val totalNetProfit: Double = 0.0,
    val totalOperationalCosts: Double = 0.0,
    val averageEarningsPerKm: Double = 0.0,
    val averageEarningsPerHour: Double = 0.0,
    val averagePassengerRating: Double = 0.0,
    val bestRideEarnings: Double = 0.0,
    val worstRideEarnings: Double = 0.0,
    val platformsUsed: String = "", // comma separated
    val workingHours: Double = 0.0,
    val timestamp: Long = System.currentTimeMillis(),
    /** Corridas perdidas (pendentes ao final do dia). */
    val lostRides: Int = 0,
    /** Valor bruto das corridas aceitas (para referência). */
    val earnedAccepted: Double = 0.0,
    /** Valor bruto das corridas recusadas (o que o motorista deixou passar). */
    val earnedRejected: Double = 0.0,
    /** Valor bruto das corridas perdidas. */
    val earnedLost: Double = 0.0,
    /** Média de R$/km das aceitas. */
    val avgEarningsPerKmAccepted: Double = 0.0,
    /** Média de R$/hora das aceitas. */
    val avgEarningsPerHourAccepted: Double = 0.0,
    /** Média de R$/km das recusadas. */
    val avgEarningsPerKmRejected: Double = 0.0,
    /** Média de R$/hora das recusadas. */
    val avgEarningsPerHourRejected: Double = 0.0,
    /** Tempo médio de decisão em ms (aceitas + recusadas). */
    val avgDecisionLatencyMs: Long = 0L,
    /** Soma das distâncias das aceitas. */
    val totalDistanceAccepted: Double = 0.0,
    /** Soma da duração estimada das aceitas. */
    val totalDurationAccepted: Int = 0,
    /** Soma das distâncias das recusadas. */
    val totalDistanceRejected: Double = 0.0,
    /** Soma da duração estimada das recusadas. */
    val totalDurationRejected: Int = 0,
    /** Percentual de ofertas sem resposta (pendentes no final do dia). */
    val pendingRate: Double = 0.0
) {
    val acceptanceRate: Double
        get() = if (totalRides > 0) (acceptedRides.toDouble() / totalRides) * 100 else 0.0

    val rejectionRate: Double
        get() = if (totalRides > 0) (rejectedRides.toDouble() / totalRides) * 100 else 0.0

    val autoRejectionRate: Double
        get() = if (totalRides > 0) (autoRejectedRides.toDouble() / totalRides) * 100 else 0.0

    val profitMargin: Double
        get() = if (totalGrossEarnings > 0) (totalNetProfit / totalGrossEarnings) * 100 else 0.0

    val formattedDate: String
        get() {
            try {
                val parts = date.split("-")
                return "${parts[2]}/${parts[1]}/${parts[0]}"
            } catch (e: Exception) {
                return date
            }
        }

    val formattedTotalDistance: String
        get() = String.format("%.1f km", totalDistanceKm)

    val formattedTotalDuration: String
        get() {
            val hours = totalDurationMinutes / 60
            val minutes = totalDurationMinutes % 60
            return if (hours > 0) "${hours}h ${minutes}min" else "${minutes}min"
        }

    val formattedGrossEarnings: String
        get() = String.format("R$ %.2f", totalGrossEarnings)

    val formattedNetProfit: String
        get() = String.format("R$ %.2f", totalNetProfit)

    val formattedAvgEarningsPerKm: String
        get() = String.format("R$ %.2f/km", averageEarningsPerKm)

    val formattedAvgEarningsPerHour: String
        get() = String.format("R$ %.2f/h", averageEarningsPerHour)

    val formattedWorkingHours: String
        get() = String.format("%.1f h", workingHours)

    val dayOfWeek: String
        get() {
            try {
                val parts = date.split("-").map { it.toInt() }
                val localDate = LocalDate.of(parts[0], parts[1], parts[2])
                return when (localDate.dayOfWeek.value) {
                    1 -> "Segunda"
                    2 -> "Terça"
                    3 -> "Quarta"
                    4 -> "Quinta"
                    5 -> "Sexta"
                    6 -> "Sábado"
                    7 -> "Domingo"
                    else -> ""
                }
            } catch (e: Exception) {
                return ""
            }
        }
}

@Entity(tableName = "monthly_summaries")
@Serializable
data class MonthlySummary(
    @PrimaryKey val yearMonth: String, // YYYY-MM
    val totalRides: Int = 0,
    val acceptedRides: Int = 0,
    val rejectedRides: Int = 0,
    val autoRejectedRides: Int = 0,
    val totalDistanceKm: Double = 0.0,
    val totalDurationMinutes: Int = 0,
    val totalGrossEarnings: Double = 0.0,
    val totalNetProfit: Double = 0.0,
    val totalOperationalCosts: Double = 0.0,
    val averageEarningsPerKm: Double = 0.0,
    val averageEarningsPerHour: Double = 0.0,
    val averagePassengerRating: Double = 0.0,
    val bestDayEarnings: Double = 0.0,
    val worstDayEarnings: Double = 0.0,
    val workingDays: Int = 0,
    val totalWorkingHours: Double = 0.0,
    val timestamp: Long = System.currentTimeMillis()
) {
    val formattedMonth: String
        get() {
            try {
                val parts = yearMonth.split("-")
                val months = arrayOf("Jan", "Fev", "Mar", "Abr", "Mai", "Jun", "Jul", "Ago", "Set", "Out", "Nov", "Dez")
                return "${months[parts[1].toInt() - 1]}/${parts[0]}"
            } catch (e: Exception) {
                return yearMonth
            }
        }

    val acceptanceRate: Double
        get() = if (totalRides > 0) (acceptedRides.toDouble() / totalRides) * 100 else 0.0

    val profitMargin: Double
        get() = if (totalGrossEarnings > 0) (totalNetProfit / totalGrossEarnings) * 100 else 0.0
}