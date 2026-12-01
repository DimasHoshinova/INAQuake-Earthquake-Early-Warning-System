import type { TsunamiWarningZone } from '../types';
import rawSegments from './indonesiaCoastlines.json';

interface CompactCoastalSegment {
  id: string;
  p: string;
  lon: number;
  lat: number;
  c: [number, number][];
}

const COASTAL_SEGMENTS = rawSegments as CompactCoastalSegment[];

const LEVEL_RANK: Record<string, number> = {
  WASPADA: 1,
  SIAGA: 2,
  AWAS: 3,
};

export function getTsunamiLevelColor(level: string): string {
  switch (level.toUpperCase()) {
    case 'AWAS':
      return '#c026d3'; // Purple (>3m)
    case 'SIAGA':
      return '#ef4444'; // Red (1-3m)
    case 'WASPADA':
      return '#eab308'; // Yellow (0-1m)
    default:
      return '#94a3b8';
  }
}

function approxKm(lat1: number, lon1: number, lat2: number, lon2: number): number {
  const dLat = (lat2 - lat1) * 111.0;
  const dLon = (lon2 - lon1) * 111.0 * Math.cos(((lat1 + lat2) * 0.5 * Math.PI) / 180);
  return Math.sqrt(dLat * dLat + dLon * dLon);
}

/**
 * Filters and colors real 1:10m Indonesian coastal segments matching BMKG `<wzarea>` zones.
 */
export function buildTsunamiCoastalGeoJson(
  zones: TsunamiWarningZone[],
  epiLat?: number,
  epiLon?: number
) {
  const features: {
    type: 'Feature';
    geometry: { type: 'LineString'; coordinates: [number, number][] };
    properties: { id: string; level: string; color: string; label: string };
  }[] = [];

  if (zones.length === 0) {
    return { type: 'FeatureCollection' as const, features };
  }

  // Group highest warning level per province
  const provMaxRank = new Map<string, { rank: number; level: string; districts: string[] }>();
  for (const wz of zones) {
    const prov = wz.province.toUpperCase();
    const level = wz.level.toUpperCase();
    const rank = LEVEL_RANK[level] ?? 0;
    if (rank === 0) continue;

    const existing = provMaxRank.get(prov);
    if (!existing) {
      provMaxRank.set(prov, { rank, level, districts: [wz.district.toUpperCase()] });
    } else {
      existing.districts.push(wz.district.toUpperCase());
      if (rank > existing.rank) {
        existing.rank = rank;
        existing.level = level;
      }
    }
  }

  const isLocalQuake =
    epiLat !== undefined &&
    epiLon !== undefined &&
    epiLat >= -15 &&
    epiLat <= 10 &&
    epiLon >= 90 &&
    epiLon <= 145;

  for (const seg of COASTAL_SEGMENTS) {
    const match = provMaxRank.get(seg.p);
    if (!match) continue;

    // For local Indonesian tsunamis, limit highlight to coastal segments within 750 km of epicenter
    // so only the exposed coastline lights up instead of the opposite side of large islands
    if (isLocalQuake && approxKm(epiLat!, epiLon!, seg.lat, seg.lon) > 750) {
      continue;
    }

    // Refine North/South side of Java/NTB/NTT when districts explicitly specify UTARA / SELATAN
    if (seg.p === 'NTT' || seg.p === 'NTB') {
      const northOnly = match.districts.every((d) => d.includes('UTARA') || d.includes('PULAU'));
      if (northOnly && seg.lat < -8.65) continue;
    }
    if (seg.p === 'JABAR' || seg.p === 'JATENG' || seg.p === 'JATIM') {
      // Southern Java tsunami zones sit below -7.0 lat
      if (seg.lat > -6.9) continue;
    }

    features.push({
      type: 'Feature',
      geometry: {
        type: 'LineString',
        coordinates: seg.c,
      },
      properties: {
        id: seg.id,
        level: match.level,
        color: getTsunamiLevelColor(match.level),
        label: `${seg.p} (${match.level})`,
      },
    });
  }

  return { type: 'FeatureCollection' as const, features };
}
