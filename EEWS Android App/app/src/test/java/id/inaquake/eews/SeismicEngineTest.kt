package id.inaquake.eews

import id.inaquake.eews.model.EarthquakeEvent
import id.inaquake.eews.model.UserLocation
import id.inaquake.eews.seismic.SeismicEngine
import org.junit.Assert.assertTrue
import org.junit.Test

class SeismicEngineTest {
    @Test
    fun haversineJakartaBandungIsValid() {
        val dist = SeismicEngine.haversineKm(-6.2088, 106.8456, -6.9175, 107.6191)
        assertTrue("Expected ~118km, got $dist", dist in 110.0..130.0)
    }

    @Test
    fun calibratedMmiAndWaveOrderAreRealistic() {
        val eq = EarthquakeEvent(
            id = "test-1",
            source = "TEST",
            title = "Test Quake",
            place = "Selat Sunda",
            magnitude = 6.6,
            depthKm = 12.0,
            latitude = -6.5,
            longitude = 105.4,
            originTimeUtc = "2026-12-01T00:00:00Z",
            originTimeMs = 0L
        )
        val est = SeismicEngine.calculateEstimate(eq, UserLocation("DKI Jakarta", -6.2088, 106.8456))
        assertTrue(est.sWaveArrivalSec > est.pWaveArrivalSec)
        assertTrue("Expected realistic MMI ~3.5..5.5, got ${est.estimatedMmi}", est.estimatedMmi in 3.5..5.5)
    }
}
