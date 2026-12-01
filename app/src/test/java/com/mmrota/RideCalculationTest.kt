package com.mmrota

import com.mmrota.data.model.Platform
import com.mmrota.data.model.RejectionReason
import com.mmrota.data.model.RideOffer
import com.mmrota.data.model.UserSettings
import com.mmrota.data.model.costPerKm
import com.mmrota.service.RideCalculationService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RideCalculationTest {

    private val service = RideCalculationService()

    private fun ride(
        distance: Double = 10.0,
        minutes: Int = 20,
        earnings: Double = 30.0,
        rating: Double = 4.9,
        pickupDistanceKm: Double = 0.0
    ) = RideOffer(
        id = "1",
        platform = Platform.UBER,
        distanceKm = distance,
        estimatedDurationMinutes = minutes,
        pickupLocation = "A",
        dropoffLocation = "B",
        estimatedEarnings = earnings,
        passengerRating = rating,
        passengerName = "Teste",
        pickupDistanceKm = pickupDistanceKm
    )

    @Test
    fun `calcula custo por km a partir dos dados do veiculo`() {
        val settings = UserSettings(
            fuelPricePerLiter = 6.0,
            vehicleConsumptionKmPerLiter = 10.0,
            maintenanceCostPerKm = 0.20,
            depreciationCostPerKm = 0.10
        )
        assertEquals(0.90, settings.costPerKm, 0.0001)
    }

    @Test
    fun `calcula lucro liquido descontando custo operacional`() {
        val settings = UserSettings(
            fuelPricePerLiter = 6.0,
            vehicleConsumptionKmPerLiter = 10.0,
            maintenanceCostPerKm = 0.20,
            depreciationCostPerKm = 0.10
        )
        val result = service.calculateRideMetrics(ride(distance = 10.0, earnings = 30.0), settings)
        assertEquals(9.0, result.operationalCosts, 0.0001)
        assertEquals(21.0, result.netProfit, 0.0001)
        assertEquals(3.0, result.earningsPerKm, 0.0001)
        assertEquals(90.0, result.earningsPerHour, 0.0001)
    }

    @Test
    fun `inclui distancia de embarque no custo e no ganho por km`() {
        val settings = UserSettings(
            fuelPricePerLiter = 6.0,
            vehicleConsumptionKmPerLiter = 10.0,
            maintenanceCostPerKm = 0.20,
            depreciationCostPerKm = 0.10
        )
        val result = service.calculateRideMetrics(
            ride(distance = 10.0, pickupDistanceKm = 5.0, earnings = 30.0),
            settings
        )

        assertEquals(13.5, result.operationalCosts, 0.0001)
        assertEquals(16.5, result.netProfit, 0.0001)
        assertEquals(2.0, result.earningsPerKm, 0.0001)
        assertEquals(result.earningsPerKm, result.earningsPerTotalKm, 0.0001)
    }

    @Test
    fun `recusa corrida com ganho por km abaixo do minimo`() {
        // A recusa automática vem desligada por padrão; o teste é da regra.
        val settings = UserSettings(
            autoRejectEnabled = true,
            minEarningsPerKm = 2.5,
            minEarningsPerHour = 30.0
        )
        val calculated = service.calculateRideMetrics(ride(distance = 20.0, earnings = 20.0), settings)
        val (reject, reason) = service.shouldAutoReject(calculated, settings)
        assertTrue(reject)
        assertEquals(RejectionReason.LOW_EARNINGS_PER_KM, reason)
    }

    @Test
    fun `recusa por ganho por km quando embarque reduz ganho total`() {
        val settings = UserSettings(
            autoRejectEnabled = true,
            minEarningsPerKm = 2.5,
            minEarningsPerHour = 10.0
        )
        val calculated = service.calculateRideMetrics(
            ride(distance = 10.0, pickupDistanceKm = 5.0, earnings = 30.0),
            settings
        )
        val (reject, reason) = service.shouldAutoReject(calculated, settings)
        assertTrue(reject)
        assertEquals(RejectionReason.LOW_EARNINGS_PER_KM, reason)
    }

    @Test
    fun `aceita corrida lucrativa`() {
        val settings = UserSettings(
            fuelPricePerLiter = 6.0,
            vehicleConsumptionKmPerLiter = 12.0,
            maintenanceCostPerKm = 0.1,
            depreciationCostPerKm = 0.05,
            minEarningsPerKm = 2.0,
            minEarningsPerHour = 25.0,
            minNetProfit = 3.0
        )
        val calculated = service.calculateRideMetrics(ride(distance = 8.0, minutes = 15, earnings = 30.0), settings)
        val (reject, _) = service.shouldAutoReject(calculated, settings)
        assertFalse(reject)
    }

    @Test
    fun `recusa passageiro com nota baixa`() {
        val settings = UserSettings(autoRejectEnabled = true, minPassengerRating = 4.5)
        val calculated = service.calculateRideMetrics(ride(rating = 3.9), settings)
        val (reject, reason) = service.shouldAutoReject(calculated, settings)
        assertTrue(reject)
        assertEquals(RejectionReason.LOW_PASSENGER_RATING, reason)
    }

    @Test
    fun `nao recusa quando recusa automatica esta desligada`() {
        val settings = UserSettings(autoRejectEnabled = false)
        val calculated = service.calculateRideMetrics(ride(distance = 50.0, earnings = 10.0, rating = 1.0), settings)
        val (reject, reason) = service.shouldAutoReject(calculated, settings)
        assertFalse(reject)
        assertNull(reason)
    }
}
