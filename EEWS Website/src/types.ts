export interface EarthquakeEvent {
  id: string;
  source: string;
  title: string;
  place: string;
  magnitude: number;
  depthKm: number;
  latitude: number;
  longitude: number;
  originTimeUtc: string;
  originTimeMs: number;
  felt: string | null;
  potential: string | null;
  instruction: string | null;
  shakemapUrl: string | null;
  tsunami: boolean;
  fase: string | null;
  isSimulation: boolean;
}

export interface UserLocation {
  name: string;
  latitude: number;
  longitude: number;
}

export interface SeismicEstimate {
  distanceEpicenterKm: number;
  distanceHypocenterKm: number;
  pWaveArrivalSec: number;
  sWaveArrivalSec: number;
  estimatedMmi: number;
  mmiRoman: string;
  mmiLabel: string;
  alertLevel: 'NORMAL' | 'ADVISORY' | 'WARNING' | 'CRITICAL';
}

export interface TsunamiWarningZone {
  province: string;
  district: string;
  level: 'AWAS' | 'SIAGA' | 'WASPADA' | string;
  etaDate: string;
  etaTime: string;
}

export interface TsunamiObservation {
  location: string;
  latitude: number;
  longitude: number;
  heightM: number;
  date: string;
  time: string;
}

export interface TsunamiAlert {
  eventId: string;
  subject: string;
  headline: string;
  description: string;
  magnitude: number;
  depthKm: number;
  latitude: number;
  longitude: number;
  area: string;
  originTime: string;
  timesent: string;
  isEnded: boolean;
  zones: TsunamiWarningZone[];
  observations: TsunamiObservation[];
  wzmapUrl: string | null;
  ttmapUrl: string | null;
  sshmapUrl: string | null;
  isSimulation: boolean;
}

export interface EewsSnapshot {
  latestFelt: EarthquakeEvent | null;
  feltEvents: EarthquakeEvent[];
  recentEvents: EarthquakeEvent[];
  historicalEvents: EarthquakeEvent[];
  tsunamiEvents: TsunamiAlert[];
  activeTsunami: TsunamiAlert | null;
  lastUpdatedMs: number;
  sourceStatus: 'CONNECTING' | 'ONLINE' | 'DEGRADED' | 'OFFLINE' | string;
  lastError: string | null;
}

export const INDONESIAN_CITIES: UserLocation[] = [
  // Jawa, Madura & Pulau Kecil Sekitar
  { name: 'DKI Jakarta', latitude: -6.2088, longitude: 106.8456 },
  { name: 'Serang', latitude: -6.1200, longitude: 106.1503 },
  { name: 'Pandeglang', latitude: -6.3084, longitude: 106.1064 },
  { name: 'Bogor', latitude: -6.5971, longitude: 106.8060 },
  { name: 'Sukabumi', latitude: -6.9277, longitude: 106.9300 },
  { name: 'Bandung', latitude: -6.9175, longitude: 107.6191 },
  { name: 'Garut', latitude: -7.2279, longitude: 107.9087 },
  { name: 'Tasikmalaya', latitude: -7.3274, longitude: 108.2207 },
  { name: 'Cirebon', latitude: -6.7320, longitude: 108.5523 },
  { name: 'Pangandaran', latitude: -7.6844, longitude: 108.6498 },
  { name: 'Cilacap', latitude: -7.7279, longitude: 109.0059 },
  { name: 'Purwokerto', latitude: -7.4214, longitude: 109.2344 },
  { name: 'Kebumen', latitude: -7.6673, longitude: 109.6515 },
  { name: 'Semarang', latitude: -6.9667, longitude: 110.4167 },
  { name: 'Karimunjawa', latitude: -5.8442, longitude: 110.4358 },
  { name: 'DI Yogyakarta', latitude: -7.7956, longitude: 110.3695 },
  { name: 'Wonosari', latitude: -7.9658, longitude: 110.6025 },
  { name: 'Solo', latitude: -7.5755, longitude: 110.8243 },
  { name: 'Pacitan', latitude: -8.1944, longitude: 111.1028 },
  { name: 'Madiun', latitude: -7.6298, longitude: 111.5239 },
  { name: 'Kediri', latitude: -7.8480, longitude: 112.0178 },
  { name: 'Surabaya', latitude: -7.2575, longitude: 112.7521 },
  { name: 'Bawean', latitude: -5.7744, longitude: 112.6606 },
  { name: 'Malang', latitude: -7.9666, longitude: 112.6326 },
  { name: 'Lumajang', latitude: -8.1335, longitude: 113.2246 },
  { name: 'Jember', latitude: -8.1845, longitude: 113.6681 },
  { name: 'Sumenep', latitude: -7.0079, longitude: 113.8617 },
  { name: 'Banyuwangi', latitude: -8.2192, longitude: 114.3691 },

  // Sumatra & Kepulauan Terluar Barat
  { name: 'Sabang', latitude: 5.8933, longitude: 95.3214 },
  { name: 'Banda Aceh', latitude: 5.5483, longitude: 95.3238 },
  { name: 'Meulaboh', latitude: 4.1363, longitude: 96.1285 },
  { name: 'Sinabang (Simeulue)', latitude: 2.4731, longitude: 96.3739 },
  { name: 'Lhokseumawe', latitude: 5.1801, longitude: 97.1507 },
  { name: 'Medan', latitude: 3.5952, longitude: 98.6722 },
  { name: 'Sibolga', latitude: 1.7427, longitude: 98.7792 },
  { name: 'Gunungsitoli (Nias)', latitude: 1.2833, longitude: 97.6167 },
  { name: 'Teluk Dalam (Nias Selatan)', latitude: 0.5681, longitude: 97.8197 },
  { name: 'Pekanbaru', latitude: 0.5071, longitude: 101.4478 },
  { name: 'Dumai', latitude: 1.6671, longitude: 101.4432 },
  { name: 'Padang', latitude: -0.9471, longitude: 100.4172 },
  { name: 'Bukittinggi', latitude: -0.3056, longitude: 100.3692 },
  { name: 'Tuapejat (Mentawai)', latitude: -2.0369, longitude: 99.5919 },
  { name: 'Jambi', latitude: -1.6101, longitude: 103.6131 },
  { name: 'Bengkulu', latitude: -3.7928, longitude: 102.2608 },
  { name: 'Mukomuko', latitude: -2.5736, longitude: 101.1211 },
  { name: 'Enggano', latitude: -5.3833, longitude: 102.2667 },
  { name: 'Palembang', latitude: -2.9761, longitude: 104.7754 },
  { name: 'Bandar Lampung', latitude: -5.4292, longitude: 105.2610 },
  { name: 'Liwa', latitude: -5.0333, longitude: 104.0667 },
  { name: 'Pangkal Pinang', latitude: -2.1316, longitude: 106.1169 },
  { name: 'Tanjung Pandan (Belitung)', latitude: -2.7392, longitude: 107.6289 },
  { name: 'Batam', latitude: 1.0456, longitude: 104.0305 },
  { name: 'Tanjung Pinang', latitude: 0.9188, longitude: 104.4550 },
  { name: 'Tarempa (Anambas)', latitude: 3.2144, longitude: 106.2189 },
  { name: 'Ranai (Natuna)', latitude: 3.9389, longitude: 108.3833 },

  // Bali & Nusa Tenggara
  { name: 'Denpasar', latitude: -8.6705, longitude: 115.2126 },
  { name: 'Singaraja', latitude: -8.1120, longitude: 115.0882 },
  { name: 'Mataram', latitude: -8.5833, longitude: 116.1167 },
  { name: 'Sumbawa Besar', latitude: -8.4932, longitude: 117.4202 },
  { name: 'Bima', latitude: -8.4606, longitude: 118.7267 },
  { name: 'Labuan Bajo', latitude: -8.4964, longitude: 119.8877 },
  { name: 'Ruteng', latitude: -8.6114, longitude: 120.4644 },
  { name: 'Waikabubak (Sumba)', latitude: -9.6333, longitude: 119.4167 },
  { name: 'Waingapu (Sumba)', latitude: -9.6567, longitude: 120.2644 },
  { name: 'Ende', latitude: -8.8432, longitude: 121.6623 },
  { name: 'Maumere', latitude: -8.6199, longitude: 122.2111 },
  { name: 'Larantuka', latitude: -8.3433, longitude: 122.9833 },
  { name: 'Kalabahi (Alor)', latitude: -8.2167, longitude: 124.5167 },
  { name: 'Seba (Sabu Raijua)', latitude: -10.4833, longitude: 121.8500 },
  { name: 'Baa (Rote)', latitude: -10.7333, longitude: 123.0333 },
  { name: 'Kupang', latitude: -10.1772, longitude: 123.6070 },
  { name: 'Atambua', latitude: -9.1061, longitude: 124.8925 },

  // Kalimantan
  { name: 'Pontianak', latitude: -0.0263, longitude: 109.3425 },
  { name: 'Singkawang', latitude: 0.9092, longitude: 108.9846 },
  { name: 'Ketapang', latitude: -1.8333, longitude: 109.9833 },
  { name: 'Palangkaraya', latitude: -2.2136, longitude: 113.9108 },
  { name: 'Sampit', latitude: -2.5333, longitude: 112.9500 },
  { name: 'Banjarmasin', latitude: -3.3194, longitude: 114.5908 },
  { name: 'Kotabaru', latitude: -3.2375, longitude: 116.2244 },
  { name: 'Balikpapan', latitude: -1.2379, longitude: 116.8529 },
  { name: 'Samarinda', latitude: -0.5022, longitude: 117.1536 },
  { name: 'Bontang', latitude: 0.1324, longitude: 117.4754 },
  { name: 'Tanjung Redeb (Berau)', latitude: 2.1558, longitude: 117.4922 },
  { name: 'Tarakan', latitude: 3.3000, longitude: 117.6333 },
  { name: 'Nunukan', latitude: 4.1356, longitude: 117.6656 },

  // Sulawesi & Kepulauan Sekitar
  { name: 'Makassar', latitude: -5.1477, longitude: 119.4327 },
  { name: 'Bulukumba', latitude: -5.5544, longitude: 120.1947 },
  { name: 'Benteng (Selayar)', latitude: -6.1167, longitude: 120.4667 },
  { name: 'Parepare', latitude: -4.0135, longitude: 119.6255 },
  { name: 'Palopo', latitude: -2.9925, longitude: 120.1969 },
  { name: 'Mamuju', latitude: -2.6748, longitude: 118.8885 },
  { name: 'Palu', latitude: -0.8917, longitude: 119.8707 },
  { name: 'Poso', latitude: -1.3959, longitude: 120.7524 },
  { name: 'Tolitoli', latitude: 1.0389, longitude: 120.8167 },
  { name: 'Luwuk', latitude: -0.9516, longitude: 122.7875 },
  { name: 'Banggai', latitude: -1.5833, longitude: 123.5000 },
  { name: 'Kendari', latitude: -3.9985, longitude: 122.5129 },
  { name: 'Kolaka', latitude: -4.0539, longitude: 121.5944 },
  { name: 'Raha (Muna)', latitude: -4.8333, longitude: 122.7167 },
  { name: 'Baubau (Buton)', latitude: -5.4667, longitude: 122.6000 },
  { name: 'Wanci (Wakatobi)', latitude: -5.3167, longitude: 123.5333 },
  { name: 'Gorontalo', latitude: 0.5435, longitude: 123.0568 },
  { name: 'Manado', latitude: 1.4748, longitude: 124.8421 },
  { name: 'Bitung', latitude: 1.4451, longitude: 125.1824 },
  { name: 'Ondong Siau (Sitaro)', latitude: 2.7333, longitude: 125.3667 },
  { name: 'Tahuna (Sangihe)', latitude: 3.6000, longitude: 125.5000 },
  { name: 'Melonguane (Talaud)', latitude: 4.0000, longitude: 126.6833 },

  // Maluku & Papua + Pulau Terpencil
  { name: 'Ternate', latitude: 0.7893, longitude: 127.3878 },
  { name: 'Tobelo (Halmahera)', latitude: 1.7278, longitude: 128.0069 },
  { name: 'Daruba (Morotai)', latitude: 2.0494, longitude: 128.2947 },
  { name: 'Labuha (Bacan)', latitude: -0.6333, longitude: 127.4833 },
  { name: 'Sanana (Sula)', latitude: -2.0500, longitude: 125.9667 },
  { name: 'Namlea (Buru)', latitude: -3.2667, longitude: 127.0833 },
  { name: 'Ambon', latitude: -3.6954, longitude: 128.1814 },
  { name: 'Masohi (Seram)', latitude: -3.3000, longitude: 128.9500 },
  { name: 'Tual (Kei)', latitude: -5.6333, longitude: 132.7500 },
  { name: 'Dobo (Aru)', latitude: -5.7667, longitude: 134.2167 },
  { name: 'Saumlaki (Tanimbar)', latitude: -7.9833, longitude: 131.3000 },
  { name: 'Waisai (Raja Ampat)', latitude: -0.4333, longitude: 130.8167 },
  { name: 'Sorong', latitude: -0.8762, longitude: 131.2558 },
  { name: 'Fakfak', latitude: -2.9261, longitude: 132.2975 },
  { name: 'Kaimana', latitude: -3.6608, longitude: 133.7744 },
  { name: 'Manokwari', latitude: -0.8615, longitude: 134.0620 },
  { name: 'Nabire', latitude: -3.3667, longitude: 135.4833 },
  { name: 'Serui (Yapen)', latitude: -1.8667, longitude: 136.2333 },
  { name: 'Biak', latitude: -1.1767, longitude: 136.0820 },
  { name: 'Timika', latitude: -4.5467, longitude: 136.8833 },
  { name: 'Wamena', latitude: -4.0981, longitude: 138.9486 },
  { name: 'Jayapura', latitude: -2.5916, longitude: 140.6690 },
  { name: 'Merauke', latitude: -8.4932, longitude: 140.4018 },
];
