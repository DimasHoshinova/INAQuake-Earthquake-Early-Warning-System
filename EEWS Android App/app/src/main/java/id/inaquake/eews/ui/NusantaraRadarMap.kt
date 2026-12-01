package id.inaquake.eews.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import id.inaquake.eews.model.CoastalSegment
import id.inaquake.eews.model.EarthquakeEvent
import id.inaquake.eews.model.INDONESIAN_CITIES
import id.inaquake.eews.model.TsunamiAlert
import id.inaquake.eews.model.UserLocation
import id.inaquake.eews.seismic.SeismicEngine
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max

private fun tsunamiColor(level: String): Color = when (level.uppercase()) {
    "AWAS" -> Color(0xFFC026D3)   // Purple >3m
    "SIAGA" -> Color(0xFFEF4444)  // Red 1-3m
    "WASPADA" -> Color(0xFFEAB308) // Yellow 0-1m
    else -> Color(0xFF94A3B8)
}

private fun magColor(mag: Double): Color = when {
    mag >= 7.0 -> Color(0xFFEF4444)
    mag >= 6.0 -> Color(0xFFF97316)
    mag >= 5.0 -> Color(0xFFEAB308)
    mag >= 4.0 -> Color(0xFF22D3EE)
    else -> Color(0xFF38BDF8)
}

@Composable
fun NusantaraRadarMap(
    outlines: List<List<Pair<Double, Double>>>,
    coastalSegments: List<CoastalSegment>,
    recentEvents: List<EarthquakeEvent>,
    selectedEvent: EarthquakeEvent?,
    selectedTsunami: TsunamiAlert?,
    activeWaveEvent: EarthquakeEvent?,
    waveElapsedFlow: StateFlow<Double>,
    userLocation: UserLocation,
    modifier: Modifier = Modifier
) {
    var centerLon by remember { mutableFloatStateOf(117.5f) }
    var centerLat by remember { mutableFloatStateOf(-2.5f) }
    var zoomScale by remember { mutableFloatStateOf(1.0f) }

    LaunchedEffect(selectedEvent?.id, selectedTsunami?.eventId) {
        when {
            selectedTsunami != null -> {
                centerLon = selectedTsunami.longitude.toFloat()
                centerLat = selectedTsunami.latitude.toFloat()
                zoomScale = max(zoomScale, 1.85f)
            }
            selectedEvent != null -> {
                centerLon = selectedEvent.longitude.toFloat()
                centerLat = selectedEvent.latitude.toFloat()
                zoomScale = max(zoomScale, 2.0f)
            }
            else -> {
                centerLon = 117.5f
                centerLat = -2.5f
                zoomScale = 1.0f
            }
        }
    }

    // Decimate vertices so low/mid-range phones render smoothly
    val decimatedOutlines = remember(outlines) {
        outlines.mapNotNull { poly ->
            if (poly.size < 2) return@mapNotNull null
            val out = ArrayList<Pair<Double, Double>>(poly.size / 3 + 2)
            var last = poly.first()
            out.add(last)
            for (i in 1 until poly.size - 1) {
                val p = poly[i]
                if (abs(p.first - last.first) >= 0.06 || abs(p.second - last.second) >= 0.06) {
                    out.add(p)
                    last = p
                }
            }
            out.add(poly.last())
            if (out.size >= 2) out else null
        }
    }

    val matchedCoastlines = remember(coastalSegments, selectedTsunami) {
        if (selectedTsunami == null) emptyList()
        else SeismicEngine.matchTsunamiCoastlines(
            segments = coastalSegments,
            zones = selectedTsunami.zones,
            epiLat = selectedTsunami.latitude,
            epiLon = selectedTsunami.longitude
        )
    }

    // Precompute city dot colors only when activeWaveEvent changes (not inside draw!)
    val cityColors = remember(activeWaveEvent?.id) {
        if (activeWaveEvent == null) {
            emptyMap()
        } else {
            INDONESIAN_CITIES.associate { city ->
                val est = SeismicEngine.calculateEstimate(activeWaveEvent, city)
                val c = when {
                    est.estimatedMmi >= 6.5 -> Color(0xFFEF4444)
                    est.estimatedMmi >= 5.0 -> Color(0xFFF97316)
                    est.estimatedMmi >= 3.5 -> Color(0xFFEAB308)
                    else -> Color(0xFF22D3EE)
                }
                city.name to c
            }
        }
    }

    val textMeasurer = rememberTextMeasurer()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF060B16))
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    if (size.width <= 0 || !zoom.isFinite()) return@detectTransformGestures
                    val newZoom = (zoomScale * zoom).coerceIn(0.8f, 10.0f)
                    val pxPerDeg = ((size.width / 48f) * newZoom).coerceAtLeast(0.1f)
                    centerLon = (centerLon - pan.x / pxPerDeg).coerceIn(90f, 146f)
                    centerLat = (centerLat + pan.y / pxPerDeg).coerceIn(-14f, 10f)
                    zoomScale = newZoom
                }
            }
    ) {
        // Layer 1: Cached Static Vector Layer (builds 1 combined Path only when camera/data changes!)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val pxPerDeg = (size.width / 48f) * zoomScale
                    val halfW = size.width / 2f
                    val halfH = size.height / 2f

                    fun projectX(lon: Double): Float = halfW + ((lon - centerLon) * pxPerDeg).toFloat()
                    fun projectY(lat: Double): Float = halfH - ((lat - centerLat) * pxPerDeg).toFloat()

                    val combinedOutlines = Path()
                    for (poly in decimatedOutlines) {
                        poly.forEachIndexed { idx, (lon, lat) ->
                            val x = projectX(lon)
                            val y = projectY(lat)
                            if (idx == 0) combinedOutlines.moveTo(x, y) else combinedOutlines.lineTo(x, y)
                        }
                    }

                    val tsunamiPathsByLevel = mutableMapOf<String, Path>()
                    for ((seg, level) in matchedCoastlines) {
                        if (seg.points.size < 2) continue
                        val p = tsunamiPathsByLevel.getOrPut(level) { Path() }
                        seg.points.forEachIndexed { idx, (lon, lat) ->
                            val x = projectX(lon)
                            val y = projectY(lat)
                            if (idx == 0) p.moveTo(x, y) else p.lineTo(x, y)
                        }
                    }

                    val gridColor = Color(0xFF1E293B).copy(alpha = 0.45f)
                    val coastStroke = Stroke(width = 1.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    val tsunamiGlow = Stroke(width = 14f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    val tsunamiCore = Stroke(width = 5.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)

                    onDrawBehind {
                        var lonLine = 95.0
                        while (lonLine <= 145.0) {
                            val x = projectX(lonLine)
                            drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                            lonLine += 5.0
                        }
                        var latLine = -10.0
                        while (latLine <= 10.0) {
                            val y = projectY(latLine)
                            drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                            latLine += 5.0
                        }

                        // Single GPU draw call for all 326 Indonesian islands!
                        drawPath(combinedOutlines, color = Color(0xFF475569), style = coastStroke)

                        // Tsunami lines (at most 3 draw calls!)
                        for ((lvl, path) in tsunamiPathsByLevel) {
                            val c = tsunamiColor(lvl)
                            drawPath(path, color = c.copy(alpha = 0.34f), style = tsunamiGlow)
                            drawPath(path, color = c, style = tsunamiCore)
                        }

                        // Recent earthquakes
                        for (eq in recentEvents) {
                            val x = projectX(eq.longitude)
                            val y = projectY(eq.latitude)
                            if (x < -30f || x > size.width + 30f || y < -30f || y > size.height + 30f) continue
                            val r = ((eq.magnitude - 2.0) * 3.0 + 4.0).coerceIn(4.0, 18.0).toFloat()
                            drawCircle(color = magColor(eq.magnitude).copy(alpha = 0.72f), radius = r, center = Offset(x, y))
                        }

                        // City dots
                        for (city in INDONESIAN_CITIES) {
                            val x = projectX(city.longitude)
                            val y = projectY(city.latitude)
                            if (x < -20f || x > size.width + 20f || y < -20f || y > size.height + 20f) continue
                            val isUser = city.name == userLocation.name
                            val dotColor = cityColors[city.name] ?: Color(0xFF0EA5E9)
                            val r = if (isUser) 6.5f else 3.2f
                            drawCircle(
                                color = if (isUser) Color(0xFF22C55E) else dotColor.copy(alpha = 0.8f),
                                radius = r,
                                center = Offset(x, y)
                            )
                            if (zoomScale >= 2.4f || isUser) {
                                val labelX = x + 8f
                                val labelY = y - 7f
                                if (labelX >= 0f && labelX <= size.width - 24f && labelY >= 0f && labelY <= size.height - 16f) {
                                    drawText(
                                        textMeasurer = textMeasurer,
                                        text = city.name,
                                        topLeft = Offset(labelX, labelY),
                                        softWrap = false,
                                        overflow = TextOverflow.Clip,
                                        style = TextStyle(
                                            color = if (isUser) Color(0xFF86EFAC) else Color(0xFFCBD5E1),
                                            fontSize = 10.sp,
                                            fontWeight = if (isUser) FontWeight.Bold else FontWeight.Normal
                                        )
                                    )
                                }
                            }
                        }

                        // Tide Gauge observation points
                        if (selectedTsunami != null) {
                            for (obs in selectedTsunami.observations) {
                                val pt = Offset(projectX(obs.longitude), projectY(obs.latitude))
                                if (pt.x < -10f || pt.x > size.width + 10f || pt.y < -10f || pt.y > size.height + 10f) continue
                                drawCircle(color = Color(0xFF38BDF8), radius = 6f, center = pt)
                                drawCircle(color = Color.White, radius = 6f, center = pt, style = Stroke(width = 2f))
                                val labelX = pt.x + 8f
                                val labelY = pt.y - 8f
                                if (labelX >= 0f && labelX <= size.width - 24f && labelY >= 0f && labelY <= size.height - 16f) {
                                    drawText(
                                        textMeasurer = textMeasurer,
                                        text = "${obs.location} (${String.format("%.2f", obs.heightM)}m)",
                                        topLeft = Offset(labelX, labelY),
                                        softWrap = false,
                                        overflow = TextOverflow.Clip,
                                        style = TextStyle(color = Color(0xFFF8FAFC), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    )
                                }
                            }
                        }
                    }
                }
        )

        // Layer 2: Tiny Isolated Wave Overlay (ONLY this Canvas recomposes on waveElapsedFlow ticks!)
        WaveOverlayCanvas(
            activeWaveEvent = activeWaveEvent,
            selectedEvent = selectedEvent,
            waveElapsedFlow = waveElapsedFlow,
            centerLon = centerLon,
            centerLat = centerLat,
            zoomScale = zoomScale
        )
    }
}

@Composable
private fun WaveOverlayCanvas(
    activeWaveEvent: EarthquakeEvent?,
    selectedEvent: EarthquakeEvent?,
    waveElapsedFlow: StateFlow<Double>,
    centerLon: Float,
    centerLat: Float,
    zoomScale: Float
) {
    val waveElapsedSec by waveElapsedFlow.collectAsState()

    Canvas(modifier = Modifier.fillMaxSize()) {
        val pxPerDeg = (size.width / 48f) * zoomScale
        val halfW = size.width / 2f
        val halfH = size.height / 2f

        fun project(lon: Double, lat: Double): Offset = Offset(
            halfW + ((lon - centerLon) * pxPerDeg).toFloat(),
            halfH - ((lat - centerLat) * pxPerDeg).toFloat()
        )

        if (activeWaveEvent != null) {
            val epi = project(activeWaveEvent.longitude, activeWaveEvent.latitude)
            val cosLat = cos(Math.toRadians(activeWaveEvent.latitude)).coerceAtLeast(0.2)
            val kmPerDegLon = 111.32 * cosLat

            val pRadiusKm = waveElapsedSec * SeismicEngine.P_WAVE_SPEED_KMS
            val sRadiusKm = waveElapsedSec * SeismicEngine.S_WAVE_SPEED_KMS

            if (pRadiusKm > 0.0) {
                val rPx = ((pRadiusKm / kmPerDegLon) * pxPerDeg).toFloat()
                drawCircle(
                    color = Color(0xFF38BDF8),
                    radius = rPx,
                    center = epi,
                    style = Stroke(
                        width = 3.0f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                    )
                )
            }
            if (sRadiusKm > 0.0) {
                val rPx = ((sRadiusKm / kmPerDegLon) * pxPerDeg).toFloat()
                drawCircle(color = Color(0xFFEF4444).copy(alpha = 0.18f), radius = rPx, center = epi)
                drawCircle(color = Color(0xFFF97316), radius = rPx, center = epi, style = Stroke(width = 3.8f))
            }
        }

        if (selectedEvent != null) {
            val epi = project(selectedEvent.longitude, selectedEvent.latitude)
            val arm = 10f
            drawLine(Color(0xFFEF4444), Offset(epi.x - arm, epi.y - arm), Offset(epi.x + arm, epi.y + arm), strokeWidth = 4f, cap = StrokeCap.Round)
            drawLine(Color(0xFFEF4444), Offset(epi.x - arm, epi.y + arm), Offset(epi.x + arm, epi.y - arm), strokeWidth = 4f, cap = StrokeCap.Round)
        }
    }
}
