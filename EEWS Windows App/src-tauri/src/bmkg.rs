use crate::models::{EarthquakeEvent, TsunamiAlert, TsunamiObservation, TsunamiWarningZone};
use chrono::{DateTime, NaiveDateTime, TimeZone, Utc};
use serde::Deserialize;
use serde_json::Value;
use std::future::Future;
use std::pin::Pin;
use std::time::{SystemTime, UNIX_EPOCH};

const BMKG_FELT_URL: &str = "https://cdn.bmkg.go.id/datagempa.json";
const BMKG_FELT_LIST_URL: &str = "https://data.bmkg.go.id/DataMKG/TEWS/gempadirasakan.json";
const BMKG_RECENT_QL_URL: &str = "https://cdn.bmkg.go.id/3mgempaQL.json";
const BMKG_CATALOG_URL: &str = "https://cdn.bmkg.go.id/katalog_gempa.json";
const BMKG_TSUNAMI_XML_URL: &str = "https://cdn.bmkg.go.id/last30tsunamievent.xml";

/// Pluggable data source trait so BMKG CDN can later be swapped or paired with a sub-second WebSocket/MQTT InaTEWS stream.
pub trait EarthquakeDataSource: Send + Sync {
    fn name(&self) -> &'static str;
    fn fetch_latest_felt(
        &self,
    ) -> Pin<Box<dyn Future<Output = Result<Option<EarthquakeEvent>, String>> + Send + '_>>;
    fn fetch_felt_list(
        &self,
    ) -> Pin<Box<dyn Future<Output = Result<Vec<EarthquakeEvent>, String>> + Send + '_>>;
    fn fetch_recent_events(
        &self,
        limit: usize,
    ) -> Pin<Box<dyn Future<Output = Result<Vec<EarthquakeEvent>, String>> + Send + '_>>;
    fn fetch_historical_events(
        &self,
        limit: usize,
    ) -> Pin<Box<dyn Future<Output = Result<Vec<EarthquakeEvent>, String>> + Send + '_>>;
    fn fetch_tsunami_events(
        &self,
    ) -> Pin<Box<dyn Future<Output = Result<Vec<TsunamiAlert>, String>> + Send + '_>>;
}

pub struct BmkgCdnSource {
    client: reqwest::Client,
}

impl BmkgCdnSource {
    pub fn new() -> Self {
        let client = reqwest::Client::builder()
            .timeout(std::time::Duration::from_secs(12))
            .user_agent("InaQuake-EEWS/0.1 (Windows)")
            .build()
            .expect("failed to build reqwest client");
        Self { client }
    }

    fn cache_busted_url(base: &str) -> String {
        let now_ms = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_millis())
            .unwrap_or(0);
        format!("{}?t={}", base, now_ms)
    }
}

impl EarthquakeDataSource for BmkgCdnSource {
    fn name(&self) -> &'static str {
        "BMKG-InaTEWS-CDN"
    }

    fn fetch_latest_felt(
        &self,
    ) -> Pin<Box<dyn Future<Output = Result<Option<EarthquakeEvent>, String>> + Send + '_>> {
        Box::pin(async move {
            let url = Self::cache_busted_url(BMKG_FELT_URL);
            let text = self
                .client
                .get(&url)
                .send()
                .await
                .map_err(|e| format!("Network error (datagempa): {e}"))?
                .error_for_status()
                .map_err(|e| format!("HTTP error (datagempa): {e}"))?
                .text()
                .await
                .map_err(|e| format!("Read error (datagempa): {e}"))?;
            parse_datagempa_json(&text).map(Some)
        })
    }

    fn fetch_felt_list(
        &self,
    ) -> Pin<Box<dyn Future<Output = Result<Vec<EarthquakeEvent>, String>> + Send + '_>> {
        Box::pin(async move {
            let url = Self::cache_busted_url(BMKG_FELT_LIST_URL);
            let text = self
                .client
                .get(&url)
                .send()
                .await
                .map_err(|e| format!("Network error (gempadirasakan): {e}"))?
                .error_for_status()
                .map_err(|e| format!("HTTP error (gempadirasakan): {e}"))?
                .text()
                .await
                .map_err(|e| format!("Read error (gempadirasakan): {e}"))?;
            parse_gempadirasakan_json(&text)
        })
    }

    fn fetch_recent_events(
        &self,
        limit: usize,
    ) -> Pin<Box<dyn Future<Output = Result<Vec<EarthquakeEvent>, String>> + Send + '_>> {
        Box::pin(async move {
            let url = Self::cache_busted_url(BMKG_RECENT_QL_URL);
            let text = self
                .client
                .get(&url)
                .send()
                .await
                .map_err(|e| format!("Network error (3mgempaQL): {e}"))?
                .error_for_status()
                .map_err(|e| format!("HTTP error (3mgempaQL): {e}"))?
                .text()
                .await
                .map_err(|e| format!("Read error (3mgempaQL): {e}"))?;
            parse_3mgempa_ql_json(&text, limit)
        })
    }

    fn fetch_historical_events(
        &self,
        limit: usize,
    ) -> Pin<Box<dyn Future<Output = Result<Vec<EarthquakeEvent>, String>> + Send + '_>> {
        Box::pin(async move {
            let url = Self::cache_busted_url(BMKG_CATALOG_URL);
            let text = self
                .client
                .get(&url)
                .send()
                .await
                .map_err(|e| format!("Network error (katalog_gempa): {e}"))?
                .error_for_status()
                .map_err(|e| format!("HTTP error (katalog_gempa): {e}"))?
                .text()
                .await
                .map_err(|e| format!("Read error (katalog_gempa): {e}"))?;
            parse_katalog_gempa_json(&text, limit)
        })
    }

    fn fetch_tsunami_events(
        &self,
    ) -> Pin<Box<dyn Future<Output = Result<Vec<TsunamiAlert>, String>> + Send + '_>> {
        Box::pin(async move {
            let url = Self::cache_busted_url(BMKG_TSUNAMI_XML_URL);
            let text = self
                .client
                .get(&url)
                .send()
                .await
                .map_err(|e| format!("Network error (last30tsunamievent): {e}"))?
                .error_for_status()
                .map_err(|e| format!("HTTP error (last30tsunamievent): {e}"))?
                .text()
                .await
                .map_err(|e| format!("Read error (last30tsunamievent): {e}"))?;
            Ok(parse_last30_tsunami_xml(&text))
        })
    }
}

// --- Raw BMKG JSON Schemas ---

#[derive(Deserialize)]
struct RawDataGempa {
    identifier: Option<String>,
    sent: Option<String>,
    info: RawDataGempaInfo,
}

#[derive(Deserialize)]
struct RawDataGempaInfo {
    event: Option<String>,
    point: Option<RawPoint>,
    latitude: Option<String>,
    longitude: Option<String>,
    magnitude: Option<Value>,
    depth: Option<String>,
    area: Option<String>,
    eventid: Option<String>,
    potential: Option<String>,
    subject: Option<String>,
    instruction: Option<String>,
    shakemap: Option<String>,
    felt: Option<String>,
}

#[derive(Deserialize)]
struct RawPoint {
    coordinates: String,
}

#[derive(Deserialize)]
struct RawFeltListRoot {
    #[serde(rename = "Infogempa")]
    infogempa: RawFeltListInfo,
}

#[derive(Deserialize)]
struct RawFeltListInfo {
    gempa: Vec<RawFeltListItem>,
}

#[derive(Deserialize)]
struct RawFeltListItem {
    #[serde(rename = "DateTime")]
    date_time: String,
    #[serde(rename = "Coordinates")]
    coordinates: String,
    #[serde(rename = "Magnitude")]
    magnitude: String,
    #[serde(rename = "Kedalaman")]
    kedalaman: String,
    #[serde(rename = "Wilayah")]
    wilayah: String,
    #[serde(rename = "Dirasakan")]
    dirasakan: Option<String>,
}

pub fn parse_gempadirasakan_json(raw: &str) -> Result<Vec<EarthquakeEvent>, String> {
    let parsed: RawFeltListRoot =
        serde_json::from_str(raw).map_err(|e| format!("Parse error (gempadirasakan): {e}"))?;

    let mut events = Vec::new();
    for item in parsed.infogempa.gempa {
        // Coordinates in gempadirasakan.json are "lat,lon"
        let mut parts = item.coordinates.split(',');
        let lat = match parts.next().and_then(|s| s.trim().parse::<f64>().ok()) {
            Some(v) => v,
            None => continue,
        };
        let lon = match parts.next().and_then(|s| s.trim().parse::<f64>().ok()) {
            Some(v) => v,
            None => continue,
        };

        let magnitude = parse_leading_f64(&item.magnitude).unwrap_or(0.0);
        let depth_km = parse_leading_f64(&item.kedalaman).unwrap_or(10.0);
        let (origin_time_utc, origin_time_ms) = DateTime::parse_from_rfc3339(&item.date_time)
            .ok()
            .map(|dt| {
                let utc = dt.with_timezone(&Utc);
                (utc.to_rfc3339(), utc.timestamp_millis())
            })
            .unwrap_or_else(|| (item.date_time.clone(), 0));

        events.push(EarthquakeEvent {
            id: format!("felt-{}", origin_time_ms),
            source: "BMKG-DIRASAKAN".to_string(),
            title: format!("M{:.1} — {}", magnitude, item.wilayah),
            place: item.wilayah,
            magnitude,
            depth_km,
            latitude: lat,
            longitude: lon,
            origin_time_utc,
            origin_time_ms,
            felt: item.dirasakan,
            potential: Some("Gempa Dirasakan (BMKG)".to_string()),
            instruction: None,
            shakemap_url: None,
            tsunami: false,
            fase: None,
            is_simulation: false,
        });
    }
    Ok(events)
}

#[derive(Deserialize)]
struct RawGeoJsonCollection {
    features: Vec<RawGeoJsonFeature>,
}

#[derive(Deserialize)]
struct RawGeoJsonFeature {
    geometry: Option<RawGeoJsonGeometry>,
    properties: Value,
}

#[derive(Deserialize)]
struct RawGeoJsonGeometry {
    coordinates: Vec<Value>,
}

// --- Parsers ---

fn parse_value_f64(val: &Value) -> Option<f64> {
    match val {
        Value::Number(n) => n.as_f64(),
        Value::String(s) => parse_leading_f64(s),
        _ => None,
    }
}

fn parse_leading_f64(raw: &str) -> Option<f64> {
    let cleaned: String = raw
        .trim()
        .chars()
        .take_while(|c| c.is_ascii_digit() || *c == '.' || *c == '-')
        .collect();
    cleaned.parse::<f64>().ok()
}

fn parse_bmkg_sent_to_utc_ms(sent: &str) -> Option<(String, i64)> {
    let normalized = sent
        .trim()
        .replace("WIB", "+07:00")
        .replace("WITA", "+08:00")
        .replace("WIT", "+09:00");
    DateTime::parse_from_rfc3339(&normalized)
        .ok()
        .map(|dt| {
            let utc = dt.with_timezone(&Utc);
            (utc.to_rfc3339(), utc.timestamp_millis())
        })
}

fn parse_utc_datetime_ms(raw: &str) -> Option<(String, i64)> {
    let trimmed = raw.trim();
    let naive = NaiveDateTime::parse_from_str(trimmed, "%Y-%m-%d %H:%M:%S%.f")
        .or_else(|_| NaiveDateTime::parse_from_str(trimmed, "%Y-%m-%d %H:%M:%S"))
        .ok()?;
    let dt = Utc.from_utc_datetime(&naive);
    Some((dt.to_rfc3339(), dt.timestamp_millis()))
}

fn parse_catalog_datetime_ms(date: &str, ot_utc: &str) -> Option<(String, i64)> {
    let combined = format!("{} {}", date.trim(), ot_utc.trim());
    let naive = NaiveDateTime::parse_from_str(&combined, "%d-%m-%Y %H:%M:%S").ok()?;
    let dt = Utc.from_utc_datetime(&naive);
    Some((dt.to_rfc3339(), dt.timestamp_millis()))
}

pub fn parse_datagempa_json(raw: &str) -> Result<EarthquakeEvent, String> {
    let parsed: RawDataGempa =
        serde_json::from_str(raw).map_err(|e| format!("Parse error (datagempa): {e}"))?;
    let info = parsed.info;

    let (lon, lat) = if let Some(pt) = info.point {
        let mut parts = pt.coordinates.split(',');
        let lon = parts
            .next()
            .and_then(|s| s.trim().parse::<f64>().ok())
            .ok_or("Missing longitude in point.coordinates")?;
        let lat = parts
            .next()
            .and_then(|s| s.trim().parse::<f64>().ok())
            .ok_or("Missing latitude in point.coordinates")?;
        (lon, lat)
    } else {
        let lat = info
            .latitude
            .as_deref()
            .and_then(parse_leading_f64)
            .ok_or("Missing latitude")?;
        let lon = info
            .longitude
            .as_deref()
            .and_then(parse_leading_f64)
            .ok_or("Missing longitude")?;
        (lon, lat)
    };

    let magnitude = info
        .magnitude
        .as_ref()
        .and_then(parse_value_f64)
        .unwrap_or(0.0);
    let depth_km = info
        .depth
        .as_deref()
        .and_then(parse_leading_f64)
        .unwrap_or(10.0);

    let (origin_time_utc, origin_time_ms) = parsed
        .sent
        .as_deref()
        .and_then(parse_bmkg_sent_to_utc_ms)
        .unwrap_or_else(|| (Utc::now().to_rfc3339(), Utc::now().timestamp_millis()));

    let id = info
        .eventid
        .or(parsed.identifier)
        .unwrap_or_else(|| format!("bmkg-{}", origin_time_ms));

    let shakemap_url = info.shakemap.and_then(|s| {
        let trimmed = s.trim();
        if trimmed.is_empty() {
            None
        } else if trimmed.starts_with("http") {
            Some(trimmed.to_string())
        } else {
            Some(format!("https://static.bmkg.go.id/{}", trimmed))
        }
    });

    let tsunami = info
        .potential
        .as_deref()
        .map(|p| p.to_lowercase().contains("berpotensi tsunami"))
        .unwrap_or(false);

    Ok(EarthquakeEvent {
        id,
        source: "BMKG-FELT".to_string(),
        title: info
            .subject
            .or(info.event)
            .unwrap_or_else(|| "Info Gempa BMKG".to_string()),
        place: info.area.unwrap_or_else(|| "Indonesia".to_string()),
        magnitude,
        depth_km,
        latitude: lat,
        longitude: lon,
        origin_time_utc,
        origin_time_ms,
        felt: info.felt,
        potential: info.potential,
        instruction: info.instruction,
        shakemap_url,
        tsunami,
        fase: None,
        is_simulation: false,
    })
}

pub fn parse_3mgempa_ql_json(raw: &str, limit: usize) -> Result<Vec<EarthquakeEvent>, String> {
    let collection: RawGeoJsonCollection =
        serde_json::from_str(raw).map_err(|e| format!("Parse error (3mgempaQL): {e}"))?;

    let mut events = Vec::new();
    for feat in collection.features.into_iter().take(limit) {
        let coords = match feat.geometry {
            Some(g) if g.coordinates.len() >= 2 => g.coordinates,
            _ => continue,
        };
        let lon = match parse_value_f64(&coords[0]) {
            Some(v) => v,
            None => continue,
        };
        let lat = match parse_value_f64(&coords[1]) {
            Some(v) => v,
            None => continue,
        };

        let props = &feat.properties;
        let magnitude = parse_value_f64(&props["mag"]).unwrap_or(0.0);
        let depth_km = parse_value_f64(&props["depth"]).unwrap_or(10.0);
        let place = props["place"]
            .as_str()
            .unwrap_or("Indonesia Region")
            .to_string();
        let id = props["id"]
            .as_str()
            .map(|s| s.to_string())
            .unwrap_or_else(|| format!("ql-{:.3}-{:.3}", lat, lon));
        let fase = props["fase"].as_str().map(|s| s.to_string());
        let (origin_time_utc, origin_time_ms) = props["time"]
            .as_str()
            .and_then(parse_utc_datetime_ms)
            .unwrap_or_else(|| (Utc::now().to_rfc3339(), 0));

        events.push(EarthquakeEvent {
            id,
            source: "BMKG-QL".to_string(),
            title: format!("M{:.1} — {}", magnitude, place),
            place,
            magnitude: (magnitude * 10.0).round() / 10.0,
            depth_km: (depth_km * 10.0).round() / 10.0,
            latitude: lat,
            longitude: lon,
            origin_time_utc,
            origin_time_ms,
            felt: None,
            potential: None,
            instruction: None,
            shakemap_url: None,
            tsunami: false,
            fase,
            is_simulation: false,
        });
    }

    Ok(events)
}

pub fn parse_katalog_gempa_json(raw: &str, limit: usize) -> Result<Vec<EarthquakeEvent>, String> {
    let collection: RawGeoJsonCollection =
        serde_json::from_str(raw).map_err(|e| format!("Parse error (katalog): {e}"))?;

    let mut events = Vec::new();
    for feat in collection.features.into_iter().take(limit) {
        let coords = match feat.geometry {
            Some(g) if g.coordinates.len() >= 2 => g.coordinates,
            _ => continue,
        };
        let lon = match parse_value_f64(&coords[0]) {
            Some(v) => v,
            None => continue,
        };
        let lat = match parse_value_f64(&coords[1]) {
            Some(v) => v,
            None => continue,
        };

        let props = &feat.properties;
        let magnitude = parse_value_f64(&props["mag"]).unwrap_or(0.0);
        let depth_km = parse_value_f64(&props["depth"]).unwrap_or(10.0);
        let lokasi = props["lokasi"].as_str().unwrap_or("Indonesia");
        let pusat = props["pusat_gempa"].as_str().unwrap_or("-");
        let place = if pusat == "-" {
            lokasi.to_string()
        } else {
            format!("{} ({})", lokasi, pusat)
        };
        let id = props["id_event"]
            .as_str()
            .unwrap_or("katalog")
            .to_string();
        let tsunami = props["tsunami"]
            .as_str()
            .map(|s| s.eq_ignore_ascii_case("ya"))
            .unwrap_or(false);
        let felt = props["dirasakan"].as_str().map(|s| s.to_string());
        let date = props["date"].as_str().unwrap_or("");
        let ot_utc = props["ot_utc"].as_str().unwrap_or("00:00:00");
        let (origin_time_utc, origin_time_ms) =
            parse_catalog_datetime_ms(date, ot_utc).unwrap_or_else(|| (date.to_string(), 0));

        events.push(EarthquakeEvent {
            id,
            source: "BMKG-KATALOG".to_string(),
            title: format!("M{:.1} — {}", magnitude, lokasi),
            place,
            magnitude,
            depth_km,
            latitude: lat,
            longitude: lon,
            origin_time_utc,
            origin_time_ms,
            felt,
            potential: if tsunami {
                Some("Berpotensi Tsunami".to_string())
            } else {
                None
            },
            instruction: None,
            shakemap_url: None,
            tsunami,
            fase: None,
            is_simulation: false,
        });
    }

    Ok(events)
}

fn extract_tag(block: &str, tag: &str) -> Option<String> {
    let open = format!("<{}>", tag);
    let close = format!("</{}>", tag);
    let start = block.find(&open)? + open.len();
    let end = block[start..].find(&close)? + start;
    Some(block[start..end].trim().to_string())
}

fn extract_blocks<'a>(xml: &'a str, tag: &str) -> Vec<&'a str> {
    let open = format!("<{}>", tag);
    let close = format!("</{}>", tag);
    let mut result = Vec::new();
    let mut cursor = 0;
    while let Some(rel_start) = xml[cursor..].find(&open) {
        let start = cursor + rel_start + open.len();
        if let Some(rel_end) = xml[start..].find(&close) {
            let end = start + rel_end;
            result.push(&xml[start..end]);
            cursor = end + close.len();
        } else {
            break;
        }
    }
    result
}

pub fn parse_last30_tsunami_xml(xml: &str) -> Vec<TsunamiAlert> {
    let mut alerts = Vec::new();
    for info in extract_blocks(xml, "info") {
        let event_id = extract_tag(info, "eventid").unwrap_or_default();
        let subject = extract_tag(info, "subject").unwrap_or_else(|| "Warning Tsunami".to_string());
        let headline = extract_tag(info, "headline").unwrap_or_default();
        let description = extract_tag(info, "description").unwrap_or_default();
        let magnitude = extract_tag(info, "magnitude")
            .and_then(|s| parse_leading_f64(&s))
            .unwrap_or(0.0);
        let depth_km = extract_tag(info, "depth")
            .and_then(|s| parse_leading_f64(&s))
            .unwrap_or(10.0);

        let (longitude, latitude) = extract_tag(info, "coordinates")
            .and_then(|c| {
                let mut parts = c.split(',');
                let lon = parts.next()?.trim().parse::<f64>().ok()?;
                let lat = parts.next()?.trim().parse::<f64>().ok()?;
                Some((lon, lat))
            })
            .unwrap_or((117.5, -2.5));

        let area = extract_tag(info, "area").unwrap_or_else(|| "Indonesia".to_string());
        let date = extract_tag(info, "date").unwrap_or_default();
        let time = extract_tag(info, "time").unwrap_or_default();
        let origin_time = format!("{} {}", date, time).trim().to_string();
        let timesent = extract_tag(info, "timesent").unwrap_or_default();
        let is_ended = subject.contains("PD-4")
            || headline.to_lowercase().contains("telah berakhir");

        let zones = extract_blocks(info, "wzarea")
            .into_iter()
            .filter_map(|wz| {
                let province = extract_tag(wz, "province")?;
                let district = extract_tag(wz, "district")?;
                let level = extract_tag(wz, "level")?.to_uppercase();
                let eta_date = extract_tag(wz, "date").unwrap_or_default();
                let eta_time = extract_tag(wz, "time").unwrap_or_default();
                Some(TsunamiWarningZone {
                    province,
                    district,
                    level,
                    eta_date,
                    eta_time,
                })
            })
            .collect();

        let observations = extract_blocks(info, "obsarea")
            .into_iter()
            .filter_map(|obs| {
                let location = extract_tag(obs, "location")?;
                let raw_lat = extract_tag(obs, "loclatitude")?.parse::<f64>().ok()?;
                let raw_lon = extract_tag(obs, "loclongitude")?.parse::<f64>().ok()?;
                // Some BMKG XML PD-3.2 entries swap loclatitude and loclongitude
                let (lat, lon) = if raw_lat > 60.0 && raw_lon.abs() <= 60.0 {
                    (raw_lon, raw_lat)
                } else {
                    (raw_lat, raw_lon)
                };
                let height_m = extract_tag(obs, "height")?.parse::<f64>().ok()?;
                let date = extract_tag(obs, "date").unwrap_or_default();
                let time = extract_tag(obs, "time").unwrap_or_default();
                Some(TsunamiObservation {
                    location,
                    latitude: lat,
                    longitude: lon,
                    height_m,
                    date,
                    time,
                })
            })
            .collect();

        let to_static_url = |tag: &str| {
            extract_tag(info, tag).and_then(|f| {
                if f.is_empty() {
                    None
                } else if f.starts_with("http") {
                    Some(f)
                } else {
                    Some(format!("https://static.bmkg.go.id/{}", f))
                }
            })
        };

        alerts.push(TsunamiAlert {
            event_id,
            subject,
            headline,
            description,
            magnitude,
            depth_km,
            latitude,
            longitude,
            area,
            origin_time,
            timesent,
            is_ended,
            zones,
            observations,
            wzmap_url: to_static_url("wzmap"),
            ttmap_url: to_static_url("ttmap"),
            sshmap_url: to_static_url("sshmap"),
            is_simulation: false,
        });
    }
    alerts
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_parse_datagempa() {
        let sample = r#"{"identifier":"Indonesia-InaTEWS-felt-Eq-20261130115930","sent":"2026-11-30T11:59:30WIB","info":{"event":"Gempabumi","point":{"coordinates":"116.06,-8.56"},"magnitude":"3.2","depth":"11 Km","area":"Pusat gempa berada di darat 16 km barat laut Lombok Barat","eventid":"20261130115930","potential":"Gempa ini dirasakan","subject":"Warning Gempa dirasakan","instruction":"Hati-hati","shakemap":"20261130115930.mmi.jpg","felt":"III Kota Mataram"}}"#;
        let eq = parse_datagempa_json(sample).unwrap();
        assert_eq!(eq.id, "20261130115930");
        assert!((eq.magnitude - 3.2).abs() < 0.01);
        assert!((eq.depth_km - 11.0).abs() < 0.01);
        assert!((eq.longitude - 116.06).abs() < 0.01);
        assert!((eq.latitude - (-8.56)).abs() < 0.01);
    }

    #[test]
    fn test_parse_3mgempa_ql() {
        let sample = r#"{"type":"FeatureCollection","features":[{"geometry":{"type":"Point","coordinates":["124.078667","0.052326",1]},"type":"Feature","properties":{"status":"M","depth":"101.46","place":"Minahassa Peninsula, Sulawesi","mag":"4.90","time":"2026-11-29 15:18:59.25306","id":"bmg2026xjti","fase":"69"}}]}"#;
        let list = parse_3mgempa_ql_json(sample, 10).unwrap();
        assert_eq!(list.len(), 1);
        assert_eq!(list[0].id, "bmg2026xjti");
        assert!((list[0].magnitude - 4.9).abs() < 0.01);
    }
}
