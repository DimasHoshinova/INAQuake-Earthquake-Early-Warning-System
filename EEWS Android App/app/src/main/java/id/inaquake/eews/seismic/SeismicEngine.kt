package id.inaquake.eews.seismic

import id.inaquake.eews.model.AlertLevel
import id.inaquake.eews.model.CoastalSegment
import id.inaquake.eews.model.EarthquakeEvent
import id.inaquake.eews.model.SeismicEstimate
import id.inaquake.eews.model.TsunamiWarningZone
import id.inaquake.eews.model.UserLocation
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object SeismicEngine {
    const val P_WAVE_SPEED_KMS = 6.0
    const val S_WAVE_SPEED_KMS = 3.5
    private const val EARTH_RADIUS_KM = 6371.0

    fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)

        val a = sin(dLat / 2).pow(2) + cos(rLat1) * cos(rLat2) * sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(max(0.0, 1.0 - a)))
        return EARTH_RADIUS_KM * c
    }

    fun calculateEstimate(event: EarthquakeEvent, user: UserLocation): SeismicEstimate {
        val epiKm = haversineKm(event.latitude, event.longitude, user.latitude, user.longitude)
        val hypoKm = hypot(epiKm, max(1.0, event.depthKm))

        val pSec = hypoKm / P_WAVE_SPEED_KMS
        val sSec = hypoKm / S_WAVE_SPEED_KMS

        val safeDepth = max(8.0, event.depthKm)
        val rEff = sqrt(epiKm * epiKm + safeDepth * safeDepth + 100.0)
        val depthPenalty = 0.006 * max(0.0, event.depthKm - 35.0)
        val rawMmi = (1.45 * event.magnitude - 3.15 * log10(rEff) - 0.0035 * rEff + 2.25 - depthPenalty)
            .coerceIn(1.0, 12.0)
        val roundedMmi = (rawMmi * 10.0).roundToInt() / 10.0

        val (roman, label, alert) = when (rawMmi.roundToInt()) {
            in Int.MIN_VALUE..1 -> Triple("I", "Tidak Dirasakan", AlertLevel.NORMAL)
            2 -> Triple("II", "Sangat Lemah", AlertLevel.NORMAL)
            3 -> Triple("III", "Lemah (Terasa di dalam rumah)", AlertLevel.ADVISORY)
            4 -> Triple("IV", "Ringan (Jendela/pintu bergetar)", AlertLevel.ADVISORY)
            5 -> Triple("V", "Sedang (Benda ringan terjatuh)", AlertLevel.WARNING)
            6 -> Triple("VI", "Kuat (Terasa semua orang, panik)", AlertLevel.WARNING)
            7 -> Triple("VII", "Sangat Kuat (Kerusakan ringan-sedang)", AlertLevel.CRITICAL)
            8 -> Triple("VIII", "Parah (Kerusakan bangunan)", AlertLevel.CRITICAL)
            else -> Triple("IX+", "Ekstrem (Kerusakan berat)", AlertLevel.CRITICAL)
        }

        return SeismicEstimate(
            distanceEpicenterKm = (epiKm * 10.0).roundToInt() / 10.0,
            distanceHypocenterKm = (hypoKm * 10.0).roundToInt() / 10.0,
            pWaveArrivalSec = (pSec * 10.0).roundToInt() / 10.0,
            sWaveArrivalSec = (sSec * 10.0).roundToInt() / 10.0,
            estimatedMmi = roundedMmi,
            mmiRoman = roman,
            mmiLabel = label,
            alertLevel = alert
        )
    }

    fun isWithinIndonesia(lat: Double, lon: Double): Boolean {
        return lat in -12.0..7.5 && lon in 94.0..142.5
    }

    fun matchTsunamiCoastlines(
        segments: List<CoastalSegment>,
        zones: List<TsunamiWarningZone>,
        epiLat: Double,
        epiLon: Double
    ): List<Pair<CoastalSegment, String>> {
        if (zones.isEmpty() || segments.isEmpty()) return emptyList()

        val rankMap = mapOf("WASPADA" to 1, "SIAGA" to 2, "AWAS" to 3)
        data class ProvInfo(var rank: Int, var level: String, val districts: MutableList<String>)

        val provMap = mutableMapOf<String, ProvInfo>()
        for (wz in zones) {
            val prov = wz.province.uppercase()
            val lvl = wz.level.uppercase()
            val r = rankMap[lvl] ?: 0
            if (r == 0) continue
            val existing = provMap[prov]
            if (existing == null) {
                provMap[prov] = ProvInfo(r, lvl, mutableListOf(wz.district.uppercase()))
            } else {
                existing.districts.add(wz.district.uppercase())
                if (r > existing.rank) {
                    existing.rank = r
                    existing.level = lvl
                }
            }
        }

        val isLocal = epiLat in -15.0..10.0 && epiLon in 90.0..145.0
        val out = mutableListOf<Pair<CoastalSegment, String>>()

        for (seg in segments) {
            val match = provMap[seg.province] ?: continue
            if (isLocal && haversineKm(epiLat, epiLon, seg.midLat, seg.midLon) > 750.0) {
                continue
            }
            if ((seg.province == "NTT" || seg.province == "NTB") &&
                match.districts.all { it.contains("UTARA") || it.contains("PULAU") } &&
                seg.midLat < -8.65
            ) {
                continue
            }
            if ((seg.province == "JABAR" || seg.province == "JATENG" || seg.province == "JATIM") &&
                seg.midLat > -6.9
            ) {
                continue
            }
            out.add(seg to match.level)
        }
        return out
    }
}
