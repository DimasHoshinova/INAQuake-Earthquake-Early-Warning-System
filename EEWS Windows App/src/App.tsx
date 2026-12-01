import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { invoke } from '@tauri-apps/api/core';
import { listen } from '@tauri-apps/api/event';
import {
  Activity,
  AlertTriangle,
  MapPin,
  Radio,
  RefreshCw,
  Volume2,
  VolumeX,
  Waves,
} from 'lucide-react';
import { SeismicMap } from './components/SeismicMap';
import {
  INDONESIAN_CITIES,
  type EarthquakeEvent,
  type EewsSnapshot,
  type SeismicEstimate,
  type TsunamiAlert,
  type UserLocation,
} from './types';
import { playEewsAlertSound } from './utils/audio';
import {
  P_WAVE_SPEED_KMS,
  S_WAVE_SPEED_KMS,
  calculateEstimateFallback,
  formatTimeWib,
  getMagnitudeColor,
} from './utils/seismic';

const isTauriEnv = () =>
  typeof window !== 'undefined' && '__TAURI_INTERNALS__' in window;

const ALERT_EXPIRY_MS = 5 * 60 * 1000; // 5 minutes

function isWithinIndonesia(eq: EarthquakeEvent): boolean {
  return (
    eq.latitude >= -12.0 &&
    eq.latitude <= 7.5 &&
    eq.longitude >= 94.0 &&
    eq.longitude <= 142.5
  );
}

function isWithinFiveMinutes(eq: EarthquakeEvent | null): boolean {
  if (!eq || eq.originTimeMs <= 0) return false;
  return Date.now() - eq.originTimeMs <= ALERT_EXPIRY_MS;
}

type TabKey = 'recent' | 'felt' | 'tsunami' | 'catalog';

const STORAGE_CITY_KEY = 'inaquake.selectedCityName';

function loadSavedCity(): UserLocation {
  if (typeof window !== 'undefined') {
    const savedName = window.localStorage.getItem(STORAGE_CITY_KEY);
    if (savedName) {
      const found = INDONESIAN_CITIES.find((c) => c.name === savedName);
      if (found) return found;
    }
  }
  return INDONESIAN_CITIES[0];
}

export function App() {
  const [snapshot, setSnapshot] = useState<EewsSnapshot>({
    latestFelt: null,
    feltEvents: [],
    recentEvents: [],
    historicalEvents: [],
    tsunamiEvents: [],
    activeTsunami: null,
    lastUpdatedMs: 0,
    sourceStatus: 'CONNECTING',
    lastError: null,
  });
  const [selectedEvent, setSelectedEvent] = useState<EarthquakeEvent | null>(null);
  const [selectedTsunami, setSelectedTsunami] = useState<TsunamiAlert | null>(null);
  const [activeWaveEvent, setActiveWaveEvent] = useState<EarthquakeEvent | null>(null);
  const [alertExpiresAtMs, setAlertExpiresAtMs] = useState<number | null>(null);
  const [waveElapsedSec, setWaveElapsedSec] = useState(0);
  const [userLocation, setUserLocation] = useState<UserLocation>(loadSavedCity);
  const [estimate, setEstimate] = useState<SeismicEstimate | null>(null);
  const [soundEnabled, setSoundEnabled] = useState(true);
  const [indonesiaOnly, setIndonesiaOnly] = useState(true);
  const [activeTab, setActiveTab] = useState<TabKey>('recent');
  const [refreshing, setRefreshing] = useState(false);

  const soundEnabledRef = useRef(soundEnabled);
  soundEnabledRef.current = soundEnabled;
  const userLocationRef = useRef(userLocation);
  userLocationRef.current = userLocation;
  const lastAlertIdRef = useRef<string | null>(null);

  const computeEstimate = useCallback(
    async (eq: EarthquakeEvent, loc: UserLocation): Promise<SeismicEstimate> => {
      if (isTauriEnv()) {
        try {
          return await invoke<SeismicEstimate>('calculate_seismic', {
            event: eq,
            userLocation: loc,
          });
        } catch {
          // fallback below
        }
      }
      return calculateEstimateFallback(eq, loc);
    },
    []
  );

  const handleIncomingAlert = useCallback(
    async (eq: EarthquakeEvent) => {
      if (lastAlertIdRef.current === eq.id) return;
      lastAlertIdRef.current = eq.id;

      setSelectedEvent(eq);
      setActiveWaveEvent(eq);
      setAlertExpiresAtMs(
        eq.isSimulation ? Date.now() + ALERT_EXPIRY_MS : eq.originTimeMs + ALERT_EXPIRY_MS
      );
      setWaveElapsedSec(eq.isSimulation ? 4 : 0);
      const est = await computeEstimate(eq, userLocationRef.current);
      setEstimate(est);
      if (soundEnabledRef.current) {
        playEewsAlertSound(eq.isSimulation && est.alertLevel === 'NORMAL' ? 'WARNING' : est.alertLevel);
      }
    },
    [computeEstimate]
  );

  // Initial load + Tauri event listeners
  useEffect(() => {
    if (!isTauriEnv()) {
      setSnapshot((prev) => ({
        ...prev,
        sourceStatus: 'ONLINE',
        lastUpdatedMs: Date.now(),
      }));
      return;
    }

    let unlistenUpdate: (() => void) | undefined;
    let unlistenAlert: (() => void) | undefined;

    (async () => {
      try {
        const snap = await invoke<EewsSnapshot>('get_snapshot');
        setSnapshot(snap);
        if (isWithinFiveMinutes(snap.latestFelt)) {
          setSelectedEvent((curr) => curr ?? snap.latestFelt);
          setAlertExpiresAtMs((curr) => curr ?? snap.latestFelt!.originTimeMs + ALERT_EXPIRY_MS);
        }
        if (snap.activeTsunami) setSelectedTsunami(snap.activeTsunami);
      } catch (err) {
        console.error('Failed to get initial snapshot:', err);
      }

      unlistenUpdate = await listen<EewsSnapshot>('eews:update', (event) => {
        setSnapshot(event.payload);
        if (isWithinFiveMinutes(event.payload.latestFelt)) {
          setSelectedEvent((curr) => curr ?? event.payload.latestFelt);
          setAlertExpiresAtMs(
            (curr) => curr ?? event.payload.latestFelt!.originTimeMs + ALERT_EXPIRY_MS
          );
        }
        if (event.payload.activeTsunami) {
          setSelectedTsunami((curr) => curr ?? event.payload.activeTsunami);
        }
      });

      unlistenAlert = await listen<EarthquakeEvent>('eews:alert', (event) => {
        void handleIncomingAlert(event.payload);
      });
    })();

    return () => {
      unlistenUpdate?.();
      unlistenAlert?.();
    };
  }, [handleIncomingAlert]);

  // Recompute seismic estimate whenever selected event or user city changes
  useEffect(() => {
    if (!selectedEvent) {
      setEstimate(null);
      return;
    }
    let cancelled = false;
    computeEstimate(selectedEvent, userLocation).then((est) => {
      if (!cancelled) setEstimate(est);
    });
    return () => {
      cancelled = true;
    };
  }, [selectedEvent, userLocation, computeEstimate]);

  // Auto-clear active earthquake/tsunami mention after 5 minutes and return to default standby
  useEffect(() => {
    if (!alertExpiresAtMs) return;
    const remaining = alertExpiresAtMs - Date.now();
    if (remaining <= 0) {
      setActiveWaveEvent(null);
      setWaveElapsedSec(0);
      setSelectedEvent(null);
      setSelectedTsunami(null);
      setAlertExpiresAtMs(null);
      return;
    }

    const timeout = window.setTimeout(() => {
      setActiveWaveEvent(null);
      setWaveElapsedSec(0);
      setSelectedEvent(null);
      setSelectedTsunami(null);
      setAlertExpiresAtMs(null);
    }, remaining);

    return () => window.clearTimeout(timeout);
  }, [alertExpiresAtMs]);

  // Real-time P/S wave animation ticker (stops after 180 seconds)
  useEffect(() => {
    if (!activeWaveEvent) return;
    const initialOffsetSec = activeWaveEvent.isSimulation ? 4 : 0;
    const start = performance.now();
    const timer = window.setInterval(() => {
      const elapsed = initialOffsetSec + (performance.now() - start) / 1000;
      if (elapsed > 180) {
        setActiveWaveEvent(null);
        setWaveElapsedSec(0);
        window.clearInterval(timer);
        return;
      }
      setWaveElapsedSec(elapsed);
    }, 100);
    return () => window.clearInterval(timer);
  }, [activeWaveEvent]);

  const handleSelectEvent = useCallback((eq: EarthquakeEvent) => {
    setSelectedTsunami(null);
    setSelectedEvent((curr) => {
      if (curr?.id === eq.id) {
        setActiveWaveEvent(null);
        setWaveElapsedSec(0);
        setAlertExpiresAtMs(null);
        return null;
      }
      setAlertExpiresAtMs(Date.now() + ALERT_EXPIRY_MS);
      return eq;
    });
  }, []);

  const handleSelectTsunami = useCallback((tsu: TsunamiAlert) => {
    setSelectedTsunami((curr) => {
      if (curr?.eventId === tsu.eventId) {
        setSelectedEvent(null);
        setActiveWaveEvent(null);
        setWaveElapsedSec(0);
        setAlertExpiresAtMs(null);
        return null;
      }
      setSelectedEvent({
        id: tsu.eventId,
        source: 'BMKG-TSUNAMI',
        title: tsu.subject,
        place: tsu.area,
        magnitude: tsu.magnitude,
        depthKm: tsu.depthKm,
        latitude: tsu.latitude,
        longitude: tsu.longitude,
        originTimeUtc: tsu.originTime,
        originTimeMs: 0,
        felt: null,
        potential: tsu.headline,
        instruction: null,
        shakemapUrl: null,
        tsunami: true,
        fase: null,
        isSimulation: false,
      });
      setAlertExpiresAtMs(Date.now() + ALERT_EXPIRY_MS);
      return tsu;
    });
  }, []);

  const handleStopSimulation = useCallback(() => {
    setActiveWaveEvent(null);
    setWaveElapsedSec(0);
    setSelectedEvent(null);
    setSelectedTsunami(null);
    setAlertExpiresAtMs(null);
  }, []);

  const handleRefresh = async () => {
    if (!isTauriEnv()) return;
    setRefreshing(true);
    try {
      const snap = await invoke<EewsSnapshot>('refresh_now');
      setSnapshot(snap);
    } finally {
      setRefreshing(false);
    }
  };

  const handleSimulate = async () => {
    // Simulate a strong shallow quake ~160 km from the user's current city for realistic countdown testing
    const simLat = userLocation.latitude - 0.95;
    const simLon = userLocation.longitude - 1.1;
    const place = `Simulasi Sekitar ${userLocation.name} (Selat/Pesisir)`;

    if (isTauriEnv()) {
      const sim = await invoke<EarthquakeEvent>('trigger_simulation', {
        latitude: simLat,
        longitude: simLon,
        magnitude: 6.6,
        depthKm: 12,
        place,
      });
      void handleIncomingAlert(sim);
      return;
    }

    const simEq: EarthquakeEvent = {
      id: `SIM-${Date.now()}`,
      source: 'SIMULATOR',
      title: `[SIMULASI] Gempa M6.6 — ${place}`,
      place,
      magnitude: 6.6,
      depthKm: 12,
      latitude: simLat,
      longitude: simLon,
      originTimeUtc: new Date().toISOString(),
      originTimeMs: Date.now(),
      felt: 'Simulasi Peringatan Dini EEWS',
      potential: 'Simulasi: Guncangan Kuat',
      instruction: 'Ini adalah mode simulasi EEWS. Berlindung di bawah meja yang kokoh.',
      shakemapUrl: null,
      tsunami: false,
      fase: 'SIM',
      isSimulation: true,
    };
    void handleIncomingAlert(simEq);
  };

  const handleSimulateTsunami = async () => {
    const simTsunami: TsunamiAlert = {
      eventId: `SIM-TSU-${Date.now()}`,
      subject: '[SIMULASI] Warning Tsunami PD-2',
      headline: 'SIMULASI Peringatan Dini Tsunami Selat Sunda & Selatan Jawa (AWAS >3m, SIAGA 1-3m, WASPADA 0-1m)',
      description: 'Simulasi gempa megathrust M7.9 di Selat Sunda dengan potensi tsunami.',
      magnitude: 7.9,
      depthKm: 12,
      latitude: -6.45,
      longitude: 105.2,
      area: 'Selat Sunda (Simulasi Megathrust)',
      originTime: new Date().toLocaleTimeString('id-ID') + ' WIB',
      timesent: new Date().toLocaleString('id-ID'),
      isEnded: false,
      zones: [
        { province: 'BANTEN', district: 'PANDEGLANG', level: 'AWAS', etaDate: 'Hari Ini', etaTime: '+18 mnt' },
        { province: 'LAMPUNG', district: 'LAMPUNG SELATAN', level: 'AWAS', etaDate: 'Hari Ini', etaTime: '+20 mnt' },
        { province: 'JABAR', district: 'SUKABUMI', level: 'SIAGA', etaDate: 'Hari Ini', etaTime: '+28 mnt' },
        { province: 'BENGKULU', district: 'BENGKULU SELATAN', level: 'SIAGA', etaDate: 'Hari Ini', etaTime: '+32 mnt' },
        { province: 'JATENG', district: 'CILACAP', level: 'WASPADA', etaDate: 'Hari Ini', etaTime: '+45 mnt' },
        { province: 'SUMBAR', district: 'PESISIR SELATAN', level: 'WASPADA', etaDate: 'Hari Ini', etaTime: '+50 mnt' },
      ],
      observations: [
        { location: 'Tanjung Lesung (Sim)', latitude: -6.48, longitude: 105.65, heightM: 3.4, date: 'Simulasi', time: 'Estimasi' },
        { location: 'Pelabuhan Ratu (Sim)', latitude: -6.99, longitude: 106.54, heightM: 1.8, date: 'Simulasi', time: 'Estimasi' },
      ],
      wzmapUrl: null,
      ttmapUrl: null,
      sshmapUrl: null,
      isSimulation: true,
    };

    const simEq: EarthquakeEvent = {
      id: simTsunami.eventId,
      source: 'SIMULATOR',
      title: '[SIMULASI] Gempa M7.9 — Selat Sunda (Potensi Tsunami)',
      place: simTsunami.area,
      magnitude: 7.9,
      depthKm: 12,
      latitude: simTsunami.latitude,
      longitude: simTsunami.longitude,
      originTimeUtc: new Date().toISOString(),
      originTimeMs: Date.now(),
      felt: 'Simulasi Peringatan Tsunami',
      potential: 'AWAS (>3m) • SIAGA (1-3m) • WASPADA (0-1m)',
      instruction: 'Segera evakuasi ke tempat tinggi menjauhi pantai.',
      shakemapUrl: null,
      tsunami: true,
      fase: 'SIM',
      isSimulation: true,
    };

    setSelectedTsunami(simTsunami);
    setActiveTab('tsunami');
    void handleIncomingAlert(simEq);
  };

  const pWaveRadiusKm = activeWaveEvent ? waveElapsedSec * P_WAVE_SPEED_KMS : 0;
  const sWaveRadiusKm = activeWaveEvent ? waveElapsedSec * S_WAVE_SPEED_KMS : 0;

  const sCountdownSec = useMemo(() => {
    if (!activeWaveEvent || !estimate) return null;
    return Math.max(0, estimate.sWaveArrivalSec - waveElapsedSec);
  }, [activeWaveEvent, estimate, waveElapsedSec]);

  const filteredRecentEvents = useMemo(() => {
    if (!indonesiaOnly) return snapshot.recentEvents;
    return snapshot.recentEvents.filter(isWithinIndonesia);
  }, [snapshot.recentEvents, indonesiaOnly]);

  const listItems = useMemo(() => {
    if (activeTab === 'felt') {
      if (snapshot.feltEvents.length > 0) return snapshot.feltEvents;
      return snapshot.latestFelt ? [snapshot.latestFelt] : [];
    }
    if (activeTab === 'catalog') {
      return snapshot.historicalEvents;
    }
    return filteredRecentEvents;
  }, [activeTab, snapshot, filteredRecentEvents]);

  const statusDotClass =
    snapshot.sourceStatus === 'ONLINE'
      ? 'online'
      : snapshot.sourceStatus === 'OFFLINE'
      ? 'offline'
      : 'connecting';

  return (
    <div className="app-shell">
      <header className="topbar">
        <div className="brand">
          <div className="brand-icon">
            <Activity size={18} />
          </div>
          <div>
            <div className="brand-title">InaQuake EEWS</div>
            <div className="brand-sub">Monitor Gempa Indonesia • BMKG InaTEWS</div>
          </div>
        </div>

        <div className="topbar-controls">
          <div className="status-pill" title={snapshot.lastError ?? 'Terhubung ke BMKG CDN'}>
            <span className={`status-dot ${statusDotClass}`} />
            <span>BMKG: {snapshot.sourceStatus}</span>
          </div>

          <label className="select-city" title="Lokasi Pengamat Anda (Tersimpan Otomatis)">
            <MapPin size={14} color="#22c55e" />
            <select
              value={userLocation.name}
              onChange={(e) => {
                const found = INDONESIAN_CITIES.find((c) => c.name === e.target.value);
                if (found) {
                  setUserLocation(found);
                  window.localStorage.setItem(STORAGE_CITY_KEY, found.name);
                }
              }}
              style={{
                background: 'transparent',
                border: 'none',
                color: 'inherit',
                outline: 'none',
                cursor: 'pointer',
              }}
            >
              {[...INDONESIAN_CITIES]
                .sort((a, b) => a.name.localeCompare(b.name, 'id'))
                .map((city) => (
                  <option key={city.name} value={city.name} style={{ background: '#0d1424' }}>
                    {city.name}
                  </option>
                ))}
            </select>
          </label>

          <button
            className="btn"
            onClick={() => setIndonesiaOnly((v) => !v)}
            title="Filter wilayah gempa pada peta & daftar terkini"
            style={
              indonesiaOnly
                ? { borderColor: 'rgba(56, 189, 248, 0.5)', color: '#7dd3fc' }
                : undefined
            }
          >
            <span>{indonesiaOnly ? 'Filter: Indonesia' : 'Filter: Global'}</span>
          </button>

          <button
            className="btn"
            onClick={() => setSoundEnabled((s) => !s)}
            title={soundEnabled ? 'Matikan Suara Alarm' : 'Aktifkan Suara Alarm'}
          >
            {soundEnabled ? <Volume2 size={14} /> : <VolumeX size={14} />}
            <span>{soundEnabled ? 'Alarm ON' : 'Mute'}</span>
          </button>

          <button className="btn" onClick={handleRefresh} disabled={refreshing}>
            <RefreshCw size={14} className={refreshing ? 'spin' : ''} />
            <span>Refresh</span>
          </button>

          <button className="btn btn-sim" onClick={handleSimulate}>
            <AlertTriangle size={14} />
            <span>Simulasi Gempa</span>
          </button>

          <button className="btn btn-tsunami" onClick={handleSimulateTsunami}>
            <Waves size={14} />
            <span>Simulasi Tsunami</span>
          </button>
          {(activeWaveEvent || selectedTsunami?.isSimulation) && (
            <button
              className="btn"
              style={{
                background: 'rgba(239, 68, 68, 0.25)',
                borderColor: '#ef4444',
                color: '#fecaca',
                fontWeight: 700,
              }}
              onClick={handleStopSimulation}
            >
              <span>■ Matikan Simulasi</span>
            </button>
          )}
        </div>
      </header>

      <main className="main-grid">
        <section className="map-pane">
          <SeismicMap
            recentEvents={filteredRecentEvents}
            selectedEvent={selectedEvent}
            selectedTsunami={selectedTsunami}
            activeWaveEvent={activeWaveEvent}
            pWaveRadiusKm={pWaveRadiusKm}
            sWaveRadiusKm={sWaveRadiusKm}
            cities={INDONESIAN_CITIES}
            userLocation={userLocation}
            onSelectEvent={handleSelectEvent}
          />

          {activeWaveEvent && estimate && (
            <div
              className={`wave-banner ${
                estimate.alertLevel === 'CRITICAL' ? 'critical' : ''
              }`}
            >
              <div>
                <div style={{ display: 'flex', alignItems: 'center', gap: 6, fontWeight: 700 }}>
                  <Waves size={16} color="#fb923c" />
                  <span>
                    {activeWaveEvent.isSimulation ? 'SIMULASI EEWS AKTIF' : 'PERINGATAN GEMPA'}
                  </span>
                </div>
                <div style={{ fontSize: 12, marginTop: 3, color: '#e2e8f0' }}>
                  M{activeWaveEvent.magnitude.toFixed(1)} • {activeWaveEvent.place}
                </div>
                <div style={{ fontSize: 11, marginTop: 2, color: '#cbd5e1' }}>
                  Estimasi di {userLocation.name}: <strong>MMI {estimate.mmiRoman}</strong> (
                  {estimate.mmiLabel})
                </div>
              </div>

              <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
                <div style={{ textAlign: 'right' }}>
                  <div style={{ fontSize: 10, color: '#cbd5e1', textTransform: 'uppercase' }}>
                    {sCountdownSec && sCountdownSec > 0 ? 'Gelombang S Tiba' : 'Gelombang S Tiba!'}
                  </div>
                  <div className="countdown-num">
                    {sCountdownSec !== null ? `${sCountdownSec.toFixed(1)}s` : '--'}
                  </div>
                </div>
                <button
                  className="btn"
                  style={{
                    height: 30,
                    background: 'rgba(15, 23, 42, 0.85)',
                    borderColor: 'rgba(248, 113, 113, 0.7)',
                    color: '#fecaca',
                    fontWeight: 700,
                  }}
                  onClick={handleStopSimulation}
                  title="Matikan simulasi dan kembali ke standby"
                >
                  Matikan
                </button>
              </div>
            </div>
          )}

          <div className="map-legend">
            <span className="legend-item">
              <span className="legend-dot" style={{ background: '#22c55e' }} />
              Lokasi Anda ({userLocation.name})
            </span>
            <span className="legend-item">
              <span className="legend-dot" style={{ background: '#38bdf8' }} />
              P-Wave (6.0 km/s)
            </span>
            <span className="legend-item">
              <span className="legend-dot" style={{ background: '#f97316' }} />
              S-Wave (3.5 km/s)
            </span>
            <span className="legend-item">
              <span className="legend-dot" style={{ background: '#c026d3' }} />
              AWAS (&gt;3m)
            </span>
            <span className="legend-item">
              <span className="legend-dot" style={{ background: '#ef4444' }} />
              SIAGA (1-3m)
            </span>
            <span className="legend-item">
              <span className="legend-dot" style={{ background: '#eab308' }} />
              WASPADA (0-1m)
            </span>
          </div>
        </section>

        <aside className="sidebar">
          {selectedEvent ? (
            <div className="detail-card">
              <div className="detail-header">
                <div
                  className="mag-badge"
                  style={{ background: getMagnitudeColor(selectedEvent.magnitude) }}
                >
                  <span>MAG</span>
                  <span>{selectedEvent.magnitude.toFixed(1)}</span>
                </div>
                <div style={{ minWidth: 0, flex: 1 }}>
                  <div className="detail-title">{selectedEvent.place}</div>
                  <div className="detail-meta">
                    <span>Kedalaman: {selectedEvent.depthKm} km</span>
                    <span>•</span>
                    <span>
                      {selectedEvent.latitude.toFixed(2)}°, {selectedEvent.longitude.toFixed(2)}°
                    </span>
                  </div>
                  <div className="detail-meta">
                    <span>{formatTimeWib(selectedEvent.originTimeUtc, selectedEvent.originTimeMs)}</span>
                  </div>
                </div>
              </div>

              {estimate && (
                <div className="estimate-grid">
                  <div className="est-box">
                    <div className="est-label">Jarak ke {userLocation.name}</div>
                    <div className="est-val">{estimate.distanceEpicenterKm} km</div>
                  </div>
                  <div className="est-box">
                    <div className="est-label">Waktu Tiba P / S</div>
                    <div className="est-val">
                      {estimate.pWaveArrivalSec}s / {estimate.sWaveArrivalSec}s
                    </div>
                  </div>
                  <div className="est-box">
                    <div className="est-label">Est. MMI Lokal</div>
                    <div className="est-val">
                      {estimate.mmiRoman} ({estimate.estimatedMmi})
                    </div>
                  </div>
                </div>
              )}

              {(selectedEvent.felt || selectedEvent.potential) && (
                <div className="felt-box">
                  {selectedEvent.potential && (
                    <div style={{ fontWeight: 700, marginBottom: 2 }}>{selectedEvent.potential}</div>
                  )}
                  {selectedEvent.felt && <div>Dirasakan: {selectedEvent.felt}</div>}
                </div>
              )}
            </div>
          ) : (
            <div className="detail-card" style={{ color: '#94a3b8' }}>
              <div style={{ fontWeight: 700, color: '#22c55e', marginBottom: 4 }}>
                ● STANDBY / NORMAL
              </div>
              <div style={{ fontSize: 12 }}>
                Tidak ada informasi gempa aktif (otomatis kembali ke default setelah 5 menit).
              </div>
            </div>
          )}

          <div className="tabs">
            <button
              className={`tab-btn ${activeTab === 'recent' ? 'active' : ''}`}
              onClick={() => setActiveTab('recent')}
            >
              Terkini ({filteredRecentEvents.length})
            </button>
            <button
              className={`tab-btn ${activeTab === 'felt' ? 'active' : ''}`}
              onClick={() => setActiveTab('felt')}
            >
              Dirasakan ({snapshot.feltEvents.length})
            </button>
            <button
              className={`tab-btn ${activeTab === 'tsunami' ? 'active' : ''}`}
              onClick={() => setActiveTab('tsunami')}
            >
              Tsunami ({snapshot.tsunamiEvents.length})
            </button>
            <button
              className={`tab-btn ${activeTab === 'catalog' ? 'active' : ''}`}
              onClick={() => setActiveTab('catalog')}
            >
              Katalog ({snapshot.historicalEvents.length})
            </button>
          </div>

          {selectedTsunami && (
            <div
              style={{
                padding: '8px 12px',
                background: selectedTsunami.isEnded
                  ? 'rgba(56, 189, 248, 0.1)'
                  : 'rgba(192, 38, 211, 0.15)',
                borderBottom: '1px solid var(--border-subtle)',
                fontSize: 11,
              }}
            >
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', fontWeight: 700 }}>
                <span>{selectedTsunami.subject}</span>
                <button
                  className="btn"
                  style={{ height: 22, padding: '0 7px', fontSize: 10 }}
                  onClick={() => setSelectedTsunami(null)}
                >
                  Tutup Garis
                </button>
              </div>
              <div style={{ marginTop: 3, color: '#cbd5e1' }}>
                Zona Pesisir: {selectedTsunami.zones.length} wilayah • Tide Gauge: {selectedTsunami.observations.length} titik
              </div>
            </div>
          )}

          <div className="event-list">
            {activeTab === 'tsunami'
              ? snapshot.tsunamiEvents.map((tsu) => (
                  <button
                    key={tsu.eventId}
                    className={`event-item ${selectedTsunami?.eventId === tsu.eventId ? 'selected' : ''}`}
                    onClick={() => handleSelectTsunami(tsu)}
                  >
                    <div
                      className="item-mag"
                      style={{ background: tsu.isEnded ? '#38bdf8' : '#c026d3', color: '#fff' }}
                    >
                      {tsu.magnitude.toFixed(1)}
                    </div>
                    <div className="item-body">
                      <div className="item-place">
                        {tsu.subject} • {tsu.area}
                      </div>
                      <div className="item-sub">
                        {tsu.timesent} • {tsu.zones.length} zona ({tsu.observations.length} obs)
                      </div>
                    </div>
                  </button>
                ))
              : listItems.map((eq) => (
                  <button
                    key={`${eq.source}-${eq.id}`}
                    className={`event-item ${selectedEvent?.id === eq.id ? 'selected' : ''}`}
                    onClick={() => handleSelectEvent(eq)}
                  >
                    <div
                      className="item-mag"
                      style={{ background: getMagnitudeColor(eq.magnitude) }}
                    >
                      {eq.magnitude.toFixed(1)}
                    </div>
                    <div className="item-body">
                      <div className="item-place">{eq.place}</div>
                      <div className="item-sub">
                        {eq.depthKm} km • {formatTimeWib(eq.originTimeUtc, eq.originTimeMs)}
                      </div>
                    </div>
                  </button>
                ))}
          </div>

          <div className="footer-note">
            <span style={{ display: 'inline-flex', alignItems: 'center', gap: 5 }}>
              <Radio size={12} color="#38bdf8" />
              Sumber: cdn.bmkg.go.id
            </span>
            <span>
              {snapshot.lastUpdatedMs > 0
                ? `Update: ${new Date(snapshot.lastUpdatedMs).toLocaleTimeString('id-ID')} WIB`
                : 'Menunggu sinkronisasi'}
            </span>
          </div>
        </aside>
      </main>
    </div>
  );
}

export default App;
