package com.aura.agent

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

data class SolarSnapshot(
    val sunriseText: String,
    val sunsetText: String,
    val sunriseMillis: Long?,
    val sunsetMillis: Long?
)

object SolarCalculator {
    private const val DEG_TO_RAD = Math.PI / 180.0
    private const val RAD_TO_DEG = 180.0 / Math.PI

    private fun calcEventUtcMinutes(dayOfYear: Int, lat: Double, lng: Double, isSunrise: Boolean): Double? {
        val lngHour = lng / 15.0
        val t = dayOfYear + ((if (isSunrise) 6.0 else 18.0) - lngHour) / 24.0
        val m = 0.9856 * t - 3.289
        var l = m + 1.916 * sin(m * DEG_TO_RAD) + 0.02 * sin(2 * m * DEG_TO_RAD) + 282.634
        l = ((l % 360.0) + 360.0) % 360.0

        var ra = RAD_TO_DEG * atan(0.91764 * tan(l * DEG_TO_RAD))
        ra = ((ra % 360.0) + 360.0) % 360.0
        val lQuad = floor(l / 90.0) * 90.0
        val raQuad = floor(ra / 90.0) * 90.0
        ra = (ra + (lQuad - raQuad)) / 15.0

        val sinDec = 0.39782 * sin(l * DEG_TO_RAD)
        val cosDec = cos(asin(sinDec))
        val cosH = (cos(90.833 * DEG_TO_RAD) - sinDec * sin(lat * DEG_TO_RAD)) /
            (cosDec * cos(lat * DEG_TO_RAD))
        if (cosH > 1.0 || cosH < -1.0) return null

        val hDeg = if (isSunrise) 360.0 - RAD_TO_DEG * acos(cosH) else RAD_TO_DEG * acos(cosH)
        val h = hDeg / 15.0
        val localT = h + ra - 0.06571 * t - 6.622
        var ut = localT - lngHour
        ut = ((ut % 24.0) + 24.0) % 24.0
        return ut * 60.0
    }

    fun calculate(lat: Double, lng: Double, now: Date = Date()): SolarSnapshot {
        val calUtc = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        calUtc.time = now
        val doy = calUtc.get(Calendar.DAY_OF_YEAR)
        val dayStartUtc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(calUtc.get(Calendar.YEAR), calUtc.get(Calendar.MONTH), calUtc.get(Calendar.DAY_OF_MONTH), 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val riseMin = calcEventUtcMinutes(doy, lat, lng, true)
        val setMin = calcEventUtcMinutes(doy, lat, lng, false)
        val fmt = SimpleDateFormat("hh:mm a", Locale.getDefault())

        fun toMillis(min: Double?): Long? {
            if (min == null) return null
            var ms = dayStartUtc + (min * 60_000.0).toLong()
            val diffH = (ms - now.time) / 3_600_000.0
            if (diffH < -14.0) ms += 86_400_000L
            if (diffH > 14.0) ms -= 86_400_000L
            return ms
        }

        val riseMs = toMillis(riseMin)
        val setMs = toMillis(setMin)
        return SolarSnapshot(
            sunriseText = riseMs?.let { fmt.format(Date(it)) } ?: "—",
            sunsetText = setMs?.let { fmt.format(Date(it)) } ?: "—",
            sunriseMillis = riseMs,
            sunsetMillis = setMs
        )
    }
}
