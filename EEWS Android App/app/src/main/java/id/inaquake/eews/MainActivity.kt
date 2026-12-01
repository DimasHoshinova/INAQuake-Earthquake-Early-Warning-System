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
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import id.inaquake.eews.model.AlertLevel
import id.inaquake.eews.model.EarthquakeEvent
import id.inaquake.eews.model.TsunamiAlert
import id.inaquake.eews.seismic.SeismicEngine
import id.inaquake.eews.service.EewsMonitorService
import id.inaquake.eews.ui.NusantaraRadarMap
import id.inaquake.eews.viewmodel.EewsTab
import id.inaquake.eews.viewmodel.EewsViewModel
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import kotlin.math.max

private val CardShape = RoundedCornerShape(8.dp)
private val HeroCardShape = RoundedCornerShape(14.dp)
private val BadgeShape = RoundedCornerShape(6.dp)
private val BigBadgeShape = RoundedCornerShape(14.dp)
private val ChipShape = RoundedCornerShape(7.dp)

private val BgPrimary = Color(0xFF070B14)
private val BgPanel = Color(0xFF0D1424)
private val BgCard = Color(0xFF121C30)
private val BgSelected = Color(0x2238BDF8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = BgPrimary,
                    surface = BgPanel,
                    primary = Color(0xFF38BDF8)
                )
            ) {
                InaQuakeAndroidScreen()
            }
        }
    }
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

    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        vm.detectDeviceLocation()
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            ContextCompat.startForegroundService(context, Intent(context, EewsMonitorService::class.java))
            vm.setBackgroundMonitorEnabled(true)
        }
    }

    // Request device location permission once on launch so GPS/Network auto-location activates seamlessly
    LaunchedEffect(Unit) {
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasCoarse) {
            locationLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION
                )
            )
        } else {
            vm.detectDeviceLocation()
        }
    }

    val filteredRecent = remember(state.snapshot.recentEvents, state.indonesiaOnly) {
        if (!state.indonesiaOnly) state.snapshot.recentEvents
        else state.snapshot.recentEvents.filter { SeismicEngine.isWithinIndonesia(it.latitude, it.longitude) }
    }

    val listItems = remember(state.activeTab, state.snapshot.feltEvents, state.snapshot.historicalEvents, filteredRecent) {
        when (state.activeTab) {
            EewsTab.FELT -> state.snapshot.feltEvents.ifEmpty { listOfNotNull(state.snapshot.latestFelt) }
            EewsTab.CATALOG -> state.snapshot.historicalEvents
            else -> filteredRecent
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgPrimary)
    ) {
        // Top Header Bar
        Surface(color = BgPanel) {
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
                        // Auto-detected device location pill (tap to re-detect)
                        Row(
                            modifier = Modifier
                                .clip(CardShape)
                                .background(BgCard)
                                .clickable { vm.detectDeviceLocation() }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.LocationOn, contentDescription = null, tint = Color(0xFF22C55E), modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "${state.userLocation.name} (${state.userLocation.sourceLabel})",
                                fontSize = 11.sp,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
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
                                if (state.soundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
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

                // Action Row: Map Toggle + Filter + Simulasi + Tsunami + Matikan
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
                                "M${activeWave.displayMag} • ${activeWave.place}",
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

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .clip(CardShape)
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
            // Lightweight Default View: Large Hero Earthquake / Standby Card
            val heroEq = state.selectedEvent ?: state.snapshot.latestFelt ?: filteredRecent.firstOrNull()
            val heroEst = remember(heroEq?.id, state.userLocation.name, state.userLocation.latitude) {
                heroEq?.let { SeismicEngine.calculateEstimate(it, state.userLocation) }
            }
            val activeWave = state.activeWaveEvent
            val isStandby = state.selectedEvent == null && activeWave == null

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .clip(HeroCardShape)
                    .background(
                        if (activeWave != null && heroEst?.alertLevel == AlertLevel.CRITICAL) Color(0xFF3B0A0A)
                        else BgCard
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
                                .clip(BigBadgeShape)
                                .background(magBadgeColor(heroEq.magnitude)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("MAG", color = BgPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    heroEq.displayMag,
                                    color = BgPrimary,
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
                                "Kedalaman ${heroEq.depthKm} km • ${heroEq.displayTimeWib}",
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

        // Bottom Panel (Detail Card when Map ON + Tabs + Fast Scrollable Event List)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(if (state.mapEnabled) 0.55f else 1f)
                .background(BgPanel)
        ) {
            if (state.mapEnabled) {
                val eq = state.selectedEvent
                val est = state.estimate
                if (eq != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(BgCard)
                            .padding(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CardShape)
                                    .background(magBadgeColor(eq.magnitude)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    eq.displayMag,
                                    color = BgPrimary,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 18.sp
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(eq.place, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "Kedalaman ${eq.depthKm} km • ${eq.displayTimeWib}",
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
                            .background(BgCard)
                            .padding(10.dp)
                    ) {
                        Text("● STANDBY / NORMAL", color = Color(0xFF22C55E), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Text("Tidak ada gempa aktif (otomatis kembali ke default setelah 5 menit).", color = Color(0xFF94A3B8), fontSize = 11.sp)
                    }
                }
            }

            // Tabs
            Row(modifier = Modifier.fillMaxWidth().background(BgPanel)) {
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

            // Zero-allocation LazyColumn
            val selectedEqId = state.selectedEvent?.id
            val selectedTsuId = state.selectedTsunami?.eventId

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (state.activeTab == EewsTab.TSUNAMI) {
                    items(
                        items = state.snapshot.tsunamiEvents,
                        key = { it.eventId },
                        contentType = { "tsunami" }
                    ) { tsu ->
                        TsunamiRow(
                            tsu = tsu,
                            isSelected = selectedTsuId == tsu.eventId,
                            onClick = { vm.selectOrToggleTsunami(tsu) }
                        )
                    }
                } else {
                    items(
                        items = listItems,
                        key = { "${it.source}-${it.id}" },
                        contentType = { "quake" }
                    ) { item ->
                        QuakeRow(
                            item = item,
                            isSelected = selectedEqId == item.id,
                            onClick = { vm.selectOrToggleEvent(item) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuakeRow(
    item: EarthquakeEvent,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(if (isSelected) BgSelected else BgCard)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = 42.dp, height = 32.dp)
                .clip(BadgeShape)
                .background(magBadgeColor(item.magnitude)),
            contentAlignment = Alignment.Center
        ) {
            Text(item.displayMag, color = BgPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(item.place, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${item.depthKm} km • ${item.displayTimeWib}", color = Color(0xFF94A3B8), fontSize = 11.sp, maxLines = 1)
        }
    }
}

@Composable
private fun TsunamiRow(
    tsu: TsunamiAlert,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(if (isSelected) BgSelected else BgCard)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = 42.dp, height = 32.dp)
                .clip(BadgeShape)
                .background(if (tsu.isEnded) Color(0xFF38BDF8) else Color(0xFFC026D3)),
            contentAlignment = Alignment.Center
        ) {
            Text(String.format(Locale.US, "%.1f", tsu.magnitude), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("${tsu.subject} • ${tsu.area}", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${tsu.timesent} • ${tsu.zones.size} zona (${tsu.observations.size} obs)", color = Color(0xFF94A3B8), fontSize = 11.sp, maxLines = 1)
        }
    }
}

@Composable
private fun IsolatedCountdownText(
    waveElapsedFlow: StateFlow<Double>,
    sWaveArrivalSec: Double,
    color: Color,
    fontSize: TextUnit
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
            .clip(CardShape)
            .background(BgPrimary)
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
        shape = ChipShape,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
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
