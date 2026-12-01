mod bmkg;
mod models;
mod seismic;

use bmkg::{BmkgCdnSource, EarthquakeDataSource};
use models::{EarthquakeEvent, EewsSnapshot, SeismicEstimate, UserLocation};
use std::sync::Arc;
use std::time::{SystemTime, UNIX_EPOCH};
use tauri::menu::{Menu, MenuItem};
use tauri::tray::{MouseButton, TrayIconBuilder, TrayIconEvent};
use tauri::{AppHandle, Emitter, Manager, State, WindowEvent};
use tokio::sync::RwLock;

struct AppState {
    snapshot: Arc<RwLock<EewsSnapshot>>,
    source: Arc<BmkgCdnSource>,
    last_alert_id: Arc<RwLock<Option<String>>>,
}

fn now_ms() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0)
}

async fn poll_once(state: &AppState, fetch_catalog: bool) -> (EewsSnapshot, Option<EarthquakeEvent>) {
    let (felt_res, felt_list_res, recent_res, tsunami_res) = tokio::join!(
        state.source.fetch_latest_felt(),
        state.source.fetch_felt_list(),
        state.source.fetch_recent_events(150),
        state.source.fetch_tsunami_events()
    );

    let catalog_res = if fetch_catalog {
        Some(state.source.fetch_historical_events(50).await)
    } else {
        None
    };

    let mut new_alert: Option<EarthquakeEvent> = None;
    let mut guard = state.snapshot.write().await;

    let mut errors = Vec::new();
    let mut newest_felt: Option<EarthquakeEvent> = None;

    match felt_res {
        Ok(Some(felt)) => newest_felt = Some(felt),
        Ok(None) => {}
        Err(e) => errors.push(e),
    }

    match felt_list_res {
        Ok(list) => {
            if let Some(first) = list.first() {
                if newest_felt
                    .as_ref()
                    .map(|f| first.origin_time_ms > f.origin_time_ms)
                    .unwrap_or(true)
                {
                    newest_felt = Some(first.clone());
                }
            }
            guard.felt_events = list;
        }
        Err(e) => errors.push(e),
    }

    if let Some(felt) = newest_felt {
        let mut last_id = state.last_alert_id.write().await;
        if last_id.as_deref() != Some(&felt.id) {
            let is_initial = last_id.is_none();
            *last_id = Some(felt.id.clone());
            if !is_initial {
                new_alert = Some(felt.clone());
            }
        }
        guard.latest_felt = Some(felt);
    }

    match recent_res {
        Ok(recent) => guard.recent_events = recent,
        Err(e) => errors.push(e),
    }

    match tsunami_res {
        Ok(tsunamis) => {
            guard.active_tsunami = tsunamis.first().filter(|t| !t.is_ended).cloned();
            guard.tsunami_events = tsunamis;
        }
        Err(e) => errors.push(e),
    }

    if let Some(Ok(catalog)) = catalog_res {
        guard.historical_events = catalog;
    }

    guard.last_updated_ms = now_ms();
    if errors.is_empty() {
        guard.source_status = "ONLINE".to_string();
        guard.last_error = None;
    } else {
        guard.source_status = if guard.latest_felt.is_some() || !guard.recent_events.is_empty() {
            "DEGRADED".to_string()
        } else {
            "OFFLINE".to_string()
        };
        guard.last_error = Some(errors.join(" | "));
    }

    (guard.clone(), new_alert)
}

#[tauri::command]
async fn get_snapshot(state: State<'_, AppState>) -> Result<EewsSnapshot, String> {
    Ok(state.snapshot.read().await.clone())
}

#[tauri::command]
async fn refresh_now(app: AppHandle, state: State<'_, AppState>) -> Result<EewsSnapshot, String> {
    let (snap, alert) = poll_once(&state, false).await;
    let _ = app.emit("eews:update", &snap);
    if let Some(eq) = alert {
        let _ = app.emit("eews:alert", &eq);
    }
    Ok(snap)
}

#[tauri::command]
fn calculate_seismic(event: EarthquakeEvent, user_location: UserLocation) -> SeismicEstimate {
    seismic::calculate_estimate(&event, &user_location)
}

#[tauri::command]
async fn get_device_location() -> Result<UserLocation, String> {
    let client = reqwest::Client::builder()
        .timeout(std::time::Duration::from_secs(6))
        .user_agent("InaQuake-EEWS/0.1")
        .build()
        .map_err(|e| e.to_string())?;

    let resp: serde_json::Value = client
        .get("https://ipwho.is/")
        .send()
        .await
        .map_err(|e| format!("Geo IP error: {e}"))?
        .json()
        .await
        .map_err(|e| format!("Geo IP parse error: {e}"))?;

    let success = resp["success"].as_bool().unwrap_or(false);
    let lat = resp["latitude"].as_f64();
    let lon = resp["longitude"].as_f64();
    if !success || lat.is_none() || lon.is_none() {
        return Err("Failed to resolve IP location".to_string());
    }

    let city = resp["city"]
        .as_str()
        .or_else(|| resp["region"].as_str())
        .unwrap_or("Lokasi Perangkat")
        .to_string();

    Ok(UserLocation {
        name: city,
        latitude: lat.unwrap(),
        longitude: lon.unwrap(),
    })
}

#[tauri::command]
async fn trigger_simulation(
    app: AppHandle,
    latitude: f64,
    longitude: f64,
    magnitude: f64,
    depth_km: f64,
    place: String,
) -> Result<EarthquakeEvent, String> {
    let ts = now_ms();
    let sim = EarthquakeEvent {
        id: format!("SIM-{}", ts),
        source: "SIMULATOR".to_string(),
        title: format!("[SIMULASI] Gempa M{:.1} — {}", magnitude, place),
        place,
        magnitude,
        depth_km,
        latitude,
        longitude,
        origin_time_utc: chrono::Utc::now().to_rfc3339(),
        origin_time_ms: ts,
        felt: Some("Simulasi Peringatan Dini EEWS".to_string()),
        potential: Some(if magnitude >= 7.0 && depth_km <= 70.0 {
            "Simulasi: Berpotensi Tsunami".to_string()
        } else {
            "Simulasi: Guncangan Kuat".to_string()
        }),
        instruction: Some("Ini adalah mode simulasi EEWS. Berlindung di bawah meja yang kokoh.".to_string()),
        shakemap_url: None,
        tsunami: magnitude >= 7.0 && depth_km <= 70.0,
        fase: Some("SIM".to_string()),
        is_simulation: true,
    };

    let _ = app.emit("eews:alert", &sim);
    Ok(sim)
}

#[tauri::command]
fn focus_window(app: AppHandle) {
    if let Some(win) = app.get_webview_window("main") {
        let _ = win.unminimize();
        let _ = win.show();
        let _ = win.set_focus();
    }
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    let snapshot = Arc::new(RwLock::new(EewsSnapshot {
        source_status: "CONNECTING".to_string(),
        ..Default::default()
    }));
    let source = Arc::new(BmkgCdnSource::new());
    let last_alert_id = Arc::new(RwLock::new(None));

    let app_state = AppState {
        snapshot: snapshot.clone(),
        source: source.clone(),
        last_alert_id: last_alert_id.clone(),
    };

    tauri::Builder::default()
        .manage(app_state)
        .on_window_event(|window, event| {
            if let WindowEvent::CloseRequested { api, .. } = event {
                api.prevent_close();
                let _ = window.hide();
            }
        })
        .invoke_handler(tauri::generate_handler![
            get_snapshot,
            refresh_now,
            calculate_seismic,
            get_device_location,
            trigger_simulation,
            focus_window
        ])
        .setup(move |app| {
            if cfg!(debug_assertions) {
                app.handle().plugin(
                    tauri_plugin_log::Builder::default()
                        .level(log::LevelFilter::Info)
                        .build(),
                )?;
            }

            // System tray setup for background monitoring
            let show_item = MenuItem::with_id(app, "show", "Buka InaQuake EEWS", true, None::<&str>)?;
            let quit_item = MenuItem::with_id(app, "quit", "Keluar", true, None::<&str>)?;
            let menu = Menu::with_items(app, &[&show_item, &quit_item])?;

            let mut tray_builder = TrayIconBuilder::new()
                .menu(&menu)
                .tooltip("InaQuake EEWS — Monitoring BMKG")
                .on_menu_event(|app, event| match event.id.as_ref() {
                    "show" => focus_window(app.clone()),
                    "quit" => app.exit(0),
                    _ => {}
                })
                .on_tray_icon_event(|tray, event| {
                    if let TrayIconEvent::Click {
                        button: MouseButton::Left,
                        ..
                    } = event
                    {
                        focus_window(tray.app_handle().clone());
                    }
                });

            if let Some(icon) = app.default_window_icon() {
                tray_builder = tray_builder.icon(icon.clone());
            }
            let _ = tray_builder.build(app);

            // Background BMKG polling loop (every 15 seconds)
            let handle = app.handle().clone();
            tauri::async_runtime::spawn(async move {
                let state = handle.state::<AppState>();
                let (snap, _) = poll_once(&state, true).await;
                let _ = handle.emit("eews:update", &snap);

                let mut interval = tokio::time::interval(std::time::Duration::from_secs(15));
                interval.tick().await; // skip immediate first tick
                loop {
                    interval.tick().await;
                    let state = handle.state::<AppState>();
                    let (snap, alert) = poll_once(&state, false).await;
                    let _ = handle.emit("eews:update", &snap);
                    if let Some(eq) = alert {
                        let _ = handle.emit("eews:alert", &eq);
                        if eq.magnitude >= 5.0 {
                            focus_window(handle.clone());
                        }
                    }
                }
            });

            Ok(())
        })
        .run(tauri::generate_context!())
        .expect("error while building tauri application");
}
