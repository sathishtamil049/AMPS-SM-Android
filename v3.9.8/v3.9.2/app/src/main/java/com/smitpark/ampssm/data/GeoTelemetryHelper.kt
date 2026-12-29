package com.smitpark.ampssm.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.smitpark.ampssm.BuildConfig
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

/**
 * Collects device metadata and GPS/Network geo-location (when permitted)
 * for both Society and Demo accounts. Zero Google Play Services dependency.
 */
object GeoTelemetryHelper {
    private const val PREFS_NAME = "amps_sm_native_api"

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun getOrCreateDeviceId(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getString("amps_device_uuid", "").orEmpty().trim()
        if (existing.isNotEmpty()) return existing
        val created = "and_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        prefs.edit().putString("amps_device_uuid", created).apply()
        return created
    }

    @SuppressLint("MissingPermission")
    fun getBestKnownLocation(context: Context): Location? {
        if (!hasLocationPermission(context)) return null
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
            val providers = listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            )
            var best: Location? = null
            for (p in providers) {
                val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull() ?: continue
                if (best == null || loc.time > best.time || (loc.accuracy > 0f && best.accuracy > 0f && loc.accuracy < best.accuracy)) {
                    best = loc
                }
            }
            best
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun reverseGeocodeSafe(context: Context, lat: Double, lng: Double): String {
        return try {
            if (!Geocoder.isPresent()) return ""
            val gc = Geocoder(context, Locale.getDefault())
            val list = gc.getFromLocation(lat, lng, 1)
            val a = list?.firstOrNull() ?: return ""
            listOfNotNull(
                a.subLocality?.takeIf { it.isNotBlank() },
                a.locality?.takeIf { it.isNotBlank() },
                a.subAdminArea?.takeIf { it.isNotBlank() },
                a.adminArea?.takeIf { it.isNotBlank() },
                a.postalCode?.takeIf { it.isNotBlank() }
            ).distinct().joinToString(", ").take(240)
        } catch (_: Exception) {
            ""
        }
    }

    fun buildTelemetryJson(context: Context, eventType: String): JSONObject {
        val loc = getBestKnownLocation(context)
        val addr = if (loc != null) reverseGeocodeSafe(context, loc.latitude, loc.longitude) else ""
        val manufacturer = (Build.MANUFACTURER ?: "").trim()
        val model = (Build.MODEL ?: "").trim()
        val devName = if (model.startsWith(manufacturer, ignoreCase = true)) model else "$manufacturer $model".trim()
        return JSONObject().apply {
            put("event_type", eventType)
            put("device_id", getOrCreateDeviceId(context))
            put("device_model", devName.ifBlank { "Android Device" })
            put("android_version", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            put("app_version", "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            if (loc != null) {
                put("latitude", loc.latitude)
                put("longitude", loc.longitude)
                put("accuracy_m", loc.accuracy.toDouble())
                put("location_provider", loc.provider ?: "unknown")
                if (addr.isNotBlank()) put("geo_address", addr)
            }
        }
    }

    fun attachToJson(context: Context, target: JSONObject, eventType: String) {
        val t = buildTelemetryJson(context, eventType)
        val keys = t.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (!target.has(k)) {
                target.put(k, t.get(k))
            }
        }
    }
}
