import type { EarthquakeEvent, SeismicEstimate, UserLocation } from '../types';

export const P_WAVE_SPEED_KMS = 6.0;
export const S_WAVE_SPEED_KMS = 3.5;

export interface GeoPolygonFeature {
  type: 'Feature';
  properties: Record<string, unknown>;
  geometry: {
    type: 'Polygon';
    coordinates: [number, number][][];
  };
}

export function createGeoCircle(
  lon: number,
  lat: number,
  radiusKm: number,
  points = 72
): GeoPolygonFeature {
  const coords: [number, number][] = [];
  const earthRadiusKm = 6371;
  const latRad = (lat * Math.PI) / 180;
  const lonRad = (lon * Math.PI) / 180;
  const angularDist = Math.max(0.0001, radiusKm / earthRadiusKm);

  for (let i = 0; i <= points; i++) {
    const bearing = (i * 2 * Math.PI) / points;
    const sinLat =
      Math.sin(latRad) * Math.cos(angularDist) +
      Math.cos(latRad) * Math.sin(angularDist) * Math.cos(bearing);
    const destLat = Math.asin(Math.max(-1, Math.min(1, sinLat)));
    const destLon =
      lonRad +
      Math.atan2(
        Math.sin(bearing) * Math.sin(angularDist) * Math.cos(latRad),
        Math.cos(angularDist) - Math.sin(latRad) * Math.sin(destLat)
      );
    coords.push([(destLon * 180) / Math.PI, (destLat * 180) / Math.PI]);
  }

  return {
    type: 'Feature',
    properties: {},
    geometry: {
      type: 'Polygon',
      coordinates: [coords],
    },
  };
}

export function getMagnitudeColor(mag: number): string {
  if (mag >= 7.0) return '#ef4444';
  if (mag >= 6.0) return '#f97316';
  if (mag >= 5.0) return '#eab308';
  if (mag >= 4.0) return '#22d3ee';
  return '#38bdf8';
}

export function getAlertBadgeColor(level: SeismicEstimate['alertLevel']): string {
  switch (level) {
    case 'CRITICAL':
      return 'bg-red-600 text-white border-red-400';
    case 'WARNING':
      return 'bg-orange-500 text-white border-orange-300';
    case 'ADVISORY':
      return 'bg-amber-500 text-slate-950 border-amber-300';
    default:
      return 'bg-emerald-600/20 text-emerald-300 border-emerald-500/40';
  }
}

export function formatTimeWib(utcIso: string, ms?: number): string {
  const date = ms && ms > 0 ? new Date(ms) : new Date(utcIso);
  if (Number.isNaN(date.getTime())) return utcIso;
  return date.toLocaleString('id-ID', {
    timeZone: 'Asia/Jakarta',
    day: '2-digit',
    month: 'short',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
  }) + ' WIB';
}

/**
 * Fallback client-side seismic estimate for web-preview mode when Tauri IPC isn't present.
 */
export function calculateEstimateFallback(
  event: EarthquakeEvent,
  user: UserLocation
): SeismicEstimate {
  const toRad = (d: number) => (d * Math.PI) / 180;
  const dLat = toRad(user.latitude - event.latitude);
  const dLon = toRad(user.longitude - event.longitude);
  const a =
    Math.sin(dLat / 2) ** 2 +
    Math.cos(toRad(event.latitude)) *
      Math.cos(toRad(user.latitude)) *
      Math.sin(dLon / 2) ** 2;
  const epiKm = 6371 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
  const hypoKm = Math.sqrt(epiKm ** 2 + Math.max(1, event.depthKm) ** 2);
  const pSec = hypoKm / P_WAVE_SPEED_KMS;
  const sSec = hypoKm / S_WAVE_SPEED_KMS;
  const safeDepth = Math.max(8, event.depthKm);
  const rEff = Math.sqrt(epiKm ** 2 + safeDepth ** 2 + 100);
  const depthPenalty = 0.006 * Math.max(0, event.depthKm - 35);
  const rawMmi = Math.max(
    1,
    Math.min(12, 1.45 * event.magnitude - 3.15 * Math.log10(rEff) - 0.0035 * rEff + 2.25 - depthPenalty)
  );
  const rounded = Math.round(rawMmi * 10) / 10;
  const intMmi = Math.round(rawMmi);

  const map: Record<number, [string, string, SeismicEstimate['alertLevel']]> = {
    1: ['I', 'Tidak Dirasakan', 'NORMAL'],
    2: ['II', 'Sangat Lemah', 'NORMAL'],
    3: ['III', 'Lemah (Terasa di dalam rumah)', 'ADVISORY'],
    4: ['IV', 'Ringan (Jendela/pintu bergetar)', 'ADVISORY'],
    5: ['V', 'Sedang (Benda ringan terjatuh)', 'WARNING'],
    6: ['VI', 'Kuat (Terasa semua orang, panik)', 'WARNING'],
    7: ['VII', 'Sangat Kuat (Kerusakan ringan-sedang)', 'CRITICAL'],
    8: ['VIII', 'Parah (Kerusakan bangunan)', 'CRITICAL'],
  };
  const [mmiRoman, mmiLabel, alertLevel] =
    intMmi >= 9 ? ['IX+', 'Ekstrem (Kerusakan berat)', 'CRITICAL' as const] : map[Math.max(1, intMmi)] ?? ['I', 'Tidak Dirasakan', 'NORMAL' as const];

  return {
    distanceEpicenterKm: Math.round(epiKm * 10) / 10,
    distanceHypocenterKm: Math.round(hypoKm * 10) / 10,
    pWaveArrivalSec: Math.round(pSec * 10) / 10,
    sWaveArrivalSec: Math.round(sSec * 10) / 10,
    estimatedMmi: rounded,
    mmiRoman,
    mmiLabel,
    alertLevel,
  };
}
