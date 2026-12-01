package com.mmrota.service

import com.mmrota.data.model.Platform
import com.mmrota.data.model.RideOffer
import com.mmrota.data.model.UserSettings
import com.mmrota.data.model.RejectionReason
import com.mmrota.data.model.costPerKm
import com.mmrota.data.model.estimatedHourlyCost
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RideCalculationService @Inject constructor() {

    fun calculateRideMetrics(ride: RideOffer, settings: UserSettings): RideOffer {
        val costPerKm = settings.costPerKm
        val operationalCosts = ride.totalDistanceKm * costPerKm
        val netProfit = ride.estimatedEarnings - operationalCosts

        return ride.copy(
            costPerKm = costPerKm,
            operationalCosts = operationalCosts,
            netProfit = netProfit
        )
    }

    fun shouldAutoReject(ride: RideOffer, settings: UserSettings): Pair<Boolean, RejectionReason?> {
        if (!settings.autoRejectEnabled) {
            return Pair(false, null)
        }

        // Oferta com distância zero ou muito baixa não é uma corrida real.
        if (ride.totalDistanceKm < OfferParser.MIN_KM && ride.estimatedDurationMinutes < 1) {
            return Pair(true, RejectionReason.AUTO_REJECT_FILTER)
        }

        // Check earnings per km
        if (settings.autoRejectLowEarningsPerKm && ride.earningsPerKm < settings.minEarningsPerKm) {
            return Pair(true, RejectionReason.LOW_EARNINGS_PER_KM)
        }

        // Check earnings per hour
        if (settings.autoRejectLowEarningsPerHour && ride.earningsPerHour < settings.minEarningsPerHour) {
            return Pair(true, RejectionReason.LOW_EARNINGS_PER_HOUR)
        }

        // Check passenger rating
        if (settings.autoRejectLowPassengerRating && ride.passengerRating < settings.minPassengerRating) {
            return Pair(true, RejectionReason.LOW_PASSENGER_RATING)
        }

        // Check net profit
        if (settings.autoRejectLowNetProfit && ride.netProfit < settings.minNetProfit) {
            return Pair(true, RejectionReason.LOW_NET_PROFIT)
        }

        // Check pickup distance
        if (settings.autoRejectLongPickup && ride.pickupDistanceKm > settings.maxPickupDistanceKm) {
            return Pair(true, RejectionReason.LONG_DISTANCE_PICKUP)
        }

        // Check surge multiplier
        if (settings.autoRejectUnfavorableSurge && ride.surgeMultiplier < 1.0) {
            return Pair(true, RejectionReason.UNFAVORABLE_SURGE)
        }

        return Pair(false, null)
    }

    fun getProfitabilityLevel(ride: RideOffer): com.mmrota.data.model.ProfitabilityLevel {
        val profitMargin = if (ride.estimatedEarnings > 0) ride.netProfit / ride.estimatedEarnings else 0.0
        return when {
            profitMargin >= 0.3 -> com.mmrota.data.model.ProfitabilityLevel.HIGH
            profitMargin >= 0.15 -> com.mmrota.data.model.ProfitabilityLevel.MEDIUM
            profitMargin >= 0.0 -> com.mmrota.data.model.ProfitabilityLevel.LOW
            else -> com.mmrota.data.model.ProfitabilityLevel.LOSS
        }
    }

    fun formatCurrency(amount: Double, currency: String = "BRL"): String {
        return when (currency) {
            "BRL" -> String.format("R$ %.2f", amount)
            "USD" -> String.format("$ %.2f", amount)
            "EUR" -> String.format("€ %.2f", amount)
            else -> String.format("%.2f", amount)
        }
    }

    fun calculateEstimatedHourlyCost(settings: UserSettings): Double {
        return settings.estimatedHourlyCost
    }

    fun calculateBreakEvenEarningsPerKm(settings: UserSettings): Double {
        return settings.costPerKm
    }

    fun calculateBreakEvenEarningsPerHour(settings: UserSettings): Double {
        return settings.estimatedHourlyCost
    }
}