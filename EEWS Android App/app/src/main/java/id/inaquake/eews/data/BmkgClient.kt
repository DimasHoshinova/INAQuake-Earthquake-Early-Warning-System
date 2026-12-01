package id.inaquake.eews.data

import android.content.Context
import android.util.Xml
import id.inaquake.eews.model.CoastalSegment
import id.inaquake.eews.model.EarthquakeEvent
import id.inaquake.eews.model.EewsSnapshot
import id.inaquake.eews.model.TsunamiAlert
import id.inaquake.eews.model.TsunamiObservation
import id.inaquake.eews.model.TsunamiWarningZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

object BmkgClient {
    private const val BMKG_FELT_URL = "https://cdn.bmkg.go.id/datagempa.json"
    private const val BMKG_FELT_LIST_URL = "https://data.bmkg.go.id/DataMKG/TEWS/gempadirasakan.json"
    private const val BMKG_RECENT_QL_URL = "https://cdn.bmkg.go.id/3mgempaQL.json"
    private const val BMKG_CATALOG_URL = "https://cdn.bmkg.go.id/katalog_gempa.json"
    private const val BMKG_TSUNAMI_XML_URL = "https://cdn.bmkg.go.id/last30tsunamievent.xml"

    private val wibTimeZone = TimeZone.getTimeZone("Asia/Jakarta")
    private val wibFormatter = ThreadLocal.withInitial {
        SimpleDateFormat("dd MMM HH:mm:ss", Locale("id", "ID")).apply {
            timeZone = wibTimeZone
        }
    }

    fun formatWibOnce(ms: Long, fallback: String): String {
        if (ms <= 0L) return fallback
        return "${wibFormatter.get()?.format(Date(ms)) ?: fallback} WIB"
    }

    suspend fun fetchIpLocation(): id.inaquake.eews.model.UserLocation? = withContext(Dispatchers.IO) {
        runCatching {
            val url = URL("https://ipwho.is/")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 6_000
                requestMethod = "GET"
                setRequestProperty("User-Agent", "InaQuake-EEWS-Android/1.0")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val json = JSONObject(raw)
                if (!json.optBoolean("success", false)) return@runCatching null
                val lat = json.optDouble("latitude", Double.NaN)
                val lon = json.optDouble("longitude", Double.NaN)
                if (lat.isNaN() || lon.isNaN()) return@runCatching null
                val city = json.optString("city").ifBlank { json.optString("region", "Lokasi Perangkat") }
                id.inaquake.eews.model.UserLocation(city, lat, lon, sourceLabel = "IP")
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun fetchText(baseUrl: String): String {
        val url = URL("$baseUrl?t=${System.currentTimeMillis()}")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 12_000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "InaQuake-EEWS-Android/1.0")
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code for $baseUrl")
            }
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun parseLeadingDouble(raw: String?, fallback: Double = 0.0): Double {
        if (raw.isNullOrBlank()) return fallback
        val match = Regex("^-?\\d+(\\.\\d+)?").find(raw.trim())
        return match?.value?.toDoubleOrNull() ?: fallback
    }

    private fun parseIsoToMs(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val normalized = raw.trim()
            .replace("WIB", "+07:00")
            .replace("WITA", "+08:00")
            .replace("WIT", "+09:00")
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd HH:mm:ss.SSSSS",
            "yyyy-MM-dd HH:mm:ss"
        )
        for (p in patterns) {
            try {
                val sdf = SimpleDateFormat(p, Locale.US).apply {
                    if (!p.contains("XXX")) timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed = sdf.parse(normalized)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }
        return 0L
    }

    fun parseDatagempaJson(raw: String): EarthquakeEvent {
        val root = JSONObject(raw)
        val info = root.getJSONObject("info")
        val coords = info.optJSONObject("point")?.optString("coordinates") ?: ""
        val (lon, lat) = if (coords.contains(",")) {
            val parts = coords.split(",")
            (parts[0].trim().toDoubleOrNull() ?: 117.5) to (parts[1].trim().toDoubleOrNull() ?: -2.5)
        } else {
            parseLeadingDouble(info.optString("longitude"), 117.5) to
                parseLeadingDouble(info.optString("latitude"), -2.5)
        }
        val sent = root.optString("sent", "")
        val ms = parseIsoToMs(sent).let { if (it > 0L) it else System.currentTimeMillis() }
        val potential = info.optString("potential").takeIf { it.isNotBlank() }

        return EarthquakeEvent(
            id = info.optString("eventid").ifBlank { root.optString("identifier", "bmkg-$ms") },
            source = "BMKG-FELT",
            title = info.optString("subject").ifBlank { info.optString("event", "Info Gempa BMKG") },
            place = info.optString("area", "Indonesia"),
            magnitude = parseLeadingDouble(info.optString("magnitude"), 0.0),
            depthKm = parseLeadingDouble(info.optString("depth"), 10.0),
            latitude = lat,
            longitude = lon,
            originTimeUtc = sent,
            originTimeMs = ms,
            displayTimeWib = formatWibOnce(ms, sent),
            felt = info.optString("felt").takeIf { it.isNotBlank() },
            potential = potential,
            tsunami = potential?.lowercase()?.contains("berpotensi tsunami") == true
        )
    }

    fun parseGempadirasakanJson(raw: String): List<EarthquakeEvent> {
        val root = JSONObject(raw)
        val arr = root.getJSONObject("Infogempa").getJSONArray("gempa")
        val list = mutableListOf<EarthquakeEvent>()
        for (i in 0 until arr.length()) {
            val item = arr.getJSONObject(i)
            val coords = item.optString("Coordinates", "")
            val parts = coords.split(",")
            if (parts.size < 2) continue
            val lat = parts[0].trim().toDoubleOrNull() ?: continue
            val lon = parts[1].trim().toDoubleOrNull() ?: continue
            val dt = item.optString("DateTime", "")
            val ms = parseIsoToMs(dt)
            val mag = parseLeadingDouble(item.optString("Magnitude"), 0.0)
            val wilayah = item.optString("Wilayah", "Indonesia")
            list.add(
                EarthquakeEvent(
                    id = "felt-$ms",
                    source = "BMKG-DIRASAKAN",
                    title = "M${String.format(Locale.US, "%.1f", mag)} — $wilayah",
                    place = wilayah,
                    magnitude = mag,
                    depthKm = parseLeadingDouble(item.optString("Kedalaman"), 10.0),
                    latitude = lat,
                    longitude = lon,
                    originTimeUtc = dt,
                    originTimeMs = ms,
                    displayTimeWib = formatWibOnce(ms, dt),
                    felt = item.optString("Dirasakan").takeIf { it.isNotBlank() },
                    potential = "Gempa Dirasakan (BMKG)"
                )
            )
        }
        return list
    }

    fun parseRecentQlJson(raw: String, limit: Int = 150): List<EarthquakeEvent> {
        val features = JSONObject(raw).optJSONArray("features") ?: return emptyList()
        val list = mutableListOf<EarthquakeEvent>()
        val count = minOf(limit, features.length())
        for (i in 0 until count) {
            val feat = features.getJSONObject(i)
            val coords = feat.optJSONObject("geometry")?.optJSONArray("coordinates") ?: continue
            if (coords.length() < 2) continue
            val lon = parseLeadingDouble(coords.optString(0), Double.NaN)
            val lat = parseLeadingDouble(coords.optString(1), Double.NaN)
            if (lon.isNaN() || lat.isNaN()) continue
            val props = feat.optJSONObject("properties") ?: JSONObject()
            val mag = (parseLeadingDouble(props.optString("mag"), 0.0) * 10.0).roundToInt() / 10.0
            val depth = (parseLeadingDouble(props.optString("depth"), 10.0) * 10.0).roundToInt() / 10.0
            val place = props.optString("place", "Indonesia Region")
            val timeStr = props.optString("time", "")
            val ms = parseIsoToMs(timeStr)
            list.add(
                EarthquakeEvent(
                    id = props.optString("id").ifBlank { "ql-$i" },
                    source = "BMKG-QL",
                    title = "M${String.format(Locale.US, "%.1f", mag)} — $place",
                    place = place,
                    magnitude = mag,
                    depthKm = depth,
                    latitude = lat,
                    longitude = lon,
                    originTimeUtc = timeStr,
                    originTimeMs = ms,
                    displayTimeWib = formatWibOnce(ms, timeStr)
                )
            )
        }
        return list
    }

    fun parseCatalogJson(raw: String, limit: Int = 50): List<EarthquakeEvent> {
        val features = JSONObject(raw).optJSONArray("features") ?: return emptyList()
        val list = mutableListOf<EarthquakeEvent>()
        val count = minOf(limit, features.length())
        for (i in 0 until count) {
            val feat = features.getJSONObject(i)
            val coords = feat.optJSONObject("geometry")?.optJSONArray("coordinates") ?: continue
            if (coords.length() < 2) continue
            val lon = parseLeadingDouble(coords.optString(0), Double.NaN)
            val lat = parseLeadingDouble(coords.optString(1), Double.NaN)
            if (lon.isNaN() || lat.isNaN()) continue
            val props = feat.optJSONObject("properties") ?: JSONObject()
            val mag = parseLeadingDouble(props.optString("mag"), 0.0)
            val depth = parseLeadingDouble(props.optString("depth"), 10.0)
            val lokasi = props.optString("lokasi", "Indonesia")
            val pusat = props.optString("pusat_gempa", "-")
            val place = if (pusat == "-") lokasi else "$lokasi ($pusat)"
            val tsunami = props.optString("tsunami").equals("ya", ignoreCase = true)
            val dateStr = props.optString("date", "")
            val otUtc = props.optString("ot_utc", "00:00:00")
            val ms = try {
                val sdf = SimpleDateFormat("dd-MM-yyyy HH:mm:ss", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                sdf.parse("$dateStr $otUtc")?.time ?: 0L
            } catch (_: Exception) {
                0L
            }
            list.add(
                EarthquakeEvent(
                    id = props.optString("id_event", "kat-$i"),
                    source = "BMKG-KATALOG",
                    title = "M${String.format(Locale.US, "%.1f", mag)} — $lokasi",
                    place = place,
                    magnitude = mag,
                    depthKm = depth,
                    latitude = lat,
                    longitude = lon,
                    originTimeUtc = "$dateStr $otUtc",
                    originTimeMs = ms,
                    displayTimeWib = formatWibOnce(ms, "$dateStr $otUtc"),
                    felt = props.optString("dirasakan").takeIf { it.isNotBlank() },
                    potential = if (tsunami) "Berpotensi Tsunami" else null,
                    tsunami = tsunami
                )
            )
        }
        return list
    }

    fun parseTsunamiXml(xmlText: String): List<TsunamiAlert> {
        val alerts = mutableListOf<TsunamiAlert>()
        val parser = Xml.newPullParser()
        parser.setInput(StringReader(xmlText))

        var eventType = parser.eventType
        var inInfo = false
        var inWz = false
        var inObs = false
        var currentTag = ""

        var eventId = ""
        var subject = ""
        var headline = ""
        var description = ""
        var mag = 0.0
        var depth = 10.0
        var lat = -2.5
        var lon = 117.5
        var area = ""
        var date = ""
        var time = ""
        var timesent = ""
        val zones = mutableListOf<TsunamiWarningZone>()
        val obs = mutableListOf<TsunamiObservation>()

        var wzProv = ""
        var wzDist = ""
        var wzLvl = ""
        var wzDate = ""
        var wzTime = ""

        var obsLoc = ""
        var obsLat = 0.0
        var obsLon = 0.0
        var obsHeight = 0.0
        var obsDate = ""
        var obsTime = ""

        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    currentTag = parser.name
                    when (currentTag) {
                        "info" -> {
                            inInfo = true
                            eventId = ""; subject = ""; headline = ""; description = ""
                            mag = 0.0; depth = 10.0; lat = -2.5; lon = 117.5
                            area = ""; date = ""; time = ""; timesent = ""
                            zones.clear(); obs.clear()
                        }
                        "wzarea" -> {
                            inWz = true
                            wzProv = ""; wzDist = ""; wzLvl = ""; wzDate = ""; wzTime = ""
                        }
                        "obsarea" -> {
                            inObs = true
                            obsLoc = ""; obsLat = 0.0; obsLon = 0.0; obsHeight = 0.0; obsDate = ""; obsTime = ""
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    val text = parser.text?.trim().orEmpty()
                    if (text.isNotEmpty()) {
                        if (inWz) {
                            when (currentTag) {
                                "province" -> wzProv = text
                                "district" -> wzDist = text
                                "level" -> wzLvl = text.uppercase()
                                "date" -> wzDate = text
                                "time" -> wzTime = text
                            }
                        } else if (inObs) {
                            when (currentTag) {
                                "location" -> obsLoc = text
                                "loclatitude" -> obsLat = text.toDoubleOrNull() ?: 0.0
                                "loclongitude" -> obsLon = text.toDoubleOrNull() ?: 0.0
                                "height" -> obsHeight = text.toDoubleOrNull() ?: 0.0
                                "date" -> obsDate = text
                                "time" -> obsTime = text
                            }
                        } else if (inInfo) {
                            when (currentTag) {
                                "eventid" -> eventId = text
                                "subject" -> subject = text
                                "headline" -> headline = text
                                "description" -> description = text
                                "magnitude" -> mag = parseLeadingDouble(text, 0.0)
                                "depth" -> depth = parseLeadingDouble(text, 10.0)
                                "coordinates" -> {
                                    val parts = text.split(",")
                                    if (parts.size >= 2) {
                                        lon = parts[0].trim().toDoubleOrNull() ?: 117.5
                                        lat = parts[1].trim().toDoubleOrNull() ?: -2.5
                                    }
                                }
                                "area" -> area = text
                                "date" -> date = text
                                "time" -> time = text
                                "timesent" -> timesent = text
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "wzarea" -> {
                            inWz = false
                            if (wzProv.isNotBlank() && wzLvl.isNotBlank()) {
                                zones.add(TsunamiWarningZone(wzProv, wzDist, wzLvl, wzDate, wzTime))
                            }
                        }
                        "obsarea" -> {
                            inObs = false
                            if (obsLoc.isNotBlank()) {
                                val swapped = obsLat > 60.0 && abs(obsLon) <= 60.0
                                obs.add(
                                    TsunamiObservation(
                                        location = obsLoc,
                                        latitude = if (swapped) obsLon else obsLat,
                                        longitude = if (swapped) obsLat else obsLon,
                                        heightM = obsHeight,
                                        date = obsDate,
                                        time = obsTime
                                    )
                                )
                            }
                        }
                        "info" -> {
                            inInfo = false
                            val isEnded = subject.contains("PD-4") ||
                                headline.lowercase().contains("telah berakhir")
                            alerts.add(
                                TsunamiAlert(
                                    eventId = eventId.ifBlank { "tsu-${alerts.size}" },
                                    subject = subject.ifBlank { "Warning Tsunami" },
                                    headline = headline,
                                    description = description,
                                    magnitude = mag,
                                    depthKm = depth,
                                    latitude = lat,
                                    longitude = lon,
                                    area = area.ifBlank { "Indonesia" },
                                    originTime = "$date $time".trim(),
                                    timesent = timesent,
                                    isEnded = isEnded,
                                    zones = zones.toList(),
                                    observations = obs.toList()
                                )
                            )
                        }
                    }
                    currentTag = ""
                }
            }
            eventType = parser.next()
        }
        return alerts
    }

    suspend fun fetchSnapshot(
        includeCatalog: Boolean,
        existingCatalog: List<EarthquakeEvent>
    ): EewsSnapshot = coroutineScope {
        val feltSingleDef = async(Dispatchers.IO) { runCatching { parseDatagempaJson(fetchText(BMKG_FELT_URL)) } }
        val feltListDef = async(Dispatchers.IO) { runCatching { parseGempadirasakanJson(fetchText(BMKG_FELT_LIST_URL)) } }
        val recentDef = async(Dispatchers.IO) { runCatching { parseRecentQlJson(fetchText(BMKG_RECENT_QL_URL), 150) } }
        val tsunamiDef = async(Dispatchers.IO) { runCatching { parseTsunamiXml(fetchText(BMKG_TSUNAMI_XML_URL)) } }
        val catalogDef = async(Dispatchers.IO) {
            if (includeCatalog) runCatching { parseCatalogJson(fetchText(BMKG_CATALOG_URL), 50) }
            else Result.success(existingCatalog)
        }

        val r1 = feltSingleDef.await()
        val r2 = feltListDef.await()
        val r3 = recentDef.await()
        val r4 = tsunamiDef.await()
        val r5 = catalogDef.await()

        val errors = mutableListOf<String>()
        val latestSingle = r1.getOrElse { errors.add(it.message ?: "datagempa"); null }
        val feltEvents = r2.getOrElse { errors.add(it.message ?: "gempadirasakan"); emptyList() }
        val recentEvents = r3.getOrElse { errors.add(it.message ?: "3mgempaQL"); emptyList() }
        val tsunamiEvents = r4.getOrElse { errors.add(it.message ?: "tsunami"); emptyList() }
        val historicalEvents = r5.getOrElse { existingCatalog }

        var newestFelt = latestSingle
        val firstFelt = feltEvents.firstOrNull()
        if (firstFelt != null && (newestFelt == null || firstFelt.originTimeMs > newestFelt.originTimeMs)) {
            newestFelt = firstFelt
        }

        val activeTsunami = tsunamiEvents.firstOrNull()?.takeIf { !it.isEnded }
        val status = when {
            errors.isEmpty() -> "ONLINE"
            recentEvents.isNotEmpty() || feltEvents.isNotEmpty() -> "DEGRADED"
            else -> "OFFLINE"
        }

        EewsSnapshot(
            latestFelt = newestFelt,
            feltEvents = feltEvents,
            recentEvents = recentEvents,
            historicalEvents = historicalEvents,
            tsunamiEvents = tsunamiEvents,
            activeTsunami = activeTsunami,
            lastUpdatedMs = System.currentTimeMillis(),
            sourceStatus = status,
            lastError = errors.takeIf { it.isNotEmpty() }?.joinToString(" | ")
        )
    }

    suspend fun loadNusantaraOutlines(context: Context): List<List<Pair<Double, Double>>> =
        withContext(Dispatchers.IO) {
            val raw = context.assets.open("nusantaraOutlines.json").bufferedReader().use { it.readText() }
            val arr = JSONArray(raw)
            val result = ArrayList<List<Pair<Double, Double>>>(arr.length())
            for (i in 0 until arr.length()) {
                val poly = arr.getJSONArray(i)
                val pts = ArrayList<Pair<Double, Double>>(poly.length())
                for (j in 0 until poly.length()) {
                    val pt = poly.getJSONArray(j)
                    pts.add(pt.getDouble(0) to pt.getDouble(1))
                }
                result.add(pts)
            }
            result
        }

    suspend fun loadCoastalSegments(context: Context): List<CoastalSegment> =
        withContext(Dispatchers.IO) {
            val raw = context.assets.open("indonesiaCoastlines.json").bufferedReader().use { it.readText() }
            val arr = JSONArray(raw)
            val result = ArrayList<CoastalSegment>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val coordsArr = obj.getJSONArray("c")
                val pts = ArrayList<Pair<Double, Double>>(coordsArr.length())
                for (j in 0 until coordsArr.length()) {
                    val pt = coordsArr.getJSONArray(j)
                    pts.add(pt.getDouble(0) to pt.getDouble(1))
                }
                result.add(
                    CoastalSegment(
                        id = obj.getString("id"),
                        province = obj.getString("p"),
                        midLon = obj.getDouble("lon"),
                        midLat = obj.getDouble("lat"),
                        points = pts
                    )
                )
            }
            result
        }
}
