package com.mmrota.data.model

import java.time.LocalDate

/**
 * Monta o resumo do dia a partir das corridas persistidas.
 *
 * Fica fora do ViewModel porque o [com.mmrota.service.OfferProcessor] também
 * precisa atualizar o resumo quando o app está fechado.
 */
object SummaryBuilder {

    fun build(rides: List<RideOffer>, date: String = LocalDate.now().toString()): DailySummary {
        val accepted = rides.filter { it.isAccepted }
        val rejected = rides.filter { it.isRejected && !it.autoRejected }
        val autoRejected = rides.filter { it.autoRejected }

        val totalDistance = accepted.sumOf { it.distanceKm }
        val totalDuration = accepted.sumOf { it.estimatedDurationMinutes }
        val totalGross = accepted.sumOf { it.estimatedEarnings }
        val totalNet = accepted.sumOf { it.netProfit }
        val totalCosts = accepted.sumOf { it.operationalCosts }

        return DailySummary(
            date = date,
            totalRides = rides.size,
            acceptedRides = accepted.size,
            rejectedRides = rejected.size,
            autoRejectedRides = autoRejected.size,
            totalDistanceKm = totalDistance,
            totalDurationMinutes = totalDuration,
            totalGrossEarnings = totalGross,
            totalNetProfit = totalNet,
            totalOperationalCosts = totalCosts,
            averageEarningsPerKm = if (totalDistance > 0) totalGross / totalDistance else 0.0,
            averageEarningsPerHour = if (totalDuration > 0) (totalGross / totalDuration) * 60 else 0.0,
            averagePassengerRating = if (accepted.isNotEmpty()) accepted.map { it.passengerRating }.average() else 0.0,
            bestRideEarnings = accepted.maxOfOrNull { it.estimatedEarnings } ?: 0.0,
            worstRideEarnings = accepted.minOfOrNull { it.estimatedEarnings } ?: 0.0,
            platformsUsed = accepted.map { it.platform.id }.distinct().joinToString(","),
            workingHours = totalDuration / 60.0
        )
    }
}
