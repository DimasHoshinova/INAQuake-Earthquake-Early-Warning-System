use serde::{Deserialize, Serialize};

/// Normalized earthquake event shared across all data sources (BMKG CDN, future InaTEWS WS, or Simulator).
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EarthquakeEvent {
    pub id: String,
    pub source: String,
    pub title: String,
    pub place: String,
    pub magnitude: f64,
    pub depth_km: f64,
    pub latitude: f64,
    pub longitude: f64,
    pub origin_time_utc: String,
    pub origin_time_ms: i64,
    pub felt: Option<String>,
    pub potential: Option<String>,
    pub instruction: Option<String>,
    pub shakemap_url: Option<String>,
    pub tsunami: bool,
    pub fase: Option<String>,
    pub is_simulation: bool,
}

/// User observation location for P/S wave arrival & MMI estimation.
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UserLocation {
    pub name: String,
    pub latitude: f64,
    pub longitude: f64,
}

impl Default for UserLocation {
    fn default() -> Self {
        Self {
            name: "Jakarta".to_string(),
            latitude: -6.2088,
            longitude: 106.8456,
        }
    }
}

/// Computed seismic impact & wave travel times for a specific user location.
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SeismicEstimate {
    pub distance_epicenter_km: f64,
    pub distance_hypocenter_km: f64,
    pub p_wave_arrival_sec: f64,
    pub s_wave_arrival_sec: f64,
    pub estimated_mmi: f64,
    pub mmi_roman: String,
    pub mmi_label: String,
    pub alert_level: String,
}

/// Tsunami coastal warning zone from BMKG CAP XML `<wzarea>`.
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TsunamiWarningZone {
    pub province: String,
    pub district: String,
    pub level: String, // AWAS | SIAGA | WASPADA
    pub eta_date: String,
    pub eta_time: String,
}

/// Tide-gauge tsunami observation from BMKG CAP XML `<obsarea>`.
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TsunamiObservation {
    pub location: String,
    pub latitude: f64,
    pub longitude: f64,
    pub height_m: f64,
    pub date: String,
    pub time: String,
}

/// Normalized tsunami warning entry parsed from `last30tsunamievent.xml`.
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TsunamiAlert {
    pub event_id: String,
    pub subject: String,
    pub headline: String,
    pub description: String,
    pub magnitude: f64,
    pub depth_km: f64,
    pub latitude: f64,
    pub longitude: f64,
    pub area: String,
    pub origin_time: String,
    pub timesent: String,
    pub is_ended: bool,
    pub zones: Vec<TsunamiWarningZone>,
    pub observations: Vec<TsunamiObservation>,
    pub wzmap_url: Option<String>,
    pub ttmap_url: Option<String>,
    pub sshmap_url: Option<String>,
    pub is_simulation: bool,
}

/// Snapshot emitted to the frontend whenever BMKG data updates.
#[derive(Debug, Clone, Serialize, Deserialize, Default)]
#[serde(rename_all = "camelCase")]
pub struct EewsSnapshot {
    pub latest_felt: Option<EarthquakeEvent>,
    pub felt_events: Vec<EarthquakeEvent>,
    pub recent_events: Vec<EarthquakeEvent>,
    pub historical_events: Vec<EarthquakeEvent>,
    pub tsunami_events: Vec<TsunamiAlert>,
    pub active_tsunami: Option<TsunamiAlert>,
    pub last_updated_ms: i64,
    pub source_status: String,
    pub last_error: Option<String>,
}
