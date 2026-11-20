package com.mmrota.data.model

/** Custo variável por km rodado (combustível + manutenção + depreciação). */
val UserSettings.costPerKm: Double
    get() {
        val fuelCostPerKm = if (vehicleConsumptionKmPerLiter > 0) fuelPricePerLiter / vehicleConsumptionKmPerLiter else 0.0
        return fuelCostPerKm + maintenanceCostPerKm + depreciationCostPerKm
    }

/** Custo estimado por hora, assumindo ~30 km/h de média. */
val UserSettings.estimatedHourlyCost: Double
    get() {
        val monthlyKm = 3000.0
        val fixedCostPerKm = (insuranceCostPerMonth + otherFixedCostsPerMonth) / monthlyKm
        return (costPerKm + fixedCostPerKm) * 30.0
    }

val UserSettings.enabledPlatformList: List<Platform>
    get() = enabledPlatforms.split(",").map { Platform.fromString(it) }.filter { it != Platform.OTHER }

val UserSettings.platformPriorityList: List<Platform>
    get() = platformPriority.split(",").map { Platform.fromString(it) }.filter { it != Platform.OTHER }

val UserSettings.autoPausePlatformList: List<Platform>
    get() = autoPausePlatforms.split(",").map { Platform.fromString(it) }.filter { it != Platform.OTHER }

val UserSettings.workDaysList: List<Int>
    get() = workDays.split(",").mapNotNull { it.trim().toIntOrNull() }
