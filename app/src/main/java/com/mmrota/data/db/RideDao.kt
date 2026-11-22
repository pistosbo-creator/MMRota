package com.mmrota.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import com.mmrota.data.model.DailySummary
import com.mmrota.data.model.MonthlySummary
import com.mmrota.data.model.RideOffer

/** Agregado por resultado observado (aceita/recusada/perdida/pendente). */
data class OutcomeStatRow(
    val outcome: String?,
    val cnt: Int,
    val earnings: Double?
)

/** Mesmo agregado, quebrado por plataforma. */
data class PlatformOutcomeRow(
    val platform: String?,
    val outcome: String?,
    val cnt: Int,
    val earnings: Double?
)

@Dao
interface RideDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRide(ride: RideOffer): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRides(rides: List<RideOffer>)

    @Update
    suspend fun updateRide(ride: RideOffer): Int

    @Query("SELECT * FROM ride_offers WHERE id = :id")
    suspend fun getRideById(id: String): RideOffer?

    @Query("SELECT * FROM ride_offers ORDER BY timestamp DESC LIMIT :limit OFFSET :offset")
    suspend fun getRidesPaged(limit: Int, offset: Int): List<RideOffer>

    @Query("SELECT * FROM ride_offers WHERE timestamp >= :startTime AND timestamp <= :endTime ORDER BY timestamp DESC")
    suspend fun getRidesByDateRange(startTime: Long, endTime: Long): List<RideOffer>

    @Query("SELECT * FROM ride_offers WHERE timestamp >= :startTime AND timestamp <= :endTime ORDER BY timestamp DESC")
    fun getRidesByDateRangeFlow(startTime: Long, endTime: Long): Flow<List<RideOffer>>

    @Query("SELECT * FROM ride_offers WHERE platform = :platform AND timestamp >= :startTime AND timestamp <= :endTime ORDER BY timestamp DESC")
    suspend fun getRidesByPlatform(platform: String, startTime: Long, endTime: Long): List<RideOffer>

    @Query("SELECT COUNT(*) FROM ride_offers WHERE timestamp >= :startTime AND timestamp <= :endTime")
    suspend fun getRideCountByDateRange(startTime: Long, endTime: Long): Int

    @Query("SELECT outcome, COUNT(*) as cnt, SUM(estimatedEarnings) as earnings " +
           "FROM ride_offers WHERE timestamp >= :startTime AND timestamp <= :endTime GROUP BY outcome")
    suspend fun getOutcomeStats(startTime: Long, endTime: Long): List<OutcomeStatRow>

    @Query("SELECT platform, outcome, COUNT(*) as cnt, SUM(estimatedEarnings) as earnings " +
           "FROM ride_offers WHERE timestamp >= :startTime AND timestamp <= :endTime GROUP BY platform, outcome")
    suspend fun getPlatformOutcomeStats(startTime: Long, endTime: Long): List<PlatformOutcomeRow>

    @Query("SELECT AVG(decisionLatencyMs) FROM ride_offers WHERE timestamp >= :startTime AND timestamp <= :endTime " +
           "AND outcome IN ('aceita','recusada') AND decisionLatencyMs > 0")
    suspend fun getAvgDecisionLatencyMs(startTime: Long, endTime: Long): Double?

    @Query("SELECT COUNT(*) FROM ride_offers WHERE timestamp >= :startTime AND timestamp <= :endTime AND outcome = 'pendente'")
    suspend fun getPendingCountByDateRange(startTime: Long, endTime: Long): Int

    @Query("SELECT DISTINCT platform FROM ride_offers WHERE timestamp >= :startTime AND timestamp <= :endTime")
    suspend fun getPlatformsByDateRange(startTime: Long, endTime: Long): List<String>

    /**
     * Fecha ofertas que ficaram "pendentes" porque o app morreu antes do
     * prazo de expiração terminar (senão elas nunca saem do relatório).
     */
    @Query(
        "UPDATE ride_offers SET outcome = 'perdida', isRejected = 1, decidedAt = :now, " +
            "decisionLatencyMs = (:now - timestamp) WHERE outcome = 'pendente' AND timestamp < :cutoff"
    )
    suspend fun expirePendingOffers(cutoff: Long, now: Long): Int

    @Query("SELECT COUNT(*) FROM ride_offers WHERE isAccepted = 1 AND timestamp >= :startTime AND timestamp <= :endTime")
    suspend fun getAcceptedRideCountByDateRange(startTime: Long, endTime: Long): Int

    @Query("SELECT COUNT(*) FROM ride_offers WHERE isRejected = 1 AND timestamp >= :startTime AND timestamp <= :endTime")
    suspend fun getRejectedRideCountByDateRange(startTime: Long, endTime: Long): Int

    @Query("SELECT COUNT(*) FROM ride_offers WHERE autoRejected = 1 AND timestamp >= :startTime AND timestamp <= :endTime")
    suspend fun getAutoRejectedRideCountByDateRange(startTime: Long, endTime: Long): Int

    @Query("SELECT SUM(distanceKm) FROM ride_offers WHERE timestamp >= :startTime AND timestamp <= :endTime")
    suspend fun getTotalDistanceByDateRange(startTime: Long, endTime: Long): Double?

    @Query("SELECT SUM(estimatedDurationMinutes) FROM ride_offers WHERE timestamp >= :startTime AND timestamp <= :endTime")
    suspend fun getTotalDurationByDateRange(startTime: Long, endTime: Long): Int?

    @Query("SELECT SUM(estimatedEarnings) FROM ride_offers WHERE timestamp >= :startTime AND timestamp <= :endTime")
    suspend fun getTotalEarningsByDateRange(startTime: Long, endTime: Long): Double?

    @Query("SELECT SUM(netProfit) FROM ride_offers WHERE timestamp >= :startTime AND timestamp <= :endTime")
    suspend fun getTotalNetProfitByDateRange(startTime: Long, endTime: Long): Double?

    @Query("SELECT SUM(operationalCosts) FROM ride_offers WHERE timestamp >= :startTime AND timestamp <= :endTime")
    suspend fun getTotalCostsByDateRange(startTime: Long, endTime: Long): Double?

    @Query("SELECT AVG(estimatedEarnings / distanceKm) FROM ride_offers WHERE timestamp >= :startTime AND timestamp <= :endTime AND isAccepted = 1 AND distanceKm > 0")
    suspend fun getAvgEarningsPerKmByDateRange(startTime: Long, endTime: Long): Double?

    @Query("SELECT AVG((estimatedEarnings / estimatedDurationMinutes) * 60.0) FROM ride_offers WHERE timestamp >= :startTime AND timestamp <= :endTime AND isAccepted = 1 AND estimatedDurationMinutes > 0")
    suspend fun getAvgEarningsPerHourByDateRange(startTime: Long, endTime: Long): Double?

    @Query("SELECT AVG(passengerRating) FROM ride_offers WHERE timestamp >= :startTime AND timestamp <= :endTime AND isAccepted = 1")
    suspend fun getAvgPassengerRatingByDateRange(startTime: Long, endTime: Long): Double?

    @Query("SELECT MAX(estimatedEarnings) FROM ride_offers WHERE timestamp >= :startTime AND timestamp <= :endTime AND isAccepted = 1")
    suspend fun getBestRideEarningsByDateRange(startTime: Long, endTime: Long): Double?

    @Query("SELECT MIN(estimatedEarnings) FROM ride_offers WHERE timestamp >= :startTime AND timestamp <= :endTime AND isAccepted = 1")
    suspend fun getWorstRideEarningsByDateRange(startTime: Long, endTime: Long): Double?

    @Query("SELECT DISTINCT platform FROM ride_offers WHERE timestamp >= :startTime AND timestamp <= :endTime")
    suspend fun getPlatformsUsedByDateRange(startTime: Long, endTime: Long): List<String>

    @Query("DELETE FROM ride_offers WHERE timestamp < :beforeTime")
    suspend fun deleteOldRides(beforeTime: Long): Int

    // Daily Summaries
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDailySummary(summary: DailySummary): Long

    @Query("SELECT * FROM daily_summaries WHERE date = :date")
    suspend fun getDailySummary(date: String): DailySummary?

    @Query("SELECT * FROM daily_summaries ORDER BY date DESC LIMIT :limit OFFSET :offset")
    suspend fun getDailySummariesPaged(limit: Int, offset: Int): List<DailySummary>

    @Query("SELECT * FROM daily_summaries WHERE date >= :startDate AND date <= :endDate ORDER BY date DESC")
    suspend fun getDailySummariesByRange(startDate: String, endDate: String): List<DailySummary>

    @Query("SELECT * FROM daily_summaries WHERE date >= :startDate AND date <= :endDate ORDER BY date DESC")
    fun getDailySummariesByRangeFlow(startDate: String, endDate: String): Flow<List<DailySummary>>

    @Query("DELETE FROM daily_summaries WHERE date < :beforeDate")
    suspend fun deleteOldDailySummaries(beforeDate: String): Int

    // Monthly Summaries
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMonthlySummary(summary: MonthlySummary): Long

    @Query("SELECT * FROM monthly_summaries WHERE yearMonth = :yearMonth")
    suspend fun getMonthlySummary(yearMonth: String): MonthlySummary?

    @Query("SELECT * FROM monthly_summaries ORDER BY yearMonth DESC LIMIT :limit OFFSET :offset")
    suspend fun getMonthlySummariesPaged(limit: Int, offset: Int): List<MonthlySummary>

    @Query("SELECT * FROM monthly_summaries WHERE yearMonth >= :startMonth AND yearMonth <= :endMonth ORDER BY yearMonth DESC")
    suspend fun getMonthlySummariesByRange(startMonth: String, endMonth: String): List<MonthlySummary>
}