package com.mmrota.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Entity(tableName = "user_settings")
@Serializable
data class UserSettings(
    @PrimaryKey val id: Int = 1,
    val fuelPricePerLiter: Double = 6.50,
    val vehicleConsumptionKmPerLiter: Double = 12.0,
    val maintenanceCostPerKm: Double = 0.15,
    val insuranceCostPerMonth: Double = 300.0,
    val depreciationCostPerKm: Double = 0.10,
    val otherFixedCostsPerMonth: Double = 100.0,
    val minEarningsPerKm: Double = 2.50,
    val minEarningsPerHour: Double = 30.0,
    val minPassengerRating: Double = 4.5,
    val minNetProfit: Double = 5.0,
    val maxPickupDistanceKm: Double = 5.0,
    val autoRejectEnabled: Boolean = false,
    val autoRejectLowEarningsPerKm: Boolean = true,
    val autoRejectLowEarningsPerHour: Boolean = true,
    val autoRejectLowPassengerRating: Boolean = true,
    val autoRejectLowNetProfit: Boolean = true,
    val autoRejectLongPickup: Boolean = true,
    val autoRejectUnfavorableSurge: Boolean = false,
    val enabledPlatforms: String = "uber,99,indriver,bolt",
    val platformPriority: String = "uber,99,indriver,bolt",
    val showEarningsPerKm: Boolean = true,
    val showEarningsPerHour: Boolean = true,
    val showNetProfit: Boolean = true,
    val showPassengerRating: Boolean = true,
    val showPickupDistance: Boolean = true,
    val useDarkTheme: Boolean = false,
    val useSystemTheme: Boolean = true,
    val fontSize: Float = 1.0f,
    val compactMode: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val accessibilityEnabled: Boolean = false,
    val showRideNotification: Boolean = true,
    val showSummaryNotification: Boolean = true,
    val summaryNotificationIntervalMinutes: Int = 60,
    val overlayEnabled: Boolean = true,
    val overlayPosition: Int = 0,
    val overlaySize: Float = 1.0f,
    val overlayTransparency: Float = 0.9f,
    val overlayShowEarningsPerKm: Boolean = true,
    val overlayShowEarningsPerHour: Boolean = true,
    val overlayShowNetProfit: Boolean = true,
    val overlayShowRating: Boolean = true,
    val overlayShowPlatform: Boolean = true,
    val overlayShowTimer: Boolean = true,
    val autoPauseEnabled: Boolean = true,
    val autoPausePlatforms: String = "uber,99",
    val autoPauseDelaySeconds: Int = 3,
    val workScheduleEnabled: Boolean = false,
    val workStartTime: String = "06:00",
    val workEndTime: String = "23:00",
    val workDays: String = "1,2,3,4,5,6,7",
    val autoExportEnabled: Boolean = false,
    val exportFormat: String = "csv",
    val exportFrequency: String = "weekly",
    val exportDestination: String = "",
    val gpsAccuracyThreshold: Float = 50.0f,
    val locationUpdateIntervalMs: Long = 5000,
    val backgroundTrackingEnabled: Boolean = true,
    val batteryOptimizationIgnored: Boolean = false,
    val debugMode: Boolean = false,
    /** Quando true, a captura de tela (OCR por MediaProjection) fica ativa como reforço. */
    val screenCaptureEnabled: Boolean = false,
    val language: String = "pt",
    val currency: String = "BRL",
    val timezone: String = "America/Sao_Paulo"
)

enum class ExportFormat(val id: String, val label: String, val extension: String) {
    CSV("csv", "CSV", "csv"),
    JSON("json", "JSON", "json"),
    EXCEL("excel", "Excel", "xlsx");
}

enum class ExportFrequency(val id: String, val label: String) {
    DAILY("daily", "Diário"),
    WEEKLY("weekly", "Semanal"),
    MONTHLY("monthly", "Mensal");
}

enum class OverlayPosition(val id: Int, val label: String) {
    TOP_LEFT(0, "Canto superior esquerdo"),
    TOP_RIGHT(1, "Canto superior direito"),
    BOTTOM_LEFT(2, "Canto inferior esquerdo"),
    BOTTOM_RIGHT(3, "Canto inferior direito");
}