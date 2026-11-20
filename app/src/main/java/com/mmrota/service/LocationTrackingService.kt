package com.mmrota.service

import android.app.Service
import android.content.Intent
import android.location.Location
import android.os.IBinder
import android.os.Looper
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LocationTrackingService @Inject constructor() : Service(), CoroutineScope {
    private var fusedLocationClient: FusedLocationProviderClient? = null
    private var locationCallback: LocationCallback? = null
    private val _currentLocation = MutableStateFlow<Location?>(null)
    val currentLocation = _currentLocation.asStateFlow()
    private var isTracking = false

    override val coroutineContext = Dispatchers.Main

    override fun onCreate() {
        super.onCreate()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        setupLocationCallback()
    }

    private fun setupLocationCallback() {
        locationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                locationResult.lastLocation?.let { location ->
                    _currentLocation.value = location
                }
            }
        }
    }

    fun startTracking(settings: com.mmrota.data.model.UserSettings) {
        if (isTracking) return

        val locationRequest = LocationRequest.create().apply {
            interval = settings.locationUpdateIntervalMs
            fastestInterval = settings.locationUpdateIntervalMs / 2
            priority = Priority.PRIORITY_HIGH_ACCURACY
            maxWaitTime = settings.locationUpdateIntervalMs * 2
        }

        try {
            fusedLocationClient?.requestLocationUpdates(
                locationRequest,
                locationCallback!!,
                Looper.getMainLooper()
            )
            isTracking = true
        } catch (e: SecurityException) {
            // Permission not granted
        }
    }

    fun stopTracking() {
        if (!isTracking) return

        fusedLocationClient?.removeLocationUpdates(locationCallback!!)
        isTracking = false
    }

    fun getLastKnownLocation(): Location? {
        return _currentLocation.value
    }

    override fun onDestroy() {
        stopTracking()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}