use crate::models::{EarthquakeEvent, SeismicEstimate, UserLocation};

/// Average crustal P-wave velocity (km/s).
pub const P_WAVE_SPEED_KMS: f64 = 6.0;
/// Average crustal S-wave velocity (km/s).
pub const S_WAVE_SPEED_KMS: f64 = 3.5;

const EARTH_RADIUS_KM: f64 = 6371.0;

/// Great-circle distance between two coordinates in kilometers using the Haversine formula.
pub fn haversine_km(lat1: f64, lon1: f64, lat2: f64, lon2: f64) -> f64 {
    let d_lat = (lat2 - lat1).to_radians();
    let d_lon = (lon2 - lon1).to_radians();
    let r_lat1 = lat1.to_radians();
    let r_lat2 = lat2.to_radians();

    let a = (d_lat / 2.0).sin().powi(2)
        + r_lat1.cos() * r_lat2.cos() * (d_lon / 2.0).sin().powi(2);
    let c = 2.0 * a.sqrt().atan2((1.0 - a).sqrt());
    EARTH_RADIUS_KM * c
}

/// 3D slant distance from hypocenter to surface observer in kilometers.
pub fn hypocenter_distance_km(epicenter_km: f64, depth_km: f64) -> f64 {
    let safe_depth = depth_km.max(1.0);
    (epicenter_km.powi(2) + safe_depth.powi(2)).sqrt()
}

/// Empirical Modified Mercalli Intensity (MMI) attenuation estimate calibrated for Indonesian shallow/deep earthquakes.
/// Combines near-source saturation, geometric spreading, anelastic attenuation, and deep-focus damping.
pub fn estimate_mmi(
    magnitude: f64,
    epicenter_km: f64,
    depth_km: f64,
) -> (f64, String, String, String) {
    let safe_depth = depth_km.max(8.0);
    let r_eff = (epicenter_km.powi(2) + safe_depth.powi(2) + 100.0).sqrt();
    let depth_penalty = 0.006 * (depth_km - 35.0).max(0.0);

    let raw_mmi = (1.45 * magnitude - 3.15 * r_eff.log10() - 0.0035 * r_eff + 2.25 - depth_penalty)
        .clamp(1.0, 12.0);
    let rounded = (raw_mmi * 10.0).round() / 10.0;

    let (roman, label, alert_level) = match raw_mmi.round() as i32 {
        i32::MIN..=1 => ("I", "Tidak Dirasakan", "NORMAL"),
        2 => ("II", "Sangat Lemah", "NORMAL"),
        3 => ("III", "Lemah (Terasa di dalam rumah)", "ADVISORY"),
        4 => ("IV", "Ringan (Jendela/pintu bergetar)", "ADVISORY"),
        5 => ("V", "Sedang (Benda ringan terjatuh)", "WARNING"),
        6 => ("VI", "Kuat (Terasa semua orang, panik)", "WARNING"),
        7 => ("VII", "Sangat Kuat (Kerusakan ringan-sedang)", "CRITICAL"),
        8 => ("VIII", "Parah (Kerusakan bangunan)", "CRITICAL"),
        _ => ("IX+", "Ekstrem (Kerusakan berat)", "CRITICAL"),
    };

    (
        rounded,
        roman.to_string(),
        label.to_string(),
        alert_level.to_string(),
    )
}

/// Computes travel times and estimated local shaking for an event and user location.
pub fn calculate_estimate(event: &EarthquakeEvent, user: &UserLocation) -> SeismicEstimate {
    let epi_km = haversine_km(event.latitude, event.longitude, user.latitude, user.longitude);
    let hypo_km = hypocenter_distance_km(epi_km, event.depth_km);

    let p_sec = hypo_km / P_WAVE_SPEED_KMS;
    let s_sec = hypo_km / S_WAVE_SPEED_KMS;
    let (estimated_mmi, mmi_roman, mmi_label, alert_level) =
        estimate_mmi(event.magnitude, epi_km, event.depth_km);

    SeismicEstimate {
        distance_epicenter_km: (epi_km * 10.0).round() / 10.0,
        distance_hypocenter_km: (hypo_km * 10.0).round() / 10.0,
        p_wave_arrival_sec: (p_sec * 10.0).round() / 10.0,
        s_wave_arrival_sec: (s_sec * 10.0).round() / 10.0,
        estimated_mmi,
        mmi_roman,
        mmi_label,
        alert_level,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_haversine_jakarta_bandung() {
        let dist = haversine_km(-6.2088, 106.8456, -6.9175, 107.6191);
        assert!(dist > 110.0 && dist < 130.0, "dist was {}", dist);
    }

    #[test]
    fn test_calculate_estimate_produces_valid_wave_ordering() {
        let event = EarthquakeEvent {
            id: "test-1".into(),
            source: "TEST".into(),
            title: "Test Eq".into(),
            place: "Selat Sunda".into(),
            magnitude: 6.5,
            depth_km: 15.0,
            latitude: -6.5,
            longitude: 105.4,
            origin_time_utc: "2026-11-30T00:00:00Z".into(),
            origin_time_ms: 0,
            felt: None,
            potential: None,
            instruction: None,
            shakemap_url: None,
            tsunami: false,
            fase: None,
            is_simulation: true,
        };
        let user = UserLocation::default();
        let est = calculate_estimate(&event, &user);
        assert!(est.s_wave_arrival_sec > est.p_wave_arrival_sec);
        assert!(est.estimated_mmi >= 4.0);
    }
}
