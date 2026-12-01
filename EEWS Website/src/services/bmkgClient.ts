import type {
  EarthquakeEvent,
  EewsSnapshot,
  TsunamiAlert,
  TsunamiObservation,
  TsunamiWarningZone,
} from '../types';

const BMKG_FELT_URL = 'https://cdn.bmkg.go.id/datagempa.json';
const BMKG_FELT_LIST_URL = 'https://data.bmkg.go.id/DataMKG/TEWS/gempadirasakan.json';
const BMKG_RECENT_QL_URL = 'https://cdn.bmkg.go.id/3mgempaQL.json';
const BMKG_CATALOG_URL = 'https://cdn.bmkg.go.id/katalog_gempa.json';
const BMKG_TSUNAMI_XML_URL = 'https://cdn.bmkg.go.id/last30tsunamievent.xml';

function cacheBust(url: string): string {
  return `${url}?t=${Date.now()}`;
}

function parseLeadingFloat(raw: string | number | null | undefined, fallback = 0): number {
  if (typeof raw === 'number') return Number.isFinite(raw) ? raw : fallback;
  if (typeof raw !== 'string') return fallback;
  const match = raw.trim().match(/^-?\d+(\.\d+)?/);
  return match ? parseFloat(match[0]) : fallback;
}

function parseBmkgSentMs(sent?: string): { utc: string; ms: number } {
  if (!sent) return { utc: new Date().toISOString(), ms: Date.now() };
  const normalized = sent
    .trim()
    .replace('WIB', '+07:00')
    .replace('WITA', '+08:00')
    .replace('WIT', '+09:00');
  const d = new Date(normalized);
  if (Number.isNaN(d.getTime())) {
    return { utc: new Date().toISOString(), ms: Date.now() };
  }
  return { utc: d.toISOString(), ms: d.getTime() };
}

function parseUtcSpaceMs(raw?: string): { utc: string; ms: number } {
  if (!raw) return { utc: new Date().toISOString(), ms: 0 };
  const iso = raw.trim().replace(' ', 'T') + 'Z';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return { utc: raw, ms: 0 };
  return { utc: d.toISOString(), ms: d.getTime() };
}

function parseCatalogDateMs(date?: string, otUtc?: string): { utc: string; ms: number } {
  if (!date) return { utc: '', ms: 0 };
  const parts = date.trim().split('-');
  if (parts.length !== 3) return { utc: date, ms: 0 };
  const [dd, mm, yyyy] = parts;
  const iso = `${yyyy}-${mm}-${dd}T${(otUtc || '00:00:00').trim()}Z`;
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return { utc: date, ms: 0 };
  return { utc: d.toISOString(), ms: d.getTime() };
}

async function fetchLatestFelt(): Promise<EarthquakeEvent | null> {
  const res = await fetch(cacheBust(BMKG_FELT_URL));
  if (!res.ok) throw new Error(`HTTP ${res.status} datagempa`);
  const data = (await res.json()) as {
    identifier?: string;
    sent?: string;
    info?: {
      event?: string;
      point?: { coordinates?: string };
      latitude?: string;
      longitude?: string;
      magnitude?: string | number;
      depth?: string;
      area?: string;
      eventid?: string;
      potential?: string;
      subject?: string;
      instruction?: string;
      shakemap?: string;
      felt?: string;
    };
  };
  const info = data.info;
  if (!info) return null;

  let lon = 117.5;
  let lat = -2.5;
  if (info.point?.coordinates) {
    const [rawLon, rawLat] = info.point.coordinates.split(',');
    lon = parseFloat(rawLon);
    lat = parseFloat(rawLat);
  } else {
    lat = parseLeadingFloat(info.latitude, -2.5);
    lon = parseLeadingFloat(info.longitude, 117.5);
  }

  const { utc, ms } = parseBmkgSentMs(data.sent);
  const potential = info.potential ?? null;
  const shakemap = info.shakemap?.trim();

  return {
    id: info.eventid || data.identifier || `bmkg-${ms}`,
    source: 'BMKG-FELT',
    title: info.subject || info.event || 'Info Gempa BMKG',
    place: info.area || 'Indonesia',
    magnitude: parseLeadingFloat(info.magnitude, 0),
    depthKm: parseLeadingFloat(info.depth, 10),
    latitude: lat,
    longitude: lon,
    originTimeUtc: utc,
    originTimeMs: ms,
    felt: info.felt ?? null,
    potential,
    instruction: info.instruction ?? null,
    shakemapUrl: shakemap
      ? shakemap.startsWith('http')
        ? shakemap
        : `https://static.bmkg.go.id/${shakemap}`
      : null,
    tsunami: potential ? potential.toLowerCase().includes('berpotensi tsunami') : false,
    fase: null,
    isSimulation: false,
  };
}

async function fetchFeltList(): Promise<EarthquakeEvent[]> {
  const res = await fetch(cacheBust(BMKG_FELT_LIST_URL));
  if (!res.ok) throw new Error(`HTTP ${res.status} gempadirasakan`);
  const data = (await res.json()) as {
    Infogempa?: {
      gempa?: Array<{
        DateTime: string;
        Coordinates: string;
        Magnitude: string;
        Kedalaman: string;
        Wilayah: string;
        Dirasakan?: string;
      }>;
    };
  };

  const list = data.Infogempa?.gempa ?? [];
  const events: EarthquakeEvent[] = [];
  for (const item of list) {
    const [rawLat, rawLon] = item.Coordinates.split(',');
    const lat = parseFloat(rawLat);
    const lon = parseFloat(rawLon);
    if (!Number.isFinite(lat) || !Number.isFinite(lon)) continue;

    const d = new Date(item.DateTime);
    const ms = Number.isNaN(d.getTime()) ? 0 : d.getTime();
    const utc = ms > 0 ? d.toISOString() : item.DateTime;
    const mag = parseLeadingFloat(item.Magnitude, 0);

    events.push({
      id: `felt-${ms}`,
      source: 'BMKG-DIRASAKAN',
      title: `M${mag.toFixed(1)} — ${item.Wilayah}`,
      place: item.Wilayah,
      magnitude: mag,
      depthKm: parseLeadingFloat(item.Kedalaman, 10),
      latitude: lat,
      longitude: lon,
      originTimeUtc: utc,
      originTimeMs: ms,
      felt: item.Dirasakan ?? null,
      potential: 'Gempa Dirasakan (BMKG)',
      instruction: null,
      shakemapUrl: null,
      tsunami: false,
      fase: null,
      isSimulation: false,
    });
  }
  return events;
}

async function fetchRecentEvents(limit = 150): Promise<EarthquakeEvent[]> {
  const res = await fetch(cacheBust(BMKG_RECENT_QL_URL));
  if (!res.ok) throw new Error(`HTTP ${res.status} 3mgempaQL`);
  const data = (await res.json()) as {
    features?: Array<{
      geometry?: { coordinates?: Array<string | number> };
      properties?: {
        id?: string;
        mag?: string | number;
        depth?: string | number;
        place?: string;
        time?: string;
        fase?: string;
      };
    }>;
  };

  const features = (data.features ?? []).slice(0, limit);
  const events: EarthquakeEvent[] = [];
  for (const feat of features) {
    const coords = feat.geometry?.coordinates;
    if (!coords || coords.length < 2) continue;
    const lon = parseLeadingFloat(coords[0], NaN);
    const lat = parseLeadingFloat(coords[1], NaN);
    if (!Number.isFinite(lon) || !Number.isFinite(lat)) continue;

    const props = feat.properties ?? {};
    const mag = Math.round(parseLeadingFloat(props.mag, 0) * 10) / 10;
    const depth = Math.round(parseLeadingFloat(props.depth, 10) * 10) / 10;
    const place = props.place || 'Indonesia Region';
    const { utc, ms } = parseUtcSpaceMs(props.time);

    events.push({
      id: props.id || `ql-${lat.toFixed(3)}-${lon.toFixed(3)}`,
      source: 'BMKG-QL',
      title: `M${mag.toFixed(1)} — ${place}`,
      place,
      magnitude: mag,
      depthKm: depth,
      latitude: lat,
      longitude: lon,
      originTimeUtc: utc,
      originTimeMs: ms,
      felt: null,
      potential: null,
      instruction: null,
      shakemapUrl: null,
      tsunami: false,
      fase: props.fase ?? null,
      isSimulation: false,
    });
  }
  return events;
}

async function fetchCatalogEvents(limit = 50): Promise<EarthquakeEvent[]> {
  const res = await fetch(cacheBust(BMKG_CATALOG_URL));
  if (!res.ok) throw new Error(`HTTP ${res.status} katalog_gempa`);
  const data = (await res.json()) as {
    features?: Array<{
      geometry?: { coordinates?: Array<string | number> };
      properties?: {
        id_event?: string;
        date?: string;
        ot_utc?: string;
        depth?: string | number;
        mag?: string | number;
        tsunami?: string;
        lokasi?: string;
        pusat_gempa?: string;
        dirasakan?: string;
      };
    }>;
  };

  const features = (data.features ?? []).slice(0, limit);
  const events: EarthquakeEvent[] = [];
  for (const feat of features) {
    const coords = feat.geometry?.coordinates;
    if (!coords || coords.length < 2) continue;
    const lon = parseLeadingFloat(coords[0], NaN);
    const lat = parseLeadingFloat(coords[1], NaN);
    if (!Number.isFinite(lon) || !Number.isFinite(lat)) continue;

    const props = feat.properties ?? {};
    const mag = parseLeadingFloat(props.mag, 0);
    const depth = parseLeadingFloat(props.depth, 10);
    const lokasi = props.lokasi || 'Indonesia';
    const pusat = props.pusat_gempa || '-';
    const place = pusat === '-' ? lokasi : `${lokasi} (${pusat})`;
    const tsunami = (props.tsunami || '').toLowerCase() === 'ya';
    const { utc, ms } = parseCatalogDateMs(props.date, props.ot_utc);

    events.push({
      id: props.id_event || `katalog-${ms}`,
      source: 'BMKG-KATALOG',
      title: `M${mag.toFixed(1)} — ${lokasi}`,
      place,
      magnitude: mag,
      depthKm: depth,
      latitude: lat,
      longitude: lon,
      originTimeUtc: utc,
      originTimeMs: ms,
      felt: props.dirasakan ?? null,
      potential: tsunami ? 'Berpotensi Tsunami' : null,
      instruction: null,
      shakemapUrl: null,
      tsunami,
      fase: null,
      isSimulation: false,
    });
  }
  return events;
}

function tagText(el: Element, tag: string): string {
  return el.getElementsByTagName(tag)[0]?.textContent?.trim() ?? '';
}

async function fetchTsunamiEvents(): Promise<TsunamiAlert[]> {
  const res = await fetch(cacheBust(BMKG_TSUNAMI_XML_URL));
  if (!res.ok) throw new Error(`HTTP ${res.status} last30tsunamievent`);
  const xmlText = await res.text();
  const doc = new DOMParser().parseFromString(xmlText, 'application/xml');
  const infos = Array.from(doc.getElementsByTagName('info'));

  return infos.map((info) => {
    const eventId = tagText(info, 'eventid');
    const subject = tagText(info, 'subject') || 'Warning Tsunami';
    const headline = tagText(info, 'headline');
    const description = tagText(info, 'description');
    const magnitude = parseLeadingFloat(tagText(info, 'magnitude'), 0);
    const depthKm = parseLeadingFloat(tagText(info, 'depth'), 10);

    const coordsRaw = tagText(info, 'coordinates');
    let longitude = 117.5;
    let latitude = -2.5;
    if (coordsRaw.includes(',')) {
      const [cLon, cLat] = coordsRaw.split(',');
      longitude = parseFloat(cLon) || 117.5;
      latitude = parseFloat(cLat) || -2.5;
    }

    const area = tagText(info, 'area') || 'Indonesia';
    const originTime = `${tagText(info, 'date')} ${tagText(info, 'time')}`.trim();
    const timesent = tagText(info, 'timesent');
    const isEnded =
      subject.includes('PD-4') || headline.toLowerCase().includes('telah berakhir');

    const zones: TsunamiWarningZone[] = Array.from(info.getElementsByTagName('wzarea'))
      .map((wz) => ({
        province: tagText(wz, 'province'),
        district: tagText(wz, 'district'),
        level: tagText(wz, 'level').toUpperCase(),
        etaDate: tagText(wz, 'date'),
        etaTime: tagText(wz, 'time'),
      }))
      .filter((z) => z.province && z.level);

    const observations: TsunamiObservation[] = Array.from(info.getElementsByTagName('obsarea'))
      .map((obs) => {
        const rawLat = parseFloat(tagText(obs, 'loclatitude'));
        const rawLon = parseFloat(tagText(obs, 'loclongitude'));
        const swapped = rawLat > 60 && Math.abs(rawLon) <= 60;
        return {
          location: tagText(obs, 'location'),
          latitude: swapped ? rawLon : rawLat,
          longitude: swapped ? rawLat : rawLon,
          heightM: parseFloat(tagText(obs, 'height')) || 0,
          date: tagText(obs, 'date'),
          time: tagText(obs, 'time'),
        };
      })
      .filter((o) => o.location && Number.isFinite(o.latitude) && Number.isFinite(o.longitude));

    const toStatic = (tag: string): string | null => {
      const f = tagText(info, tag);
      if (!f) return null;
      return f.startsWith('http') ? f : `https://static.bmkg.go.id/${f}`;
    };

    return {
      eventId,
      subject,
      headline,
      description,
      magnitude,
      depthKm,
      latitude,
      longitude,
      area,
      originTime,
      timesent,
      isEnded,
      zones,
      observations,
      wzmapUrl: toStatic('wzmap'),
      ttmapUrl: toStatic('ttmap'),
      sshmapUrl: toStatic('sshmap'),
      isSimulation: false,
    };
  });
}

export async function fetchBmkgSnapshot(includeCatalog: boolean, existingCatalog: EarthquakeEvent[]): Promise<EewsSnapshot> {
  const results = await Promise.allSettled([
    fetchLatestFelt(),
    fetchFeltList(),
    fetchRecentEvents(150),
    fetchTsunamiEvents(),
    includeCatalog ? fetchCatalogEvents(50) : Promise.resolve(existingCatalog),
  ]);

  const errors: string[] = [];
  const latestSingle = results[0].status === 'fulfilled' ? results[0].value : (errors.push(String(results[0].reason)), null);
  const feltEvents = results[1].status === 'fulfilled' ? results[1].value : (errors.push(String(results[1].reason)), []);
  const recentEvents = results[2].status === 'fulfilled' ? results[2].value : (errors.push(String(results[2].reason)), []);
  const tsunamiEvents = results[3].status === 'fulfilled' ? results[3].value : (errors.push(String(results[3].reason)), []);
  const historicalEvents = results[4].status === 'fulfilled' ? results[4].value : existingCatalog;

  let latestFelt = latestSingle;
  if (feltEvents.length > 0) {
    if (!latestFelt || feltEvents[0].originTimeMs > latestFelt.originTimeMs) {
      latestFelt = feltEvents[0];
    }
  }

  const activeTsunami = tsunamiEvents.length > 0 && !tsunamiEvents[0].isEnded ? tsunamiEvents[0] : null;

  let sourceStatus = 'ONLINE';
  if (errors.length > 0) {
    sourceStatus = recentEvents.length > 0 || feltEvents.length > 0 ? 'DEGRADED' : 'OFFLINE';
  }

  return {
    latestFelt,
    feltEvents,
    recentEvents,
    historicalEvents,
    tsunamiEvents,
    activeTsunami,
    lastUpdatedMs: Date.now(),
    sourceStatus,
    lastError: errors.length > 0 ? errors.join(' | ') : null,
  };
}
