package id.inaquake.eews

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import id.inaquake.eews.model.AlertLevel
import id.inaquake.eews.model.INDONESIAN_CITIES
import id.inaquake.eews.seismic.SeismicEngine
import id.inaquake.eews.service.EewsMonitorService
import id.inaquake.eews.ui.NusantaraRadarMap
import id.inaquake.eews.viewmodel.EewsTab
import id.inaquake.eews.viewmodel.EewsViewModel
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Color(0xFF070B14),
                    surface = Color(0xFF0D1424),
                    primary = Color(0xFF38BDF8)
                )
            ) {
                InaQuakeAndroidScreen()
            }
        }
    }
}

private fun formatWib(ms: Long, fallback: String): String {
    if (ms <= 0L) return fallback
    val sdf = SimpleDateFormat("dd MMM HH:mm:ss", Locale("id", "ID")).apply {
        timeZone = TimeZone.getTimeZone("Asia/Jakarta")
    }
    return "${sdf.format(Date(ms))} WIB"
}

private fun magBadgeColor(mag: Double): Color = when {
    mag >= 7.0 -> Color(0xFFEF4444)
    mag >= 6.0 -> Color(0xFFF97316)
    mag >= 5.0 -> Color(0xFFEAB308)
    mag >= 4.0 -> Color(0xFF22D3EE)
    else -> Color(0xFF38BDF8)
}

@Composable
fun InaQuakeAndroidScreen(vm: EewsViewModel = viewModel()) {
    val state by vm.uiState.collectAsState()
    val context = LocalContext.current
    var showCityMenu by remember { mutableStateOf(false) }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            ContextCompat.startForegroundService(context, Intent(context, EewsMonitorService::class.java))
            vm.setBackgroundMonitorEnabled(true)
        }
    }

    val filteredRecent = remember(state.snapshot.recentEvents, state.indonesiaOnly) {
        if (!state.indonesiaOnly) state.snapshot.recentEvents
        else state.snapshot.recentEvents.filter { SeismicEngine.isWithinIndonesia(it.latitude, it.longitude) }
    }

    val listItems = when (state.activeTab) {
        EewsTab.FELT -> state.snapshot.feltEvents.ifEmpty { listOfNotNull(state.snapshot.latestFelt) }
        EewsTab.CATALOG -> state.snapshot.historicalEvents
        else -> filteredRecent
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF070B14))
    ) {
        // Top Header Bar
        Surface(color = Color(0xFF0D1424)) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(
                                    when (state.snapshot.sourceStatus) {
                                        "ONLINE" -> Color(0xFF22C55E)
                                        "OFFLINE" -> Color(0xFFEF4444)
                                        else -> Color(0xFFEAB308)
                                    }
                                )
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("InaQuake EEWS", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color.White)
                            Text("BMKG: ${state.snapshot.sourceStatus}", fontSize = 11.sp, color = Color(0xFF94A3B8))
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // City selector
                        Box {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF121C30))
                                    .clickable { showCityMenu = true }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.LocationOn, contentDescription = null, tint = Color(0xFF22C55E), modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(state.userLocation.name, fontSize = 12.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            DropdownMenu(
                                expanded = showCityMenu,
                                onDismissRequest = { showCityMenu = false },
                                modifier = Modifier.background(Color(0xFF121C30)).height(360.dp)
                            ) {
                                INDONESIAN_CITIES.sortedBy { it.name }.forEach { city ->
                                    DropdownMenuItem(
                                        text = { Text(city.name, color = Color.White, fontSize = 13.sp) },
                                        onClick = {
                                            vm.selectCity(city)
                                            showCityMenu = false
                                        }
                                    )
                                }
                            }
                        }

                        IconButton(onClick = {
                            if (state.backgroundMonitorEnabled) {
                                context.stopService(Intent(context, EewsMonitorService::class.java))
                                vm.setBackgroundMonitorEnabled(false)
                            } else {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    ContextCompat.startForegroundService(context, Intent(context, EewsMonitorService::class.java))
                                    vm.setBackgroundMonitorEnabled(true)
                                }
                            }
                        }) {
                            Icon(
                                if (state.backgroundMonitorEnabled) Icons.Default.Notifications else Icons.Default.NotificationsOff,
                                contentDescription = "Background Monitor",
                                tint = if (state.backgroundMonitorEnabled) Color(0xFF38BDF8) else Color(0xFF94A3B8)
                            )
                        }

                        IconButton(onClick = { vm.toggleSound() }) {
                            Icon(
                                if (state.soundEnabled) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                                contentDescription = "Sound",
                                tint = if (state.soundEnabled) Color.White else Color(0xFF94A3B8)
                            )
                        }

                        IconButton(onClick = { vm.refreshNow() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Color.White)
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))

                // Action Row: Map Toggle + Filter + Simulasi Gempa + Simulasi Tsunami + Matikan
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SmallChipButton(
                        text = if (state.mapEnabled) "Peta: ON" else "Peta: OFF",
                        bg = if (state.mapEnabled) Color(0x3322C55E) else Color(0xFF1E293B),
                        fg = if (state.mapEnabled) Color(0xFF86EFAC) else Color(0xFFCBD5E1),
                        onClick = { vm.toggleMap() }
                    )
                    SmallChipButton(
                        text = if (state.indonesiaOnly) "Indonesia" else "Global",
                        bg = Color(0xFF1E293B),
                        fg = Color(0xFF7DD3FC),
                        onClick = { vm.toggleIndonesiaFilter() }
                    )
                    SmallChipButton(
                        text = "Simulasi",
                        bg = Color(0x33EF4444),
                        fg = Color(0xFFFCA5A5),
                        onClick = { vm.triggerQuakeSimulation() }
                    )
                    SmallChipButton(
                        text = "Tsunami",
                        bg = Color(0x33C026D3),
                        fg = Color(0xFFF0ABFC),
                        onClick = { vm.triggerTsunamiSimulation() }
                    )
                    if (state.activeWaveEvent != null || state.selectedTsunami?.isSimulation == true) {
                        SmallChipButton(
                            text = "Matikan",
                            bg = Color(0xFF991B1B),
                            fg = Color.White,
                            onClick = { vm.stopAndResetToStandby() }
                        )
                    }
                }
            }
        }

        if (state.mapEnabled) {
            // Map Pane (45% height when enabled)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(0.45f)
            ) {
                NusantaraRadarMap(
                    outlines = state.outlines,
                    coastalSegments = state.coastalSegments,
                    recentEvents = filteredRecent,
                    selectedEvent = state.selectedEvent,
                    selectedTsunami = state.selectedTsunami,
                    activeWaveEvent = state.activeWaveEvent,
                    waveElapsedFlow = vm.waveElapsedSec,
                    userLocation = state.userLocation
                )

                // Active EEWS Countdown Banner on Map
                val activeWave = state.activeWaveEvent
                val est = state.estimate
                if (activeWave != null && est != null) {
                    val isCrit = est.alertLevel == AlertLevel.CRITICAL
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(10.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isCrit) Color(0xEA450A0A) else Color(0xEA0C1222))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (activeWave.isSimulation) "SIMULASI EEWS AKTIF" else "PERINGATAN GEMPA",
                                color = Color(0xFFFB923C),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                            Text(
                                "M${String.format(Locale.US, "%.1f", activeWave.magnitude)} • ${activeWave.place}",
                                color = Color.White,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "Est. ${state.userLocation.name}: MMI ${est.mmiRoman} (${est.mmiLabel})",
                                color = Color(0xFFCBD5E1),
                                fontSize = 11.sp
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text("S-WAVE", color = Color(0xFFCBD5E1), fontSize = 10.sp)
                            IsolatedCountdownText(
                                waveElapsedFlow = vm.waveElapsedSec,
                                sWaveArrivalSec = est.sWaveArrivalSec,
                                color = if (isCrit) Color(0xFFFCA5A5) else Color(0xFFFB923C),
                                fontSize = 22.sp
                            )
                        }
                    }
                }

                // Legend Pill
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xDD0D1424))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LegendDot("P", Color(0xFF38BDF8))
                    LegendDot("S", Color(0xFFF97316))
                    LegendDot("AWAS", Color(0xFFC026D3))
                    LegendDot("SIAGA", Color(0xFFEF4444))
                    LegendDot("WASPADA", Color(0xFFEAB308))
                }
            }
        } else {
            // Lightweight Default View: Large Hero Earthquake / Standby Card (zero Canvas overhead!)
            val heroEq = state.selectedEvent ?: state.snapshot.latestFelt ?: filteredRecent.firstOrNull()
            val heroEst = remember(heroEq?.id, state.userLocation.name) {
                heroEq?.let { SeismicEngine.calculateEstimate(it, state.userLocation) }
            }
            val activeWave = state.activeWaveEvent
            val isStandby = state.selectedEvent == null && activeWave == null

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (activeWave != null && heroEst?.alertLevel == AlertLevel.CRITICAL) Color(0xFF3B0A0A)
                        else Color(0xFF121C30)
                    )
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        when {
                            activeWave != null && activeWave.isSimulation -> "● SIMULASI EEWS AKTIF"
                            activeWave != null -> "● PERINGATAN GEMPA AKTIF"
                            state.selectedEvent != null -> "● DETAIL GEMPA DIPILIH"
                            else -> "● STANDBY • DATA GEMPA TERAKHIR"
                        },
                        color = when {
                            activeWave != null -> Color(0xFFFB923C)
                            isStandby -> Color(0xFF22C55E)
                            else -> Color(0xFF38BDF8)
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                    if (activeWave != null && heroEst != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("S-WAVE: ", color = Color(0xFFFB923C), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            IsolatedCountdownText(
                                waveElapsedFlow = vm.waveElapsedSec,
                                sWaveArrivalSec = heroEst.sWaveArrivalSec,
                                color = Color(0xFFFB923C),
                                fontSize = 15.sp
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                if (heroEq != null && heroEst != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(74.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(magBadgeColor(heroEq.magnitude)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("MAG", color = Color(0xFF070B14), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    String.format(Locale.US, "%.1f", heroEq.magnitude),
                                    color = Color(0xFF070B14),
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 28.sp
                                )
                            }
                        }

                        Spacer(Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                heroEq.place,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Kedalaman ${heroEq.depthKm} km • ${formatWib(heroEq.originTimeMs, heroEq.originTimeUtc)}",
                                color = Color(0xFF94A3B8),
                                fontSize = 12.sp
                            )
                            Text(
                                "${String.format(Locale.US, "%.2f", heroEq.latitude)}°, ${String.format(Locale.US, "%.2f", heroEq.longitude)}°",
                                color = Color(0xFF64748B),
                                fontSize = 11.sp
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HeroMetricBox("Jarak (${state.userLocation.name})", "${heroEst.distanceEpicenterKm} km", Modifier.weight(1f))
                        HeroMetricBox("Tiba P / S", "${heroEst.pWaveArrivalSec}s / ${heroEst.sWaveArrivalSec}s", Modifier.weight(1f))
                        HeroMetricBox("Est. MMI", "${heroEst.mmiRoman} (${heroEst.estimatedMmi})", Modifier.weight(1f))
                    }

                    if (!heroEq.felt.isNullOrBlank() || !heroEq.potential.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            listOfNotNull(heroEq.potential, heroEq.felt?.let { "Dirasakan: $it" }).joinToString(" • "),
                            color = Color(0xFF7DD3FC),
                            fontSize = 11.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Text("Memuat data gempa BMKG...", color = Color(0xFF94A3B8), fontSize = 13.sp)
                }
            }
        }

        // Bottom Panel (Detail Card when Map ON + Tabs + Event List)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(if (state.mapEnabled) 0.55f else 1f)
                .background(Color(0xFF0D1424))
        ) {
            if (state.mapEnabled) {
                val eq = state.selectedEvent
                val est = state.estimate
                if (eq != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF121C30))
                            .padding(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(magBadgeColor(eq.magnitude)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    String.format(Locale.US, "%.1f", eq.magnitude),
                                    color = Color(0xFF070B14),
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 18.sp
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(eq.place, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "Kedalaman ${eq.depthKm} km • ${formatWib(eq.originTimeMs, eq.originTimeUtc)}",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.sp
                                )
                                if (est != null) {
                                    Text(
                                        "Jarak ${est.distanceEpicenterKm} km • P ${est.pWaveArrivalSec}s / S ${est.sWaveArrivalSec}s • MMI ${est.mmiRoman}",
                                        color = Color(0xFF7DD3FC),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF121C30))
                            .padding(10.dp)
                    ) {
                        Text("● STANDBY / NORMAL", color = Color(0xFF22C55E), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Text("Tidak ada gempa aktif (otomatis kembali ke default setelah 5 menit).", color = Color(0xFF94A3B8), fontSize = 11.sp)
                    }
                }
            }

            // Tabs
            Row(modifier = Modifier.fillMaxWidth().background(Color(0xFF0D1424))) {
                TabButton("Terkini (${filteredRecent.size})", state.activeTab == EewsTab.RECENT, Modifier.weight(1f)) {
                    vm.setTab(EewsTab.RECENT)
                }
                TabButton("Dirasakan (${state.snapshot.feltEvents.size})", state.activeTab == EewsTab.FELT, Modifier.weight(1f)) {
                    vm.setTab(EewsTab.FELT)
                }
                TabButton("Tsunami (${state.snapshot.tsunamiEvents.size})", state.activeTab == EewsTab.TSUNAMI, Modifier.weight(1f)) {
                    vm.setTab(EewsTab.TSUNAMI)
                }
                TabButton("Katalog (${state.snapshot.historicalEvents.size})", state.activeTab == EewsTab.CATALOG, Modifier.weight(1f)) {
                    vm.setTab(EewsTab.CATALOG)
                }
            }

            // List
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (state.activeTab == EewsTab.TSUNAMI) {
                    items(state.snapshot.tsunamiEvents, key = { it.eventId }) { tsu ->
                        val isSelected = state.selectedTsunami?.eventId == tsu.eventId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelected) Color(0x2238BDF8) else Color(0xFF121C30))
                                .clickable { vm.selectOrToggleTsunami(tsu) }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 42.dp, height = 32.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (tsu.isEnded) Color(0xFF38BDF8) else Color(0xFFC026D3)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(String.format(Locale.US, "%.1f", tsu.magnitude), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${tsu.subject} • ${tsu.area}", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${tsu.timesent} • ${tsu.zones.size} zona (${tsu.observations.size} obs)", color = Color(0xFF94A3B8), fontSize = 11.sp)
                            }
                        }
                    }
                } else {
                    items(listItems, key = { "${it.source}-${it.id}" }) { item ->
                        val isSelected = state.selectedEvent?.id == item.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelected) Color(0x2238BDF8) else Color(0xFF121C30))
                                .clickable { vm.selectOrToggleEvent(item) }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 42.dp, height = 32.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(magBadgeColor(item.magnitude)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(String.format(Locale.US, "%.1f", item.magnitude), color = Color(0xFF070B14), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.place, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${item.depthKm} km • ${formatWib(item.originTimeMs, item.originTimeUtc)}", color = Color(0xFF94A3B8), fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IsolatedCountdownText(
    waveElapsedFlow: StateFlow<Double>,
    sWaveArrivalSec: Double,
    color: Color,
    fontSize: androidx.compose.ui.unit.TextUnit
) {
    val elapsed by waveElapsedFlow.collectAsState()
    val remaining = max(0.0, sWaveArrivalSec - elapsed)
    Text(
        text = "${String.format(Locale.US, "%.1f", remaining)}s",
        color = color,
        fontWeight = FontWeight.ExtraBold,
        fontSize = fontSize
    )
}

@Composable
private fun HeroMetricBox(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF070B14))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(label, color = Color(0xFF94A3B8), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Text(value, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
private fun SmallChipButton(text: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = bg, contentColor = fg),
        shape = RoundedCornerShape(7.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        modifier = Modifier.height(30.dp)
    ) {
        Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun TabButton(label: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clickable(onClick = onClick)
            .background(if (active) Color(0x1438BDF8) else Color.Transparent)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (active) Color(0xFF38BDF8) else Color(0xFF94A3B8),
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(4.dp))
        Text(label, color = Color(0xFFCBD5E1), fontSize = 10.sp)
    }
}
