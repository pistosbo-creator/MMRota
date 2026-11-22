package com.mmrota.data.repository

import com.mmrota.data.db.OutcomeStatRow
import com.mmrota.data.db.PlatformOutcomeRow
import com.mmrota.data.db.RideDao
import com.mmrota.data.db.SettingsDao
import com.mmrota.data.model.DailySummary
import com.mmrota.data.model.MonthlySummary
import com.mmrota.data.model.RideOffer
import com.mmrota.data.model.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RideRepository @Inject constructor(
    private val rideDao: RideDao,
    private val settingsDao: SettingsDao
) {
    // Ride Offers
    suspend fun insertRide(ride: RideOffer) = rideDao.insertRide(ride)

    suspend fun insertRides(rides: List<RideOffer>) = rideDao.insertRides(rides)

    suspend fun updateRide(ride: RideOffer) = rideDao.updateRide(ride)

    suspend fun getRideById(id: String) = rideDao.getRideById(id)

    suspend fun getRidesPaged(limit: Int, offset: Int) = rideDao.getRidesPaged(limit, offset)

    suspend fun getRidesByDateRange(startTime: Long, endTime: Long) = rideDao.getRidesByDateRange(startTime, endTime)

    fun getRidesByDateRangeFlow(startTime: Long, endTime: Long): Flow<List<RideOffer>> =
        rideDao.getRidesByDateRangeFlow(startTime, endTime)

    suspend fun getRidesByPlatform(platform: String, startTime: Long, endTime: Long) =
        rideDao.getRidesByPlatform(platform, startTime, endTime)

    suspend fun getRideCountByDateRange(startTime: Long, endTime: Long) =
        rideDao.getRideCountByDateRange(startTime, endTime)

    suspend fun getOutcomeStats(startTime: Long, endTime: Long): List<OutcomeStatRow> =
        rideDao.getOutcomeStats(startTime, endTime)

    suspend fun getPlatformOutcomeStats(startTime: Long, endTime: Long): List<PlatformOutcomeRow> =
        rideDao.getPlatformOutcomeStats(startTime, endTime)

    suspend fun getAvgDecisionLatencyMs(startTime: Long, endTime: Long): Double? =
        rideDao.getAvgDecisionLatencyMs(startTime, endTime)

    suspend fun getPendingCountByDateRange(startTime: Long, endTime: Long): Int =
        rideDao.getPendingCountByDateRange(startTime, endTime)

    suspend fun getPlatformsByDateRange(startTime: Long, endTime: Long): List<String> =
        rideDao.getPlatformsByDateRange(startTime, endTime)

    suspend fun getAcceptedRideCountByDateRange(startTime: Long, endTime: Long) =
        rideDao.getAcceptedRideCountByDateRange(startTime, endTime)

    suspend fun getRejectedRideCountByDateRange(startTime: Long, endTime: Long) =
        rideDao.getRejectedRideCountByDateRange(startTime, endTime)

    suspend fun getAutoRejectedRideCountByDateRange(startTime: Long, endTime: Long) =
        rideDao.getAutoRejectedRideCountByDateRange(startTime, endTime)

    suspend fun getTotalDistanceByDateRange(startTime: Long, endTime: Long) =
        rideDao.getTotalDistanceByDateRange(startTime, endTime) ?: 0.0

    suspend fun getTotalDurationByDateRange(startTime: Long, endTime: Long) =
        rideDao.getTotalDurationByDateRange(startTime, endTime) ?: 0

    suspend fun getTotalEarningsByDateRange(startTime: Long, endTime: Long) =
        rideDao.getTotalEarningsByDateRange(startTime, endTime) ?: 0.0

    suspend fun getTotalNetProfitByDateRange(startTime: Long, endTime: Long) =
        rideDao.getTotalNetProfitByDateRange(startTime, endTime) ?: 0.0

    suspend fun getTotalCostsByDateRange(startTime: Long, endTime: Long) =
        rideDao.getTotalCostsByDateRange(startTime, endTime) ?: 0.0

    suspend fun getAvgEarningsPerKmByDateRange(startTime: Long, endTime: Long) =
        rideDao.getAvgEarningsPerKmByDateRange(startTime, endTime) ?: 0.0

    suspend fun getAvgEarningsPerHourByDateRange(startTime: Long, endTime: Long) =
        rideDao.getAvgEarningsPerHourByDateRange(startTime, endTime) ?: 0.0

    suspend fun getAvgPassengerRatingByDateRange(startTime: Long, endTime: Long) =
        rideDao.getAvgPassengerRatingByDateRange(startTime, endTime) ?: 0.0

    suspend fun getBestRideEarningsByDateRange(startTime: Long, endTime: Long) =
        rideDao.getBestRideEarningsByDateRange(startTime, endTime) ?: 0.0

    suspend fun getWorstRideEarningsByDateRange(startTime: Long, endTime: Long) =
        rideDao.getWorstRideEarningsByDateRange(startTime, endTime) ?: 0.0

    suspend fun getPlatformsUsedByDateRange(startTime: Long, endTime: Long) =
        rideDao.getPlatformsUsedByDateRange(startTime, endTime)

    suspend fun deleteOldRides(beforeTime: Long) = rideDao.deleteOldRides(beforeTime)

    // Daily Summaries
    suspend fun insertDailySummary(summary: DailySummary) = rideDao.insertDailySummary(summary)

    suspend fun getDailySummary(date: String) = rideDao.getDailySummary(date)

    suspend fun getDailySummariesPaged(limit: Int, offset: Int) = rideDao.getDailySummariesPaged(limit, offset)

    suspend fun getDailySummariesByRange(startDate: String, endDate: String) =
        rideDao.getDailySummariesByRange(startDate, endDate)

    fun getDailySummariesByRangeFlow(startDate: String, endDate: String): Flow<List<DailySummary>> =
        rideDao.getDailySummariesByRangeFlow(startDate, endDate)

    suspend fun deleteOldDailySummaries(beforeDate: String) = rideDao.deleteOldDailySummaries(beforeDate)

    // Monthly Summaries
    suspend fun insertMonthlySummary(summary: MonthlySummary) = rideDao.insertMonthlySummary(summary)

    suspend fun getMonthlySummary(yearMonth: String) = rideDao.getMonthlySummary(yearMonth)

    suspend fun getMonthlySummariesPaged(limit: Int, offset: Int) = rideDao.getMonthlySummariesPaged(limit, offset)

    suspend fun getMonthlySummariesByRange(startMonth: String, endMonth: String) =
        rideDao.getMonthlySummariesByRange(startMonth, endMonth)

    // Settings
    suspend fun insertSettings(settings: UserSettings) = settingsDao.insertSettings(settings)

    suspend fun updateSettings(settings: UserSettings) = settingsDao.updateSettings(settings)

    suspend fun getSettings() = settingsDao.getSettings() ?: UserSettings()
}