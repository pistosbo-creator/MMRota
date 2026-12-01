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
        val accepted = rides.filter { it.outcome == "aceita" }
        val rejected = rides.filter { it.outcome == "recusada" }
        val lost = rides.filter { it.outcome == "perdida" }
        val pending = rides.filter { it.outcome == "pendente" }

        val acceptedDistance = accepted.sumOf { it.totalDistanceKm }
        val acceptedDuration = accepted.sumOf { it.estimatedDurationMinutes }
        val acceptedEarnings = accepted.sumOf { it.estimatedEarnings }
        val acceptedNet = accepted.sumOf { it.netProfit }
        val acceptedCosts = accepted.sumOf { it.operationalCosts }

        val rejectedEarnings = rejected.sumOf { it.estimatedEarnings }
        val rejectedDistance = rejected.sumOf { it.totalDistanceKm }
        val rejectedDuration = rejected.sumOf { it.estimatedDurationMinutes }

        val lostEarnings = lost.sumOf { it.estimatedEarnings }

        val decisionLatencies = (accepted + rejected).mapNotNull { r ->
            if (r.decisionLatencyMs > 0) r.decisionLatencyMs else null
        }
        val avgDecisionLatencyMs = if (decisionLatencies.isNotEmpty())
            (decisionLatencies.sum() / decisionLatencies.size.toLong()).toLong() else 0L

        return DailySummary(
            date = date,
            totalRides = rides.size,
            acceptedRides = accepted.size,
            rejectedRides = rejected.size,
            autoRejectedRides = rides.count { it.autoRejected },
            totalDistanceKm = acceptedDistance,
            totalDurationMinutes = acceptedDuration,
            totalGrossEarnings = acceptedEarnings,
            totalNetProfit = acceptedNet,
            totalOperationalCosts = acceptedCosts,
            averageEarningsPerKm = if (acceptedDistance > 0) acceptedEarnings / acceptedDistance else 0.0,
            averageEarningsPerHour = if (acceptedDuration > 0) (acceptedEarnings / acceptedDuration) * 60 else 0.0,
            averagePassengerRating = if (accepted.isNotEmpty()) accepted.map { it.passengerRating }.average() else 0.0,
            bestRideEarnings = accepted.maxOfOrNull { it.estimatedEarnings } ?: 0.0,
            worstRideEarnings = accepted.minOfOrNull { it.estimatedEarnings } ?: 0.0,
            platformsUsed = accepted.map { it.platform.id }.distinct().joinToString(","),
            workingHours = acceptedDuration / 60.0,
            lostRides = lost.size,
            earnedAccepted = acceptedEarnings,
            earnedRejected = rejectedEarnings,
            earnedLost = lostEarnings,
            avgEarningsPerKmAccepted = if (acceptedDistance > 0) acceptedEarnings / acceptedDistance else 0.0,
            avgEarningsPerHourAccepted = if (acceptedDuration > 0) (acceptedEarnings / acceptedDuration) * 60 else 0.0,
            avgEarningsPerKmRejected = if (rejectedDistance > 0) rejectedEarnings / rejectedDistance else 0.0,
            avgEarningsPerHourRejected = if (rejectedDuration > 0) (rejectedEarnings / rejectedDuration) * 60 else 0.0,
            avgDecisionLatencyMs = avgDecisionLatencyMs,
            totalDistanceAccepted = acceptedDistance,
            totalDurationAccepted = acceptedDuration,
            totalDistanceRejected = rejectedDistance,
            totalDurationRejected = rejectedDuration,
            pendingRate = if (rides.isNotEmpty()) (pending.size.toDouble() / rides.size) * 100 else 0.0
        )
    }
}
