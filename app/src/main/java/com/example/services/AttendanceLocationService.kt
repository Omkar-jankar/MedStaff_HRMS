package com.example.services

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationCompat
import com.example.models.LocationReading
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

interface AttendanceLocationProvider {
    fun hasLocationPermission(): Boolean
    fun isLocationEnabled(): Boolean
    suspend fun getCurrentFreshLocation(): Result<LocationReading>
}

/**
 * Foreground-only high-accuracy GPS provider using Google Play Services FusedLocationProviderClient.
 * Never falls back to stale last-known coordinates or hardcoded locations.
 */
class FusedAttendanceLocationProvider(
    private val context: Context,
) : AttendanceLocationProvider {

    private val appContext = context.applicationContext
    private val fusedClient = LocationServices.getFusedLocationProviderClient(appContext)
    private val locationManager = appContext.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    override fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    override fun isLocationEnabled(): Boolean = runCatching {
        locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
            locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    }.getOrDefault(false)

    @SuppressLint("MissingPermission")
    override suspend fun getCurrentFreshLocation(): Result<LocationReading> {
        if (!hasLocationPermission()) {
            return Result.failure(SecurityException("Location permission is required to verify your attendance location."))
        }
        if (!isLocationEnabled()) {
            return Result.failure(IllegalStateException("Device GPS/Location services are turned off. Please enable Location and try again."))
        }
        return try {
            val reading = suspendCancellableCoroutine<Location?> { cont ->
                val cts = CancellationTokenSource()
                cont.invokeOnCancellation { cts.cancel() }
                fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
                    .addOnSuccessListener { loc ->
                        if (cont.isActive) cont.resume(loc)
                    }
                    .addOnFailureListener { exc ->
                        if (cont.isActive) cont.resume(null)
                        android.util.Log.w("AttendanceLocation", "getCurrentLocation failed: ${exc.message}")
                    }
            }
            if (reading == null) {
                Result.failure(IllegalStateException("Unable to obtain a fresh GPS reading. Move to an open area and retry."))
            } else {
                Result.success(
                    LocationReading(
                        latitude = reading.latitude,
                        longitude = reading.longitude,
                        accuracyMeters = reading.accuracy,
                        timestampEpochMs = reading.time,
                        isMockLocation = LocationCompat.isMock(reading),
                        provider = reading.provider.orEmpty(),
                    ),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
