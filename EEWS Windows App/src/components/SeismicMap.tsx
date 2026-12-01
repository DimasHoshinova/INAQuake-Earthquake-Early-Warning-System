import { useEffect, useRef, useState } from 'react';
import * as maplibregl from 'maplibre-gl';
import 'maplibre-gl/dist/maplibre-gl.css';
import type { EarthquakeEvent, TsunamiAlert, UserLocation } from '../types';
import { buildTsunamiCoastalGeoJson } from '../data/tsunamiCoastlines';
import { calculateEstimateFallback, createGeoCircle, getMagnitudeColor } from '../utils/seismic';

interface SeismicMapProps {
  recentEvents: EarthquakeEvent[];
  selectedEvent: EarthquakeEvent | null;
  selectedTsunami: TsunamiAlert | null;
  activeWaveEvent: EarthquakeEvent | null;
  pWaveRadiusKm: number;
  sWaveRadiusKm: number;
  cities: UserLocation[];
  userLocation: UserLocation;
  onSelectEvent: (eq: EarthquakeEvent) => void;
}

// Inline Esri Dark Gray Base only (no reference labels so only our own Indonesian city dots/labels appear)
const INLINE_DARK_STYLE: maplibregl.StyleSpecification = {
  version: 8,
  sources: {
    'esri-dark-base': {
      type: 'raster',
      tiles: [
        'https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/{z}/{y}/{x}',
      ],
      tileSize: 256,
      attribution: '© Esri, HERE, Garmin, OpenStreetMap contributors',
    },
  },
  layers: [
    {
      id: 'background',
      type: 'background',
      paint: {
        'background-color': '#060b16',
      },
    },
    {
      id: 'esri-dark-base-layer',
      type: 'raster',
      source: 'esri-dark-base',
      minzoom: 0,
      maxzoom: 16,
    },
  ],
};

function projectPolygonPath(map: maplibregl.Map, ring: [number, number][]): string {
  if (ring.length === 0) return '';
  return (
    ring
      .map((coord, idx) => {
        const pt = map.project(coord);
        return `${idx === 0 ? 'M' : 'L'}${pt.x.toFixed(1)},${pt.y.toFixed(1)}`;
      })
      .join(' ') + ' Z'
  );
}

function projectLinePath(map: maplibregl.Map, coords: [number, number][]): string {
  if (coords.length === 0) return '';
  return coords
    .map((coord, idx) => {
      const pt = map.project(coord);
      return `${idx === 0 ? 'M' : 'L'}${pt.x.toFixed(1)},${pt.y.toFixed(1)}`;
    })
    .join(' ');
}

export function SeismicMap({
  recentEvents,
  selectedEvent,
  selectedTsunami,
  activeWaveEvent,
  pWaveRadiusKm,
  sWaveRadiusKm,
  cities,
  userLocation,
  onSelectEvent,
}: SeismicMapProps) {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const mapRef = useRef<maplibregl.Map | null>(null);
  const [mapReady, setMapReady] = useState(false);
  const [, setViewportTick] = useState(0);
  const userMarkerRef = useRef<maplibregl.Marker | null>(null);
  const epiMarkerRef = useRef<maplibregl.Marker | null>(null);
  const onSelectRef = useRef(onSelectEvent);
  onSelectRef.current = onSelectEvent;

  useEffect(() => {
    const container = containerRef.current;
    if (!container || mapRef.current) return;

    const map = new maplibregl.Map({
      container,
      style: INLINE_DARK_STYLE,
      center: [117.5, -2.5],
      zoom: 4.3,
      attributionControl: false,
    });

    map.addControl(new maplibregl.NavigationControl({ showCompass: false }), 'bottom-right');

    const bumpViewport = () => setViewportTick((t) => (t + 1) % 1_000_000);
    map.on('move', bumpViewport);
    map.on('zoom', bumpViewport);
    map.on('resize', bumpViewport);

    map.on('load', () => {
      if (!map.getSource('recent-quakes')) {
        map.addSource('recent-quakes', {
          type: 'geojson',
          data: { type: 'FeatureCollection', features: [] },
        });
        map.addLayer({
          id: 'recent-quakes-circle',
          type: 'circle',
          source: 'recent-quakes',
          paint: {
            'circle-radius': ['interpolate', ['linear'], ['get', 'mag'], 2, 4, 5, 9, 7, 16],
            'circle-color': ['get', 'color'],
            'circle-opacity': 0.78,
            'circle-stroke-width': 1.2,
            'circle-stroke-color': '#0f172a',
          },
        });
      }

      map.on('click', 'recent-quakes-circle', (e: maplibregl.MapLayerMouseEvent) => {
        const feat = e.features?.[0];
        if (!feat?.properties?.id) return;
        const raw = feat.properties.rawJson;
        if (typeof raw === 'string') {
          try {
            onSelectRef.current(JSON.parse(raw) as EarthquakeEvent);
          } catch {
            // ignore
          }
        }
      });

      map.on('mouseenter', 'recent-quakes-circle', () => {
        map.getCanvas().style.cursor = 'pointer';
      });
      map.on('mouseleave', 'recent-quakes-circle', () => {
        map.getCanvas().style.cursor = '';
      });

      map.resize();
      setMapReady(true);
      bumpViewport();
    });

    const observer = new ResizeObserver(() => {
      map.resize();
      bumpViewport();
    });
    observer.observe(container);

    mapRef.current = map;

    return () => {
      observer.disconnect();
      setMapReady(false);
      userMarkerRef.current?.remove();
      userMarkerRef.current = null;
      epiMarkerRef.current?.remove();
      epiMarkerRef.current = null;
      map.remove();
      mapRef.current = null;
    };
  }, []);

  // Update recent earthquakes GeoJSON
  useEffect(() => {
    const map = mapRef.current;
    if (!map || !mapReady) return;
    const src = map.getSource('recent-quakes') as maplibregl.GeoJSONSource | undefined;
    if (!src) return;

    const features = recentEvents.map((eq) => ({
      type: 'Feature' as const,
      geometry: {
        type: 'Point' as const,
        coordinates: [eq.longitude, eq.latitude] as [number, number],
      },
      properties: {
        id: eq.id,
        mag: eq.magnitude,
        color: getMagnitudeColor(eq.magnitude),
        rawJson: JSON.stringify(eq),
      },
    }));

    src.setData({ type: 'FeatureCollection', features });
  }, [recentEvents, mapReady]);

  // Update user location marker
  useEffect(() => {
    const map = mapRef.current;
    if (!map) return;

    if (!userMarkerRef.current) {
      const el = document.createElement('div');
      el.className = 'user-loc-marker';
      el.title = `Lokasi Anda: ${userLocation.name}`;
      userMarkerRef.current = new maplibregl.Marker({ element: el })
        .setLngLat([userLocation.longitude, userLocation.latitude])
        .addTo(map);
    } else {
      userMarkerRef.current.setLngLat([userLocation.longitude, userLocation.latitude]);
      userMarkerRef.current.getElement().title = `Lokasi Anda: ${userLocation.name}`;
    }
  }, [userLocation, mapReady]);

  // Update selected epicenter marker & flyTo
  useEffect(() => {
    const map = mapRef.current;
    if (!map) return;

    if (!selectedEvent) {
      epiMarkerRef.current?.remove();
      epiMarkerRef.current = null;
      if (!selectedTsunami) {
        map.flyTo({
          center: [117.5, -2.5],
          zoom: 4.3,
          duration: 850,
        });
      }
      return;
    }

    if (!epiMarkerRef.current) {
      const el = document.createElement('div');
      el.className = 'epicenter-marker';
      el.innerHTML = '<span>✕</span>';
      epiMarkerRef.current = new maplibregl.Marker({ element: el })
        .setLngLat([selectedEvent.longitude, selectedEvent.latitude])
        .addTo(map);
    } else {
      epiMarkerRef.current.setLngLat([selectedEvent.longitude, selectedEvent.latitude]);
    }

    map.flyTo({
      center: [selectedEvent.longitude, selectedEvent.latitude],
      zoom: Math.max(map.getZoom(), 5.3),
      duration: 850,
    });
  }, [selectedEvent?.id, selectedEvent?.latitude, selectedEvent?.longitude, mapReady]);

  // Fly to selected tsunami zone
  useEffect(() => {
    const map = mapRef.current;
    if (!map || !selectedTsunami) return;

    map.flyTo({
      center: [selectedTsunami.longitude, selectedTsunami.latitude],
      zoom: 5.0,
      duration: 850,
    });
  }, [selectedTsunami]);

  // Compute synchronized SVG paths for P-Wave, S-Wave, Tsunami coastlines, and Tide Gauge points
  const map = mapRef.current;
  let pWavePath = '';
  let sWavePath = '';
  if (map && activeWaveEvent) {
    if (pWaveRadiusKm > 0) {
      const pPoly = createGeoCircle(activeWaveEvent.longitude, activeWaveEvent.latitude, pWaveRadiusKm);
      pWavePath = projectPolygonPath(map, pPoly.geometry.coordinates[0]);
    }
    if (sWaveRadiusKm > 0) {
      const sPoly = createGeoCircle(activeWaveEvent.longitude, activeWaveEvent.latitude, sWaveRadiusKm);
      sWavePath = projectPolygonPath(map, sPoly.geometry.coordinates[0]);
    }
  }

  const coastalPaths =
    map && selectedTsunami
      ? buildTsunamiCoastalGeoJson(
          selectedTsunami.zones,
          selectedTsunami.latitude,
          selectedTsunami.longitude
        ).features.map((feat) => ({
          id: feat.properties.id,
          color: feat.properties.color,
          label: feat.properties.label,
          d: projectLinePath(map, feat.geometry.coordinates),
        }))
      : [];

  const obsPoints =
    map && selectedTsunami
      ? selectedTsunami.observations.map((obs) => {
          const pt = map.project([obs.longitude, obs.latitude]);
          return {
            ...obs,
            x: pt.x,
            y: pt.y,
          };
        })
      : [];

  const cityDots = map
    ? cities.map((city) => {
        const pt = map.project([city.longitude, city.latitude]);
        let fill = '#0ea5e9';
        if (activeWaveEvent) {
          const est = calculateEstimateFallback(activeWaveEvent, city);
          if (est.estimatedMmi >= 6.5) fill = '#ef4444';
          else if (est.estimatedMmi >= 5.0) fill = '#f97316';
          else if (est.estimatedMmi >= 3.5) fill = '#eab308';
          else fill = '#22d3ee';
        }
        return {
          ...city,
          x: pt.x,
          y: pt.y,
          fill,
          isUser: city.name === userLocation.name,
        };
      })
    : [];

  const currentZoom = map ? map.getZoom() : 4.3;

  return (
    <div style={{ position: 'relative', width: '100%', height: '100%' }}>
      <div ref={containerRef} className="seismic-map-container" />

      <svg
        style={{
          position: 'absolute',
          inset: 0,
          width: '100%',
          height: '100%',
          pointerEvents: 'none',
          zIndex: 2,
        }}
      >
        {/* Tsunami Coastal Warning Lines: Purple (AWAS >3m), Red (SIAGA 1-3m), Yellow (WASPADA 0-1m) */}
        {coastalPaths.map((seg) => (
          <g key={seg.id}>
            <path
              d={seg.d}
              fill="none"
              stroke={seg.color}
              strokeWidth={14}
              strokeLinecap="round"
              strokeLinejoin="round"
              strokeOpacity={0.32}
            />
            <path
              d={seg.d}
              fill="none"
              stroke={seg.color}
              strokeWidth={5.5}
              strokeLinecap="round"
              strokeLinejoin="round"
              strokeOpacity={0.98}
            />
          </g>
        ))}

        {/* P-Wave expanding circle */}
        {pWavePath && (
          <path
            d={pWavePath}
            fill="none"
            stroke="#38bdf8"
            strokeWidth={2.5}
            strokeDasharray="6 4"
            strokeOpacity={0.95}
          />
        )}

        {/* S-Wave expanding circle */}
        {sWavePath && (
          <path
            d={sWavePath}
            fill="rgba(239, 68, 68, 0.18)"
            stroke="#f97316"
            strokeWidth={3.2}
            strokeOpacity={0.98}
          />
        )}

        {/* Indonesian City / Station Dots (like JQuake observation points) */}
        {cityDots.map((city) => (
          <g key={city.name} transform={`translate(${city.x}, ${city.y})`}>
            <circle
              r={city.isUser ? 4.5 : 3.4}
              fill={city.isUser ? '#22c55e' : city.fill}
              stroke="#0f172a"
              strokeWidth={1.2}
              opacity={city.isUser ? 0.95 : 0.82}
            />
            {(currentZoom >= 5.2 || city.isUser) && (
              <text
                x={7}
                y={3}
                fill={city.isUser ? '#86efac' : '#cbd5e1'}
                fontSize={10}
                fontWeight={city.isUser ? 700 : 500}
                style={{ paintOrder: 'stroke', stroke: '#020617', strokeWidth: 2.5 }}
              >
                {city.name}
              </text>
            )}
          </g>
        ))}

        {/* Tsunami Tide Gauge Observations */}
        {obsPoints.map((obs) => (
          <g key={obs.location} transform={`translate(${obs.x}, ${obs.y})`}>
            <circle r={5.5} fill="#38bdf8" stroke="#ffffff" strokeWidth={2} />
            <text
              x={9}
              y={4}
              fill="#f8fafc"
              fontSize={11}
              fontWeight={700}
              style={{ paintOrder: 'stroke', stroke: '#020617', strokeWidth: 3 }}
            >
              {obs.location} ({obs.heightM.toFixed(2)}m)
            </text>
          </g>
        ))}
      </svg>
    </div>
  );
}
