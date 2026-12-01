package id.inaquake.eews.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.inaquake.eews.audio.EewsAlertPlayer
import id.inaquake.eews.data.BmkgClient
import id.inaquake.eews.model.AlertLevel
import id.inaquake.eews.model.CoastalSegment
import id.inaquake.eews.model.EarthquakeEvent
import id.inaquake.eews.model.EewsSnapshot
import id.inaquake.eews.model.INDONESIAN_CITIES
import id.inaquake.eews.model.SeismicEstimate
import id.inaquake.eews.model.TsunamiAlert
import id.inaquake.eews.model.TsunamiObservation
import id.inaquake.eews.model.TsunamiWarningZone
import id.inaquake.eews.model.UserLocation
import id.inaquake.eews.seismic.SeismicEngine
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class EewsTab { RECENT, FELT, TSUNAMI, CATALOG }

data class EewsUiState(
    val snapshot: EewsSnapshot = EewsSnapshot(),
    val outlines: List<List<Pair<Double, Double>>> = emptyList(),
    val coastalSegments: List<CoastalSegment> = emptyList(),
    val mapAssetsLoading: Boolean = false,
    val selectedEvent: EarthquakeEvent? = null,
    val selectedTsunami: TsunamiAlert? = null,
    val activeWaveEvent: EarthquakeEvent? = null,
    val userLocation: UserLocation = INDONESIAN_CITIES.first(),
    val estimate: SeismicEstimate? = null,
    val indonesiaOnly: Boolean = true,
    val mapEnabled: Boolean = false,
    val soundEnabled: Boolean = true,
    val backgroundMonitorEnabled: Boolean = false,
    val activeTab: EewsTab = EewsTab.RECENT,
    val isRefreshing: Boolean = false
)

class EewsViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences("inaquake_prefs", Context.MODE_PRIVATE)
    private val _uiState = MutableStateFlow(EewsUiState(userLocation = loadSavedCity()))
    val uiState: StateFlow<EewsUiState> = _uiState.asStateFlow()

    // Isolated 100ms ticker flow so LazyColumn & Hero Card never recompose during wave animation
    private val _waveElapsedSec = MutableStateFlow(0.0)
    val waveElapsedSec: StateFlow<Double> = _waveElapsedSec.asStateFlow()

    private var catalogCache: List<EarthquakeEvent> = emptyList()
    private var lastPolledFeltId: String? = null
    private var lastHandledAlertId: String? = null
    private var expiryJob: Job? = null
    private var waveTickerJob: Job? = null
    private var mapAssetsLoaded = false

    companion object {
        private const val ALERT_EXPIRY_MS = 5 * 60 * 1000L
        private const val PREF_CITY = "selected_city"
    }

    init {
        // Do NOT load heavy map JSON on startup; only load when user turns Peta ON
        viewModelScope.launch {
            syncBmkg(includeCatalog = true)
            while (isActive) {
                delay(15_000L)
                syncBmkg(includeCatalog = false)
            }
        }
    }

    private fun ensureMapAssetsLoaded() {
        if (mapAssetsLoaded) return
        mapAssetsLoaded = true
        _uiState.update { it.copy(mapAssetsLoading = true) }
        viewModelScope.launch {
            val outlines = runCatching { BmkgClient.loadNusantaraOutlines(getApplication()) }.getOrDefault(emptyList())
            val coasts = runCatching { BmkgClient.loadCoastalSegments(getApplication()) }.getOrDefault(emptyList())
            _uiState.update {
                it.copy(outlines = outlines, coastalSegments = coasts, mapAssetsLoading = false)
            }
        }
    }

    private fun loadSavedCity(): UserLocation {
        val savedName = prefs.getString(PREF_CITY, null)
        return INDONESIAN_CITIES.find { it.name == savedName } ?: INDONESIAN_CITIES.first()
    }

    fun selectCity(city: UserLocation) {
        prefs.edit().putString(PREF_CITY, city.name).apply()
        _uiState.update { state ->
            val est = state.selectedEvent?.let { SeismicEngine.calculateEstimate(it, city) }
            state.copy(userLocation = city, estimate = est)
        }
    }

    fun toggleIndonesiaFilter() {
        _uiState.update { it.copy(indonesiaOnly = !it.indonesiaOnly) }
    }

    fun toggleMap() {
        val next = !_uiState.value.mapEnabled
        if (next) ensureMapAssetsLoaded()
        _uiState.update { it.copy(mapEnabled = next) }
    }

    fun toggleSound() {
        _uiState.update { it.copy(soundEnabled = !it.soundEnabled) }
    }

    fun setBackgroundMonitorEnabled(enabled: Boolean) {
        _uiState.update { it.copy(backgroundMonitorEnabled = enabled) }
    }

    fun setTab(tab: EewsTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun refreshNow() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true) }
            syncBmkg(includeCatalog = false)
            _uiState.update { it.copy(isRefreshing = false) }
        }
    }

    fun selectOrToggleEvent(eq: EarthquakeEvent) {
        val current = _uiState.value.selectedEvent
        if (current?.id == eq.id) {
            stopAndResetToStandby()
            return
        }
        val est = SeismicEngine.calculateEstimate(eq, _uiState.value.userLocation)
        _waveElapsedSec.value = 0.0
        _uiState.update {
            it.copy(
                selectedTsunami = null,
                selectedEvent = eq,
                activeWaveEvent = null,
                estimate = est
            )
        }
        scheduleStandbyReset(ALERT_EXPIRY_MS)
    }

    fun selectOrToggleTsunami(tsu: TsunamiAlert) {
        val current = _uiState.value.selectedTsunami
        if (current?.eventId == tsu.eventId) {
            stopAndResetToStandby()
            return
        }
        val syntheticEq = EarthquakeEvent(
            id = tsu.eventId,
            source = "BMKG-TSUNAMI",
            title = tsu.subject,
            place = tsu.area,
            magnitude = tsu.magnitude,
            depthKm = tsu.depthKm,
            latitude = tsu.latitude,
            longitude = tsu.longitude,
            originTimeUtc = tsu.originTime,
            originTimeMs = 0L,
            potential = tsu.headline,
            tsunami = true
        )
        val est = SeismicEngine.calculateEstimate(syntheticEq, _uiState.value.userLocation)
        _uiState.update {
            it.copy(
                selectedTsunami = tsu,
                selectedEvent = syntheticEq,
                estimate = est
            )
        }
        scheduleStandbyReset(ALERT_EXPIRY_MS)
    }

    fun triggerQuakeSimulation() {
        val city = _uiState.value.userLocation
        val simEq = EarthquakeEvent(
            id = "SIM-${System.currentTimeMillis()}",
            source = "SIMULATOR",
            title = "[SIMULASI] Gempa M6.6 — Sekitar ${city.name}",
            place = "Simulasi Sekitar ${city.name} (Selat/Pesisir)",
            magnitude = 6.6,
            depthKm = 12.0,
            latitude = city.latitude - 0.95,
            longitude = city.longitude - 1.1,
            originTimeUtc = "Simulasi Real-Time",
            originTimeMs = System.currentTimeMillis(),
            felt = "Simulasi Peringatan Dini EEWS",
            potential = "Simulasi: Guncangan Kuat",
            isSimulation = true
        )
        handleIncomingAlert(simEq, tsunami = null)
    }

    fun triggerTsunamiSimulation() {
        val simTsunami = TsunamiAlert(
            eventId = "SIM-TSU-${System.currentTimeMillis()}",
            subject = "[SIMULASI] Warning Tsunami PD-2",
            headline = "SIMULASI Peringatan Dini Tsunami Selat Sunda & Selatan Jawa",
            description = "Simulasi gempa megathrust M7.9 di Selat Sunda.",
            magnitude = 7.9,
            depthKm = 12.0,
            latitude = -6.45,
            longitude = 105.2,
            area = "Selat Sunda (Simulasi Megathrust)",
            originTime = "Simulasi Real-Time",
            timesent = "Sekarang",
            isEnded = false,
            zones = listOf(
                TsunamiWarningZone("BANTEN", "PANDEGLANG", "AWAS", "Hari Ini", "+18 mnt"),
                TsunamiWarningZone("LAMPUNG", "LAMPUNG SELATAN", "AWAS", "Hari Ini", "+20 mnt"),
                TsunamiWarningZone("JABAR", "SUKABUMI", "SIAGA", "Hari Ini", "+28 mnt"),
                TsunamiWarningZone("BENGKULU", "BENGKULU SELATAN", "SIAGA", "Hari Ini", "+32 mnt"),
                TsunamiWarningZone("JATENG", "CILACAP", "WASPADA", "Hari Ini", "+45 mnt"),
                TsunamiWarningZone("SUMBAR", "PESISIR SELATAN", "WASPADA", "Hari Ini", "+50 mnt")
            ),
            observations = listOf(
                TsunamiObservation("Tanjung Lesung", -6.48, 105.65, 3.4, "Sim", "Est"),
                TsunamiObservation("Pelabuhan Ratu", -6.99, 106.54, 1.8, "Sim", "Est")
            ),
            isSimulation = true
        )

        val simEq = EarthquakeEvent(
            id = simTsunami.eventId,
            source = "SIMULATOR",
            title = "[SIMULASI] Gempa M7.9 — Selat Sunda (Potensi Tsunami)",
            place = simTsunami.area,
            magnitude = 7.9,
            depthKm = 12.0,
            latitude = simTsunami.latitude,
            longitude = simTsunami.longitude,
            originTimeUtc = "Simulasi Real-Time",
            originTimeMs = System.currentTimeMillis(),
            felt = "Simulasi Peringatan Tsunami",
            potential = "AWAS (>3m) • SIAGA (1-3m) • WASPADA (0-1m)",
            tsunami = true,
            isSimulation = true
        )
        _uiState.update { it.copy(activeTab = EewsTab.TSUNAMI) }
        handleIncomingAlert(simEq, tsunami = simTsunami)
    }

    fun stopAndResetToStandby() {
        waveTickerJob?.cancel()
        expiryJob?.cancel()
        _waveElapsedSec.value = 0.0
        _uiState.update {
            it.copy(
                selectedEvent = null,
                selectedTsunami = null,
                activeWaveEvent = null,
                estimate = null
            )
        }
    }

    private suspend fun syncBmkg(includeCatalog: Boolean) {
        val snap = BmkgClient.fetchSnapshot(includeCatalog, catalogCache)
        if (snap.historicalEvents.isNotEmpty()) {
            catalogCache = snap.historicalEvents
        }
        _uiState.update { it.copy(snapshot = snap) }

        val felt = snap.latestFelt
        if (felt != null) {
            val prevId = lastPolledFeltId
            lastPolledFeltId = felt.id
            val isFresh = felt.originTimeMs > 0L && (System.currentTimeMillis() - felt.originTimeMs <= ALERT_EXPIRY_MS)
            if (prevId != null && prevId != felt.id && isFresh) {
                handleIncomingAlert(felt, tsunami = snap.activeTsunami)
            } else if (prevId == null && isFresh && _uiState.value.selectedEvent == null) {
                val est = SeismicEngine.calculateEstimate(felt, _uiState.value.userLocation)
                _uiState.update { it.copy(selectedEvent = felt, estimate = est, selectedTsunami = snap.activeTsunami) }
                scheduleStandbyReset((felt.originTimeMs + ALERT_EXPIRY_MS) - System.currentTimeMillis())
            }
        }
    }

    private fun handleIncomingAlert(eq: EarthquakeEvent, tsunami: TsunamiAlert?) {
        if (lastHandledAlertId == eq.id) return
        lastHandledAlertId = eq.id

        val est = SeismicEngine.calculateEstimate(eq, _uiState.value.userLocation)
        val initialOffset = if (eq.isSimulation) 4.0 else 0.0
        _waveElapsedSec.value = initialOffset

        _uiState.update {
            it.copy(
                selectedEvent = eq,
                selectedTsunami = tsunami,
                activeWaveEvent = eq,
                estimate = est
            )
        }

        if (_uiState.value.soundEnabled) {
            val level = if (eq.isSimulation && est.alertLevel == AlertLevel.NORMAL) AlertLevel.WARNING else est.alertLevel
            EewsAlertPlayer.playAlert(getApplication(), level)
        }

        startWaveTicker(initialOffset)
        val expiryDelay = if (eq.isSimulation) ALERT_EXPIRY_MS else (eq.originTimeMs + ALERT_EXPIRY_MS - System.currentTimeMillis())
        scheduleStandbyReset(expiryDelay)
    }

    private fun startWaveTicker(initialOffsetSec: Double) {
        waveTickerJob?.cancel()
        waveTickerJob = viewModelScope.launch {
            val start = System.currentTimeMillis()
            while (isActive) {
                val elapsed = initialOffsetSec + (System.currentTimeMillis() - start) / 1000.0
                if (elapsed > 180.0) {
                    _waveElapsedSec.value = 0.0
                    _uiState.update { it.copy(activeWaveEvent = null) }
                    break
                }
                _waveElapsedSec.value = elapsed
                delay(150L)
            }
        }
    }

    private fun scheduleStandbyReset(delayMs: Long) {
        expiryJob?.cancel()
        if (delayMs <= 0L) {
            stopAndResetToStandby()
            return
        }
        expiryJob = viewModelScope.launch {
            delay(delayMs)
            stopAndResetToStandby()
        }
    }
}
