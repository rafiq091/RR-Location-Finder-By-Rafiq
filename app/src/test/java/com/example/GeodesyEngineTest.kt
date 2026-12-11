package com.example

import com.example.geodesy.BangladeshBounds
import com.example.geodesy.GeodesyEngine
import com.example.geodesy.LatLon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class GeodesyEngineTest {

    @Test
    fun `vincenty distance and bearings Dhaka to Chattogram`() {
        val dhaka = LatLon(23.810331, 90.412518)
        val chattogram = LatLon(22.356851, 91.783182)
        val result = GeodesyEngine.calculateLink(dhaka, chattogram)

        // Expected geodesic distance ~213.7 km
        assertEquals(213.7, result.distanceKm, 1.5)
        // Expected forward bearing ~138.6°
        assertEquals(138.6, result.forwardBearingDeg, 1.0)
        // Expected back bearing ~319.1°
        assertEquals(319.1, result.backBearingDeg, 1.0)

        // Midpoint should be roughly equidistant from A and B
        val dA = GeodesyEngine.calculateLink(dhaka, result.midpoint).distanceMeters
        val dB = GeodesyEngine.calculateLink(result.midpoint, chattogram).distanceMeters
        assertEquals(dA, dB, 1.0)
    }

    @Test
    fun `degrees to NATO mils conversion`() {
        assertEquals(0.0, GeodesyEngine.degreesToMils(0.0), 0.01)
        assertEquals(1600.0, GeodesyEngine.degreesToMils(90.0), 0.01)
        assertEquals(3200.0, GeodesyEngine.degreesToMils(180.0), 0.01)
        assertEquals(4800.0, GeodesyEngine.degreesToMils(270.0), 0.01)
        assertEquals(90.0, GeodesyEngine.milsToDegrees(1600.0), 0.01)
    }

    @Test
    fun `MGRS round trip across Bangladesh zones 45Q 46Q 45R 46R`() {
        val testPoints = listOf(
            LatLon(22.845640, 89.540329) to "45Q", // Khulna (45Q)
            LatLon(23.810331, 90.412518) to "46Q", // Dhaka (46Q)
            LatLon(25.743892, 89.275227) to "45R", // Rangpur (45R)
            LatLon(24.894929, 91.868706) to "46R"  // Sylhet (46R)
        )

        testPoints.forEach { (pt, expectedGzd) ->
            val mgrs = GeodesyEngine.latLonToMgrs(pt.lat, pt.lon)
            assertTrue("Expected $expectedGzd in ${mgrs.formatted10}", mgrs.formatted10.startsWith(expectedGzd))

            val decoded10 = GeodesyEngine.mgrsToLatLon(mgrs.formatted10)
            assertNotNull("Failed to decode ${mgrs.formatted10}", decoded10)
            val errMeters = GeodesyEngine.haversineMeters(pt, decoded10!!)
            assertTrue("10-digit MGRS roundtrip error too large: $errMeters m", errMeters < 2.0)

            val decoded8 = GeodesyEngine.mgrsToLatLon(mgrs.formatted8)
            assertNotNull(decoded8)
            val reencoded8 = GeodesyEngine.latLonToMgrs(decoded8!!.lat, decoded8.lon).formatted8
            assertEquals(mgrs.formatted8, reencoded8)
        }
    }

    @Test
    fun `BTM EPSG 3106 round trip accuracy`() {
        val dhaka = LatLon(23.810331, 90.412518)
        val btm = GeodesyEngine.latLonToBtm(dhaka.lat, dhaka.lon)
        // Central meridian is 90E (E0 = 500,000), Dhaka is slightly east (~542,000 E, ~633,000 N)
        assertTrue("Expected BTM Easting near 542km, got ${btm.easting}", btm.easting in 530000.0..555000.0)
        assertTrue("Expected BTM Northing near 633km, got ${btm.northing}", btm.northing in 620000.0..650000.0)

        val decoded = GeodesyEngine.btmToLatLon(btm.formatted10)
        assertNotNull(decoded)
        val err = GeodesyEngine.haversineMeters(dhaka, decoded!!)
        assertTrue("BTM roundtrip error too large: $err m", err < 2.0)
    }

    @Test
    fun `DMS formatting and parsing round trip`() {
        val dhaka = LatLon(23.810331, 90.412518)
        val dmsStr = GeodesyEngine.formatDmsPair(dhaka.lat, dhaka.lon)
        val parsed = GeodesyEngine.parseDms(dmsStr)
        assertNotNull(parsed)
        assertTrue(abs(parsed!!.lat - dhaka.lat) < 0.0001)
        assertTrue(abs(parsed.lon - dhaka.lon) < 0.0001)
    }

    @Test
    fun `Bangladesh bounds validation`() {
        assertTrue(BangladeshBounds.isWithinBangladesh(23.8103, 90.4125))
        assertFalse(BangladeshBounds.isWithinBangladesh(28.6139, 77.2090)) // Delhi
        assertFalse(BangladeshBounds.isWithinBangladesh(1.3521, 103.8198)) // Singapore
    }

    @Test
    fun `geodesic path sampling includes exact endpoints and intermediate points`() {
        val a = LatLon(25.763436, 89.217594)
        val b = LatLon(25.688618, 89.253450)
        val pts = GeodesyEngine.sampleGeodesicPath(a, b, segments = 10)
        assertEquals(11, pts.size)
        assertEquals(a.lat, pts.first().lat, 1e-6)
        assertEquals(a.lon, pts.first().lon, 1e-6)
        assertEquals(b.lat, pts.last().lat, 1e-6)
        assertEquals(b.lon, pts.last().lon, 1e-6)
        assertTrue(pts[5].lat in b.lat..a.lat)
    }

    @Test
    fun `BD 6-digit topo GR and 1_50k map sheet match reference`() {
        assertEquals("218495", GeodesyEngine.latLonToTopoGr6(25.763743333333, 89.217341666666))
        assertEquals("78 G/1", GeodesyEngine.latLonToMapSheet(25.763743333333, 89.217341666666))
        assertEquals("79 I/5", GeodesyEngine.latLonToMapSheet(23.810331, 90.412518))
    }

    @Test
    fun `reverse 1_50k map sheet and 6-digit topo GR convert back to LatLon`() {
        val rangpurRef = LatLon(25.763743333333, 89.217341666666)
        val decoded = GeodesyEngine.mapSheetAndGrToLatLon("78 G/1", "218495")
        assertNotNull("Failed to decode 78 G/1 + 218495", decoded)
        val errMeters = GeodesyEngine.haversineMeters(rangpurRef, decoded!!)
        assertTrue("Reverse GR round-trip error too large: $errMeters m", errMeters < 100.0)
        assertEquals("218495", GeodesyEngine.latLonToTopoGr6(decoded.lat, decoded.lon))

        val dhaka = LatLon(23.810331, 90.412518)
        val dhakaSheet = GeodesyEngine.latLonToMapSheet(dhaka.lat, dhaka.lon)
        val dhakaGr6 = GeodesyEngine.latLonToTopoGr6(dhaka.lat, dhaka.lon)
        val dhakaDecoded = GeodesyEngine.mapSheetAndGrToLatLon(dhakaSheet, dhakaGr6)
        assertNotNull(dhakaDecoded)
        val dhakaErr = GeodesyEngine.haversineMeters(dhaka, dhakaDecoded!!)
        assertTrue("Dhaka reverse GR error too large: $dhakaErr m", dhakaErr < 100.0)
    }
}
