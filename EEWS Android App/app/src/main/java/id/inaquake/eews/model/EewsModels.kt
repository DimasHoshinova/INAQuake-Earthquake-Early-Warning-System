package id.inaquake.eews.model

import androidx.compose.runtime.Immutable

@Immutable
data class EarthquakeEvent(
    val id: String,
    val source: String,
    val title: String,
    val place: String,
    val magnitude: Double,
    val depthKm: Double,
    val latitude: Double,
    val longitude: Double,
    val originTimeUtc: String,
    val originTimeMs: Long,
    val displayTimeWib: String = originTimeUtc,
    val displayMag: String = String.format(java.util.Locale.US, "%.1f", magnitude),
    val felt: String? = null,
    val potential: String? = null,
    val tsunami: Boolean = false,
    val isSimulation: Boolean = false
)

@Immutable
data class UserLocation(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val sourceLabel: String = "Auto"
)

enum class AlertLevel {
    NORMAL, ADVISORY, WARNING, CRITICAL
}

@Immutable
data class SeismicEstimate(
    val distanceEpicenterKm: Double,
    val distanceHypocenterKm: Double,
    val pWaveArrivalSec: Double,
    val sWaveArrivalSec: Double,
    val estimatedMmi: Double,
    val mmiRoman: String,
    val mmiLabel: String,
    val alertLevel: AlertLevel
)

@Immutable
data class TsunamiWarningZone(
    val province: String,
    val district: String,
    val level: String, // AWAS | SIAGA | WASPADA
    val etaDate: String,
    val etaTime: String
)

@Immutable
data class TsunamiObservation(
    val location: String,
    val latitude: Double,
    val longitude: Double,
    val heightM: Double,
    val date: String,
    val time: String
)

@Immutable
data class TsunamiAlert(
    val eventId: String,
    val subject: String,
    val headline: String,
    val description: String,
    val magnitude: Double,
    val depthKm: Double,
    val latitude: Double,
    val longitude: Double,
    val area: String,
    val originTime: String,
    val timesent: String,
    val isEnded: Boolean,
    val zones: List<TsunamiWarningZone>,
    val observations: List<TsunamiObservation>,
    val isSimulation: Boolean = false
)

@Immutable
data class CoastalSegment(
    val id: String,
    val province: String,
    val midLon: Double,
    val midLat: Double,
    val points: List<Pair<Double, Double>>
)

@Immutable
data class EewsSnapshot(
    val latestFelt: EarthquakeEvent? = null,
    val feltEvents: List<EarthquakeEvent> = emptyList(),
    val recentEvents: List<EarthquakeEvent> = emptyList(),
    val historicalEvents: List<EarthquakeEvent> = emptyList(),
    val tsunamiEvents: List<TsunamiAlert> = emptyList(),
    val activeTsunami: TsunamiAlert? = null,
    val lastUpdatedMs: Long = 0L,
    val sourceStatus: String = "CONNECTING",
    val lastError: String? = null
)

val INDONESIAN_CITIES: List<UserLocation> = listOf(
    UserLocation("DKI Jakarta", -6.2088, 106.8456),
    UserLocation("Serang", -6.1200, 106.1503),
    UserLocation("Pandeglang", -6.3084, 106.1064),
    UserLocation("Bogor", -6.5971, 106.8060),
    UserLocation("Sukabumi", -6.9277, 106.9300),
    UserLocation("Bandung", -6.9175, 107.6191),
    UserLocation("Garut", -7.2279, 107.9087),
    UserLocation("Tasikmalaya", -7.3274, 108.2207),
    UserLocation("Cirebon", -6.7320, 108.5523),
    UserLocation("Pangandaran", -7.6844, 108.6498),
    UserLocation("Cilacap", -7.7279, 109.0059),
    UserLocation("Purwokerto", -7.4214, 109.2344),
    UserLocation("Kebumen", -7.6673, 109.6515),
    UserLocation("Semarang", -6.9667, 110.4167),
    UserLocation("Karimunjawa", -5.8442, 110.4358),
    UserLocation("DI Yogyakarta", -7.7956, 110.3695),
    UserLocation("Wonosari", -7.9658, 110.6025),
    UserLocation("Solo", -7.5755, 110.8243),
    UserLocation("Pacitan", -8.1944, 111.1028),
    UserLocation("Madiun", -7.6298, 111.5239),
    UserLocation("Kediri", -7.8480, 112.0178),
    UserLocation("Surabaya", -7.2575, 112.7521),
    UserLocation("Bawean", -5.7744, 112.6606),
    UserLocation("Malang", -7.9666, 112.6326),
    UserLocation("Lumajang", -8.1335, 113.2246),
    UserLocation("Jember", -8.1845, 113.6681),
    UserLocation("Sumenep", -7.0079, 113.8617),
    UserLocation("Banyuwangi", -8.2192, 114.3691),
    UserLocation("Sabang", 5.8933, 95.3214),
    UserLocation("Banda Aceh", 5.5483, 95.3238),
    UserLocation("Meulaboh", 4.1363, 96.1285),
    UserLocation("Sinabang (Simeulue)", 2.4731, 96.3739),
    UserLocation("Lhokseumawe", 5.1801, 97.1507),
    UserLocation("Medan", 3.5952, 98.6722),
    UserLocation("Sibolga", 1.7427, 98.7792),
    UserLocation("Gunungsitoli (Nias)", 1.2833, 97.6167),
    UserLocation("Teluk Dalam (Nias Selatan)", 0.5681, 97.8197),
    UserLocation("Pekanbaru", 0.5071, 101.4478),
    UserLocation("Dumai", 1.6671, 101.4432),
    UserLocation("Padang", -0.9471, 100.4172),
    UserLocation("Bukittinggi", -0.3056, 100.3692),
    UserLocation("Tuapejat (Mentawai)", -2.0369, 99.5919),
    UserLocation("Jambi", -1.6101, 103.6131),
    UserLocation("Bengkulu", -3.7928, 102.2608),
    UserLocation("Mukomuko", -2.5736, 101.1211),
    UserLocation("Enggano", -5.3833, 102.2667),
    UserLocation("Palembang", -2.9761, 104.7754),
    UserLocation("Bandar Lampung", -5.4292, 105.2610),
    UserLocation("Liwa", -5.0333, 104.0667),
    UserLocation("Pangkal Pinang", -2.1316, 106.1169),
    UserLocation("Tanjung Pandan (Belitung)", -2.7392, 107.6289),
    UserLocation("Batam", 1.0456, 104.0305),
    UserLocation("Tanjung Pinang", 0.9188, 104.4550),
    UserLocation("Tarempa (Anambas)", 3.2144, 106.2189),
    UserLocation("Ranai (Natuna)", 3.9389, 108.3833),
    UserLocation("Denpasar", -8.6705, 115.2126),
    UserLocation("Singaraja", -8.1120, 115.0882),
    UserLocation("Mataram", -8.5833, 116.1167),
    UserLocation("Sumbawa Besar", -8.4932, 117.4202),
    UserLocation("Bima", -8.4606, 118.7267),
    UserLocation("Labuan Bajo", -8.4964, 119.8877),
    UserLocation("Ruteng", -8.6114, 120.4644),
    UserLocation("Waikabubak (Sumba)", -9.6333, 119.4167),
    UserLocation("Waingapu (Sumba)", -9.6567, 120.2644),
    UserLocation("Ende", -8.8432, 121.6623),
    UserLocation("Maumere", -8.6199, 122.2111),
    UserLocation("Larantuka", -8.3433, 122.9833),
    UserLocation("Kalabahi (Alor)", -8.2167, 124.5167),
    UserLocation("Seba (Sabu Raijua)", -10.4833, 121.8500),
    UserLocation("Baa (Rote)", -10.7333, 123.0333),
    UserLocation("Kupang", -10.1772, 123.6070),
    UserLocation("Atambua", -9.1061, 124.8925),
    UserLocation("Pontianak", -0.0263, 109.3425),
    UserLocation("Singkawang", 0.9092, 108.9846),
    UserLocation("Ketapang", -1.8333, 109.9833),
    UserLocation("Palangkaraya", -2.2136, 113.9108),
    UserLocation("Sampit", -2.5333, 112.9500),
    UserLocation("Banjarmasin", -3.3194, 114.5908),
    UserLocation("Kotabaru", -3.2375, 116.2244),
    UserLocation("Balikpapan", -1.2379, 116.8529),
    UserLocation("Samarinda", -0.5022, 117.1536),
    UserLocation("Bontang", 0.1324, 117.4754),
    UserLocation("Tanjung Redeb (Berau)", 2.1558, 117.4922),
    UserLocation("Tarakan", 3.3000, 117.6333),
    UserLocation("Nunukan", 4.1356, 117.6656),
    UserLocation("Makassar", -5.1477, 119.4327),
    UserLocation("Bulukumba", -5.5544, 120.1947),
    UserLocation("Benteng (Selayar)", -6.1167, 120.4667),
    UserLocation("Parepare", -4.0135, 119.6255),
    UserLocation("Palopo", -2.9925, 120.1969),
    UserLocation("Mamuju", -2.6748, 118.8885),
    UserLocation("Palu", -0.8917, 119.8707),
    UserLocation("Poso", -1.3959, 120.7524),
    UserLocation("Tolitoli", 1.0389, 120.8167),
    UserLocation("Luwuk", -0.9516, 122.7875),
    UserLocation("Banggai", -1.5833, 123.5000),
    UserLocation("Kendari", -3.9985, 122.5129),
    UserLocation("Kolaka", -4.0539, 121.5944),
    UserLocation("Raha (Muna)", -4.8333, 122.7167),
    UserLocation("Baubau (Buton)", -5.4667, 122.6000),
    UserLocation("Wanci (Wakatobi)", -5.3167, 123.5333),
    UserLocation("Gorontalo", 0.5435, 123.0568),
    UserLocation("Manado", 1.4748, 124.8421),
    UserLocation("Bitung", 1.4451, 125.1824),
    UserLocation("Ondong Siau (Sitaro)", 2.7333, 125.3667),
    UserLocation("Tahuna (Sangihe)", 3.6000, 125.5000),
    UserLocation("Melonguane (Talaud)", 4.0000, 126.6833),
    UserLocation("Ternate", 0.7893, 127.3878),
    UserLocation("Tobelo (Halmahera)", 1.7278, 128.0069),
    UserLocation("Daruba (Morotai)", 2.0494, 128.2947),
    UserLocation("Labuha (Bacan)", -0.6333, 127.4833),
    UserLocation("Sanana (Sula)", -2.0500, 125.9667),
    UserLocation("Namlea (Buru)", -3.2667, 127.0833),
    UserLocation("Ambon", -3.6954, 128.1814),
    UserLocation("Masohi (Seram)", -3.3000, 128.9500),
    UserLocation("Tual (Kei)", -5.6333, 132.7500),
    UserLocation("Dobo (Aru)", -5.7667, 134.2167),
    UserLocation("Saumlaki (Tanimbar)", -7.9833, 131.3000),
    UserLocation("Waisai (Raja Ampat)", -0.4333, 130.8167),
    UserLocation("Sorong", -0.8762, 131.2558),
    UserLocation("Fakfak", -2.9261, 132.2975),
    UserLocation("Kaimana", -3.6608, 133.7744),
    UserLocation("Manokwari", -0.8615, 134.0620),
    UserLocation("Nabire", -3.3667, 135.4833),
    UserLocation("Serui (Yapen)", -1.8667, 136.2333),
    UserLocation("Biak", -1.1767, 136.0820),
    UserLocation("Timika", -4.5467, 136.8833),
    UserLocation("Wamena", -4.0981, 138.9486),
    UserLocation("Jayapura", -2.5916, 140.6690),
    UserLocation("Merauke", -8.4932, 140.4018)
)
