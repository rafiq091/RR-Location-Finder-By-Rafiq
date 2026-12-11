package com.example.geodesy

import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Self-contained military & GIS geodesy engine:
 * - WGS84 Vincenty Inverse & Direct formulas + Haversine fallback
 * - Degrees <-> NATO 6400 Mils
 * - Decimal Degrees <-> DMS
 * - WGS84 Lat/Lon <-> UTM (45Q/46Q/45R/46R & global) <-> MGRS (6/8/10-digit)
 * - WGS84 Lat/Lon <-> BTM (EPSG:3106 Gulshan 303 / Everest 1830 Bangladesh Transverse Mercator)
 */
object GeodesyEngine {

    // WGS84 Ellipsoid
    private const val WGS84_A = 6378137.0
    private const val WGS84_F = 1.0 / 298.257223563
    private const val WGS84_B = WGS84_A * (1.0 - WGS84_F)
    private const val WGS84_E2 = 2.0 * WGS84_F - WGS84_F * WGS84_F

    // Everest 1830 (Bangladesh / Gulshan 303) for EPSG:3106 BTM
    private const val EV_A = 6377276.345
    private const val EV_F = 1.0 / 300.8017
    private const val EV_E2 = 2.0 * EV_F - EV_F * EV_F
    private const val BTM_LON0_DEG = 90.0
    private const val BTM_K0 = 0.9996
    private const val BTM_FALSE_EASTING = 500000.0
    private const val BTM_FALSE_NORTHING = -2000000.0

    // Gulshan 303 -> WGS84 geocentric shift (meters)
    private const val SHIFT_DX = 283.7
    private const val SHIFT_DY = 735.9
    private const val SHIFT_DZ = 261.1

    private const val MGRS_BANDS = "CDEFGHJKLMNPQRSTUVWX"
    private const val MGRS_COL_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ" // 24 letters (no I, O)
    private const val MGRS_ROW_CHARS = "ABCDEFGHJKLMNPQRSTUV"     // 20 letters (no I, O, W-Z)

    private const val METERS_PER_MILE = 1609.344

    fun normalizeDegrees(deg: Double): Double {
        val m = deg % 360.0
        return if (m < 0.0) m + 360.0 else m
    }

    fun degreesToMils(deg: Double): Double {
        return (normalizeDegrees(deg) / 360.0) * 6400.0
    }

    fun milsToDegrees(mils: Double): Double {
        val m = ((mils % 6400.0) + 6400.0) % 6400.0
        return (m / 6400.0) * 360.0
    }

    fun cardinalDirection(deg: Double): String {
        val dirs = arrayOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
        val idx = ((normalizeDegrees(deg) / 22.5) + 0.5).toInt() % 16
        return dirs[idx]
    }

    fun haversineMeters(a: LatLon, b: LatLon): Double {
        val r = 6371008.8
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val dLat = lat2 - lat1
        val dLon = Math.toRadians(b.lon - a.lon)
        val sinDLat = sin(dLat / 2.0)
        val sinDLon = sin(dLon / 2.0)
        val h = sinDLat * sinDLat + cos(lat1) * cos(lat2) * sinDLon * sinDLon
        return 2.0 * r * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    /**
     * Vincenty Inverse + Direct Midpoint on WGS84 ellipsoid.
     */
    fun calculateLink(a: LatLon, b: LatLon): LinkCalculationResult {
        val havMeters = haversineMeters(a, b)
        if (abs(a.lat - b.lat) < 1e-11 && abs(a.lon - b.lon) < 1e-11) {
            val mgrs = latLonToMgrs(a.lat, a.lon).formatted8
            val btm = latLonToBtm(a.lat, a.lon).formatted8
            return LinkCalculationResult(
                distanceMeters = 0.0,
                distanceKm = 0.0,
                distanceMiles = 0.0,
                haversineMeters = 0.0,
                forwardBearingDeg = 0.0,
                forwardBearingMils = 0.0,
                backBearingDeg = 180.0,
                backBearingMils = 3200.0,
                midpoint = a,
                midpointMgrs8 = mgrs,
                midpointBtm8 = btm
            )
        }

        val phi1 = Math.toRadians(a.lat)
        val phi2 = Math.toRadians(b.lat)
        val u1 = atan((1.0 - WGS84_F) * tan(phi1))
        val u2 = atan((1.0 - WGS84_F) * tan(phi2))
        val l = Math.toRadians(b.lon - a.lon)

        val sinU1 = sin(u1)
        val cosU1 = cos(u1)
        val sinU2 = sin(u2)
        val cosU2 = cos(u2)

        var lambda = l
        var lambdaP: Double
        var iterLimit = 200
        var sinSigma = 0.0
        var cosSigma = 0.0
        var sigma = 0.0
        var sinAlpha: Double
        var cosSqAlpha = 0.0
        var cos2SigmaM = 0.0

        do {
            val sinLambda = sin(lambda)
            val cosLambda = cos(lambda)
            sinSigma = sqrt(
                (cosU2 * sinLambda) * (cosU2 * sinLambda) +
                    (cosU1 * sinU2 - sinU1 * cosU2 * cosLambda) *
                    (cosU1 * sinU2 - sinU1 * cosU2 * cosLambda)
            )
            if (sinSigma == 0.0) {
                break
            }
            cosSigma = sinU1 * sinU2 + cosU1 * cosU2 * cosLambda
            sigma = atan2(sinSigma, cosSigma)
            sinAlpha = cosU1 * cosU2 * sinLambda / sinSigma
            cosSqAlpha = 1.0 - sinAlpha * sinAlpha
            cos2SigmaM = if (cosSqAlpha != 0.0) cosSigma - 2.0 * sinU1 * sinU2 / cosSqAlpha else 0.0
            val c = (WGS84_F / 16.0) * cosSqAlpha * (4.0 + WGS84_F * (4.0 - 3.0 * cosSqAlpha))
            lambdaP = lambda
            lambda = l + (1.0 - c) * WGS84_F * sinAlpha *
                (sigma + c * sinSigma * (cos2SigmaM + c * cosSigma * (-1.0 + 2.0 * cos2SigmaM * cos2SigmaM)))
        } while (abs(lambda - lambdaP) > 1e-12 && --iterLimit > 0)

        val distanceMeters: Double
        val fwdDeg: Double
        val backDeg: Double
        val midpoint: LatLon

        if (iterLimit > 0 && sinSigma > 0.0) {
            val uSq = cosSqAlpha * (WGS84_A * WGS84_A - WGS84_B * WGS84_B) / (WGS84_B * WGS84_B)
            val bigA = 1.0 + uSq / 16384.0 * (4096.0 + uSq * (-768.0 + uSq * (320.0 - 175.0 * uSq)))
            val bigB = uSq / 1024.0 * (256.0 + uSq * (-128.0 + uSq * (74.0 - 47.0 * uSq)))
            val deltaSigma = bigB * sinSigma * (
                cos2SigmaM + bigB / 4.0 * (
                    cosSigma * (-1.0 + 2.0 * cos2SigmaM * cos2SigmaM) -
                        bigB / 6.0 * cos2SigmaM * (-3.0 + 4.0 * sinSigma * sinSigma) *
                        (-3.0 + 4.0 * cos2SigmaM * cos2SigmaM)
                    )
                )
            distanceMeters = WGS84_B * bigA * (sigma - deltaSigma)

            val sinLambda = sin(lambda)
            val cosLambda = cos(lambda)
            val fwdRad = atan2(cosU2 * sinLambda, cosU1 * sinU2 - sinU1 * cosU2 * cosLambda)
            val revContinueRad = atan2(cosU1 * sinLambda, -sinU1 * cosU2 + cosU1 * sinU2 * cosLambda)
            fwdDeg = normalizeDegrees(Math.toDegrees(fwdRad))
            backDeg = normalizeDegrees(Math.toDegrees(revContinueRad) + 180.0)
            midpoint = vincentyDirect(a, fwdDeg, distanceMeters / 2.0) ?: sphericalMidpoint(a, b)
        } else {
            // Spherical fallback for antipodal points
            distanceMeters = havMeters
            fwdDeg = sphericalBearing(a, b)
            backDeg = sphericalBearing(b, a)
            midpoint = sphericalMidpoint(a, b)
        }

        val midMgrs = latLonToMgrs(midpoint.lat, midpoint.lon).formatted8
        val midBtm = latLonToBtm(midpoint.lat, midpoint.lon).formatted8

        return LinkCalculationResult(
            distanceMeters = distanceMeters,
            distanceKm = distanceMeters / 1000.0,
            distanceMiles = distanceMeters / METERS_PER_MILE,
            haversineMeters = havMeters,
            forwardBearingDeg = fwdDeg,
            forwardBearingMils = degreesToMils(fwdDeg),
            backBearingDeg = backDeg,
            backBearingMils = degreesToMils(backDeg),
            midpoint = midpoint,
            midpointMgrs8 = midMgrs,
            midpointBtm8 = midBtm
        )
    }

    fun vincentyDirect(start: LatLon, bearingDeg: Double, distanceMeters: Double): LatLon? {
        if (distanceMeters <= 0.0) return start
        val phi1 = Math.toRadians(start.lat)
        val alpha1 = Math.toRadians(bearingDeg)
        val sinAlpha1 = sin(alpha1)
        val cosAlpha1 = cos(alpha1)

        val tanU1 = (1.0 - WGS84_F) * tan(phi1)
        val cosU1 = 1.0 / sqrt(1.0 + tanU1 * tanU1)
        val sinU1 = tanU1 * cosU1
        val sigma1 = atan2(tanU1, cosAlpha1)
        val sinAlpha = cosU1 * sinAlpha1
        val cosSqAlpha = 1.0 - sinAlpha * sinAlpha
        val uSq = cosSqAlpha * (WGS84_A * WGS84_A - WGS84_B * WGS84_B) / (WGS84_B * WGS84_B)
        val bigA = 1.0 + uSq / 16384.0 * (4096.0 + uSq * (-768.0 + uSq * (320.0 - 175.0 * uSq)))
        val bigB = uSq / 1024.0 * (256.0 + uSq * (-128.0 + uSq * (74.0 - 47.0 * uSq)))

        var sigma = distanceMeters / (WGS84_B * bigA)
        var sigmaP: Double
        var sinSigma: Double
        var cosSigma: Double
        var cos2SigmaM: Double
        var iter = 100
        do {
            cos2SigmaM = cos(2.0 * sigma1 + sigma)
            sinSigma = sin(sigma)
            cosSigma = cos(sigma)
            val deltaSigma = bigB * sinSigma * (
                cos2SigmaM + bigB / 4.0 * (
                    cosSigma * (-1.0 + 2.0 * cos2SigmaM * cos2SigmaM) -
                        bigB / 6.0 * cos2SigmaM * (-3.0 + 4.0 * sinSigma * sinSigma) *
                        (-3.0 + 4.0 * cos2SigmaM * cos2SigmaM)
                    )
                )
            sigmaP = sigma
            sigma = distanceMeters / (WGS84_B * bigA) + deltaSigma
        } while (abs(sigma - sigmaP) > 1e-12 && --iter > 0)

        if (iter <= 0) return null

        val tmp = sinU1 * sinSigma - cosU1 * cosSigma * cosAlpha1
        val phi2 = atan2(
            sinU1 * cosSigma + cosU1 * sinSigma * cosAlpha1,
            (1.0 - WGS84_F) * sqrt(sinAlpha * sinAlpha + tmp * tmp)
        )
        val lambda = atan2(
            sinSigma * sinAlpha1,
            cosU1 * cosSigma - sinU1 * sinSigma * cosAlpha1
        )
        val c = WGS84_F / 16.0 * cosSqAlpha * (4.0 + WGS84_F * (4.0 - 3.0 * cosSqAlpha))
        val l = lambda - (1.0 - c) * WGS84_F * sinAlpha *
            (sigma + c * sinSigma * (cos2SigmaM + c * cosSigma * (-1.0 + 2.0 * cos2SigmaM * cos2SigmaM)))
        val lon2 = ((Math.toDegrees(Math.toRadians(start.lon) + l) + 540.0) % 360.0) - 180.0
        return LatLon(Math.toDegrees(phi2), lon2)
    }

    /**
     * Samples [segments + 1] evenly-spaced points along the WGS84 geodesic path from [a] to [b].
     */
    fun sampleGeodesicPath(a: LatLon, b: LatLon, segments: Int = 10): List<LatLon> {
        if (segments <= 1) return listOf(a, b)
        val link = calculateLink(a, b)
        if (link.distanceMeters <= 1.0) return List(segments + 1) { a }
        return (0..segments).map { i ->
            when (i) {
                0 -> a
                segments -> b
                else -> {
                    val dist = link.distanceMeters * (i.toDouble() / segments.toDouble())
                    vincentyDirect(a, link.forwardBearingDeg, dist)
                        ?: LatLon(
                            a.lat + (b.lat - a.lat) * (i.toDouble() / segments.toDouble()),
                            a.lon + (b.lon - a.lon) * (i.toDouble() / segments.toDouble())
                        )
                }
            }
        }
    }

    private fun sphericalBearing(a: LatLon, b: LatLon): Double {
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        return normalizeDegrees(Math.toDegrees(atan2(y, x)))
    }

    private fun sphericalMidpoint(a: LatLon, b: LatLon): LatLon {
        val lat1 = Math.toRadians(a.lat)
        val lon1 = Math.toRadians(a.lon)
        val lat2 = Math.toRadians(b.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val bx = cos(lat2) * cos(dLon)
        val by = cos(lat2) * sin(dLon)
        val latMid = atan2(sin(lat1) + sin(lat2), sqrt((cos(lat1) + bx) * (cos(lat1) + bx) + by * by))
        val lonMid = lon1 + atan2(by, cos(lat1) + bx)
        return LatLon(Math.toDegrees(latMid), Math.toDegrees(lonMid))
    }

    // ==================== DMS Formatting & Parsing ====================

    fun toDms(value: Double, isLat: Boolean): DmsCoordinate {
        val hemisphere = if (isLat) (if (value >= 0) 'N' else 'S') else (if (value >= 0) 'E' else 'W')
        val absVal = abs(value)
        var deg = floor(absVal).toInt()
        val remMin = (absVal - deg) * 60.0
        var min = floor(remMin).toInt()
        var sec = (remMin - min) * 60.0
        if (sec >= 59.995) {
            sec = 0.0
            min += 1
        }
        if (min >= 60) {
            min = 0
            deg += 1
        }
        return DmsCoordinate(deg, min, sec, hemisphere)
    }

    fun formatDmsPair(lat: Double, lon: Double): String {
        return "${toDms(lat, true).format()}, ${toDms(lon, false).format()}"
    }

    fun dmsToDecimal(deg: Double, min: Double, sec: Double, hemi: Char): Double? {
        if (deg < 0 || min < 0 || min >= 60 || sec < 0 || sec >= 60) return null
        val sign = when (hemi.uppercaseChar()) {
            'S', 'W' -> -1.0
            'N', 'E' -> 1.0
            else -> return null
        }
        return sign * (deg + min / 60.0 + sec / 3600.0)
    }

    fun parseDecimalPair(input: String): LatLon? {
        val cleaned = input.trim().replace(";", ",").replace(Regex("\\s+"), " ")
        val parts = if (cleaned.contains(",")) {
            cleaned.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        } else {
            cleaned.split(" ").map { it.trim() }.filter { it.isNotEmpty() }
        }
        if (parts.size != 2) return null
        val lat = parts[0].toDoubleOrNull() ?: return null
        val lon = parts[1].toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        return LatLon(lat, lon)
    }

    fun parseDms(input: String): LatLon? {
        val regex = Regex("""(-?\d+(?:\.\d+)?)\D+(\d+(?:\.\d+)?)?\D*(\d+(?:\.\d+)?)?\s*([NSEWnsew])?""")
        val matches = regex.findAll(input.trim()).toList()
        if (matches.size != 2) return null

        fun parsePart(m: MatchResult, defaultPosHemi: Char): Double? {
            val d = m.groupValues[1].toDoubleOrNull() ?: return null
            val min = m.groupValues[2].toDoubleOrNull() ?: 0.0
            val sec = m.groupValues[3].toDoubleOrNull() ?: 0.0
            val hemiStr = m.groupValues[4]
            val sign = when {
                hemiStr.equals("S", true) || hemiStr.equals("W", true) -> -1.0
                d < 0 -> -1.0
                else -> 1.0
            }
            if (min >= 60.0 || sec >= 60.0) return null
            val absVal = abs(d) + min / 60.0 + sec / 3600.0
            return sign * absVal
        }

        val lat = parsePart(matches[0], 'N') ?: return null
        val lon = parsePart(matches[1], 'E') ?: return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        return LatLon(lat, lon)
    }

    // ==================== Transverse Mercator Core ====================

    private fun latLonToTm(
        latDeg: Double,
        lonDeg: Double,
        a: Double,
        e2: Double,
        lon0Deg: Double,
        k0: Double,
        falseEasting: Double,
        falseNorthing: Double
    ): Pair<Double, Double> {
        val phi = Math.toRadians(latDeg)
        val lambda = Math.toRadians(lonDeg)
        val lambda0 = Math.toRadians(lon0Deg)

        val ePrime2 = e2 / (1.0 - e2)
        val sinPhi = sin(phi)
        val cosPhi = cos(phi)
        val tanPhi = tan(phi)

        val n = a / sqrt(1.0 - e2 * sinPhi * sinPhi)
        val t = tanPhi * tanPhi
        val c = ePrime2 * cosPhi * cosPhi
        val capA = cosPhi * (lambda - lambda0)

        val m = meridianArc(phi, a, e2)

        val easting = falseEasting + k0 * n * (
            capA +
                (1.0 - t + c) * capA.pow(3) / 6.0 +
                (5.0 - 18.0 * t + t * t + 72.0 * c - 58.0 * ePrime2) * capA.pow(5) / 120.0
            )

        val northing = falseNorthing + k0 * (
            m + n * tanPhi * (
                capA * capA / 2.0 +
                    (5.0 - t + 9.0 * c + 4.0 * c * c) * capA.pow(4) / 24.0 +
                    (61.0 - 58.0 * t + t * t + 600.0 * c - 330.0 * ePrime2) * capA.pow(6) / 720.0
                )
            )

        return easting to northing
    }

    private fun tmToLatLon(
        easting: Double,
        northing: Double,
        a: Double,
        e2: Double,
        lon0Deg: Double,
        k0: Double,
        falseEasting: Double,
        falseNorthing: Double
    ): LatLon {
        val x = easting - falseEasting
        val y = northing - falseNorthing

        val ePrime2 = e2 / (1.0 - e2)
        val e1 = (1.0 - sqrt(1.0 - e2)) / (1.0 + sqrt(1.0 - e2))
        val m = y / k0
        val mu = m / (a * (1.0 - e2 / 4.0 - 3.0 * e2 * e2 / 64.0 - 5.0 * e2.pow(3) / 256.0))

        val phi1 = mu +
            (3.0 * e1 / 2.0 - 27.0 * e1.pow(3) / 32.0) * sin(2.0 * mu) +
            (21.0 * e1 * e1 / 16.0 - 55.0 * e1.pow(4) / 32.0) * sin(4.0 * mu) +
            (151.0 * e1.pow(3) / 96.0) * sin(6.0 * mu) +
            (1097.0 * e1.pow(4) / 512.0) * sin(8.0 * mu)

        val sinPhi1 = sin(phi1)
        val cosPhi1 = cos(phi1)
        val tanPhi1 = tan(phi1)

        val c1 = ePrime2 * cosPhi1 * cosPhi1
        val t1 = tanPhi1 * tanPhi1
        val n1 = a / sqrt(1.0 - e2 * sinPhi1 * sinPhi1)
        val r1 = a * (1.0 - e2) / (1.0 - e2 * sinPhi1 * sinPhi1).pow(1.5)
        val d = x / (n1 * k0)

        val latRad = phi1 - (n1 * tanPhi1 / r1) * (
            d * d / 2.0 -
                (5.0 + 3.0 * t1 + 10.0 * c1 - 4.0 * c1 * c1 - 9.0 * ePrime2) * d.pow(4) / 24.0 +
                (61.0 + 90.0 * t1 + 298.0 * c1 + 45.0 * t1 * t1 - 252.0 * ePrime2 - 3.0 * c1 * c1) * d.pow(6) / 720.0
            )

        val lonRad = Math.toRadians(lon0Deg) + (
            d -
                (1.0 + 2.0 * t1 + c1) * d.pow(3) / 6.0 +
                (5.0 - 2.0 * c1 + 28.0 * t1 - 3.0 * c1 * c1 + 8.0 * ePrime2 + 24.0 * t1 * t1) * d.pow(5) / 120.0
            ) / cosPhi1

        return LatLon(Math.toDegrees(latRad), Math.toDegrees(lonRad))
    }

    private fun meridianArc(phi: Double, a: Double, e2: Double): Double {
        val e4 = e2 * e2
        val e6 = e4 * e2
        return a * (
            (1.0 - e2 / 4.0 - 3.0 * e4 / 64.0 - 5.0 * e6 / 256.0) * phi -
                (3.0 * e2 / 8.0 + 3.0 * e4 / 32.0 + 45.0 * e6 / 1024.0) * sin(2.0 * phi) +
                (15.0 * e4 / 256.0 + 45.0 * e6 / 1024.0) * sin(4.0 * phi) -
                (35.0 * e6 / 3072.0) * sin(6.0 * phi)
            )
    }

    // ==================== UTM & MGRS ====================

    fun mgrsBandLetter(lat: Double): Char {
        if (lat < -80.0 || lat > 84.0) return 'Z'
        if (lat >= 72.0) return 'X'
        val idx = floor((lat + 80.0) / 8.0).toInt().coerceIn(0, MGRS_BANDS.length - 1)
        return MGRS_BANDS[idx]
    }

    fun latLonToUtm(lat: Double, lon: Double): UtmCoordinate {
        val clampedLat = lat.coerceIn(-80.0, 84.0)
        val normLon = ((lon + 180.0) % 360.0 + 360.0) % 360.0 - 180.0
        var zone = floor((normLon + 180.0) / 6.0).toInt() + 1
        // Standard Norway / Svalbard exceptions
        if (clampedLat in 56.0..64.0 && normLon in 3.0..12.0) zone = 32
        if (clampedLat in 72.0..84.0) {
            when {
                normLon in 0.0..9.0 -> zone = 31
                normLon in 9.0..21.0 -> zone = 33
                normLon in 21.0..33.0 -> zone = 35
                normLon in 33.0..42.0 -> zone = 37
            }
        }
        val lon0 = (zone - 1) * 6.0 - 180.0 + 3.0
        val isNorthern = clampedLat >= 0.0
        val falseNorthing = if (isNorthern) 0.0 else 10000000.0
        val (easting, northing) = latLonToTm(
            latDeg = clampedLat,
            lonDeg = normLon,
            a = WGS84_A,
            e2 = WGS84_E2,
            lon0Deg = lon0,
            k0 = 0.9996,
            falseEasting = 500000.0,
            falseNorthing = falseNorthing
        )
        return UtmCoordinate(
            zone = zone,
            band = mgrsBandLetter(clampedLat),
            isNorthern = isNorthern,
            easting = easting,
            northing = northing
        )
    }

    fun utmToLatLon(zone: Int, isNorthern: Boolean, easting: Double, northing: Double): LatLon? {
        if (zone !in 1..60) return null
        val lon0 = (zone - 1) * 6.0 - 180.0 + 3.0
        val falseNorthing = if (isNorthern) 0.0 else 10000000.0
        val pt = tmToLatLon(
            easting = easting,
            northing = northing,
            a = WGS84_A,
            e2 = WGS84_E2,
            lon0Deg = lon0,
            k0 = 0.9996,
            falseEasting = 500000.0,
            falseNorthing = falseNorthing
        )
        if (pt.lat !in -85.0..85.0 || pt.lon !in -180.0..180.0) return null
        return pt
    }

    fun latLonToMgrs(lat: Double, lon: Double): MgrsCoordinate {
        val utm = latLonToUtm(lat, lon)
        val eMeters = floor(utm.easting).toLong().coerceAtLeast(0L)
        val nMeters = floor(utm.northing).toLong().coerceAtLeast(0L)

        val colNum = (eMeters / 100000L).toInt().coerceIn(1, 8)
        val colSet = (utm.zone - 1) % 3
        val colChar = MGRS_COL_CHARS[colSet * 8 + (colNum - 1)]

        val rowOffset = if (utm.zone % 2 == 1) 0 else 5
        val rowIndex = (((nMeters / 100000L).toInt() + rowOffset) % 20 + 20) % 20
        val rowChar = MGRS_ROW_CHARS[rowIndex]
        val squareId = "$colChar$rowChar"

        val eRem = (eMeters % 100000L).toInt()
        val nRem = (nMeters % 100000L).toInt()

        val e5 = String.format(Locale.US, "%05d", eRem)
        val n5 = String.format(Locale.US, "%05d", nRem)

        val gzd = "${utm.zone}${utm.band}"
        val f10 = "$gzd $squareId $e5 $n5"
        val f8 = "$gzd $squareId ${e5.substring(0, 4)} ${n5.substring(0, 4)}"
        val f6 = "$gzd $squareId ${e5.substring(0, 3)} ${n5.substring(0, 3)}"

        return MgrsCoordinate(
            zone = utm.zone,
            band = utm.band,
            squareId = squareId,
            easting = utm.easting,
            northing = utm.northing,
            formatted6 = f6,
            formatted8 = f8,
            formatted10 = f10
        )
    }

    /**
     * Parses MGRS strings such as:
     * "46Q BM 3648 3466", "46QBM3648334663", "45Q XG 123 456", "46R CM 12345 67890"
     */
    fun mgrsToLatLon(mgrsInput: String): LatLon? {
        val compact = mgrsInput.trim().uppercase(Locale.US).replace(Regex("[\\s-]+"), "")
        val regex = Regex("""^(\d{1,2})([C-HJ-NP-X])([A-HJ-NP-Z])([A-HJ-NP-V])(\d*)$""")
        val match = regex.matchEntire(compact) ?: return null

        val zone = match.groupValues[1].toIntOrNull() ?: return null
        if (zone !in 1..60) return null
        val band = match.groupValues[2][0]
        val colChar = match.groupValues[3][0]
        val rowChar = match.groupValues[4][0]
        val digits = match.groupValues[5]

        if (digits.length % 2 != 0 || digits.length > 10) return null

        val colSet = (zone - 1) % 3
        val setCols = MGRS_COL_CHARS.substring(colSet * 8, colSet * 8 + 8)
        val colIdxInSet = setCols.indexOf(colChar)
        if (colIdxInSet < 0) return null
        val easting100k = (colIdxInSet + 1) * 100000.0

        val rowOffset = if (zone % 2 == 1) 0 else 5
        val rowCharIdx = MGRS_ROW_CHARS.indexOf(rowChar)
        if (rowCharIdx < 0) return null
        val rowMod20 = ((rowCharIdx - rowOffset) % 20 + 20) % 20

        val half = digits.length / 2
        val (eLocal, nLocal) = if (half == 0) {
            50000.0 to 50000.0
        } else {
            val scale = 10.0.pow(5 - half)
            val eRaw = digits.substring(0, half).toDouble() * scale + scale * 0.5
            val nRaw = digits.substring(half).toDouble() * scale + scale * 0.5
            eRaw to nRaw
        }
        val easting = easting100k + eLocal

        val bandIdx = MGRS_BANDS.indexOf(band)
        if (bandIdx < 0) return null
        val minBandLat = -80.0 + bandIdx * 8.0
        val maxBandLat = if (band == 'X') 84.0 else minBandLat + 8.0
        val midBandLat = (minBandLat + maxBandLat) / 2.0
        val isNorthern = band >= 'N'

        // Approximate northing at band minimum latitude to pick the right 2,000,000 m cycle
        val approxNorthing = latLonToUtm(midBandLat, (zone - 1) * 6.0 - 180.0 + 3.0).northing
        var bestLatLon: LatLon? = null
        var bestDist = Double.MAX_VALUE
        for (cycle in 0..5) {
            val candidateN = cycle * 2000000.0 + rowMod20 * 100000.0 + nLocal
            val pt = utmToLatLon(zone, isNorthern, easting, candidateN) ?: continue
            val d = abs(candidateN - approxNorthing)
            if (pt.lat in (minBandLat - 1.5)..(maxBandLat + 1.5) && d < bestDist) {
                bestDist = d
                bestLatLon = pt
            }
        }
        return bestLatLon
    }

    // ==================== BTM (EPSG:3106 Gulshan 303) ====================

    private fun geodeticToEcef(latDeg: Double, lonDeg: Double, h: Double, a: Double, e2: Double): Triple<Double, Double, Double> {
        val phi = Math.toRadians(latDeg)
        val lambda = Math.toRadians(lonDeg)
        val sinPhi = sin(phi)
        val cosPhi = cos(phi)
        val n = a / sqrt(1.0 - e2 * sinPhi * sinPhi)
        val x = (n + h) * cosPhi * cos(lambda)
        val y = (n + h) * cosPhi * sin(lambda)
        val z = (n * (1.0 - e2) + h) * sinPhi
        return Triple(x, y, z)
    }

    private fun ecefToGeodetic(x: Double, y: Double, z: Double, a: Double, f: Double): LatLon {
        val e2 = 2.0 * f - f * f
        val b = a * (1.0 - f)
        val ep2 = (a * a - b * b) / (b * b)
        val p = sqrt(x * x + y * y)
        val theta = atan2(z * a, p * b)
        val sinT = sin(theta)
        val cosT = cos(theta)
        val lat = atan2(z + ep2 * b * sinT.pow(3), p - e2 * a * cosT.pow(3))
        val lon = atan2(y, x)
        return LatLon(Math.toDegrees(lat), Math.toDegrees(lon))
    }

    fun latLonToBtm(lat: Double, lon: Double): BtmCoordinate {
        // WGS84 -> ECEF -> subtract Gulshan 303 shift -> Everest 1830 geodetic
        val (xw, yw, zw) = geodeticToEcef(lat, lon, 0.0, WGS84_A, WGS84_E2)
        val evLatLon = ecefToGeodetic(xw - SHIFT_DX, yw - SHIFT_DY, zw - SHIFT_DZ, EV_A, EV_F)
        val (easting, northing) = latLonToTm(
            latDeg = evLatLon.lat,
            lonDeg = evLatLon.lon,
            a = EV_A,
            e2 = EV_E2,
            lon0Deg = BTM_LON0_DEG,
            k0 = BTM_K0,
            falseEasting = BTM_FALSE_EASTING,
            falseNorthing = BTM_FALSE_NORTHING
        )

        val eInt = easting.roundToInt().coerceIn(0, 999999)
        val nInt = northing.roundToInt().coerceIn(0, 999999)
        val e6Str = String.format(Locale.US, "%06d", eInt)
        val n6Str = String.format(Locale.US, "%06d", nInt)

        // Standard 6/8/10-digit BTM grid references drop the 100km leading digit or keep full 6-digit meters:
        // In Bangladesh tactical BTM maps, the 100km digit (e.g. '5' in 542031, '6' in 633452) is followed by 5 digits.
        // We include full 1m meter coordinates and standard 3/4/5-digit sub-100km grid style (or E/N meters).
        val eSub = e6Str.substring(1) // 5 digits within 100km
        val nSub = n6Str.substring(1) // 5 digits within 100km
        val gridSquarePrefix = "${e6Str[0]}${n6Str[0]}"

        return BtmCoordinate(
            easting = easting,
            northing = northing,
            formatted6 = "BTM-$gridSquarePrefix ${eSub.substring(0, 3)} ${nSub.substring(0, 3)}",
            formatted8 = "BTM-$gridSquarePrefix ${eSub.substring(0, 4)} ${nSub.substring(0, 4)}",
            formatted10 = "E $e6Str N $n6Str"
        )
    }

    /**
     * Parses BTM input in multiple formats:
     * - "E 542031 N 633452" or "542031, 633452" or "542031 633452" (full meter Easting/Northing)
     * - "BTM-56 4203 3345" or "BTM-56 420 334" (prefixed 100km pair + 6/8/10-digit grid)
     */
    fun btmToLatLon(btmInput: String): LatLon? {
        val clean = btmInput.trim().uppercase(Locale.US)
        val gridMatch = Regex("""^BTM[-\s]*(\d)(\d)\s+(\d{3,5})\s+(\d{3,5})$""").matchEntire(clean)
        val (easting, northing) = if (gridMatch != null) {
            val eLead = gridMatch.groupValues[1].toDouble() * 100000.0
            val nLead = gridMatch.groupValues[2].toDouble() * 100000.0
            val eDigits = gridMatch.groupValues[3]
            val nDigits = gridMatch.groupValues[4]
            if (eDigits.length != nDigits.length) return null
            val scale = 10.0.pow(5 - eDigits.length)
            val eVal = eLead + eDigits.toDouble() * scale + scale * 0.5
            val nVal = nLead + nDigits.toDouble() * scale + scale * 0.5
            eVal to nVal
        } else {
            val nums = Regex("""-?\d+(?:\.\d+)?""").findAll(clean).mapNotNull { it.value.toDoubleOrNull() }.toList()
            if (nums.size != 2) return null
            nums[0] to nums[1]
        }

        return btmCoordsToLatLon(easting, northing)
    }

    fun btmCoordsToLatLon(easting: Double, northing: Double): LatLon? {
        if (easting !in 100000.0..950000.0 || northing !in -500000.0..1500000.0) return null
        val evLatLon = tmToLatLon(
            easting = easting,
            northing = northing,
            a = EV_A,
            e2 = EV_E2,
            lon0Deg = BTM_LON0_DEG,
            k0 = BTM_K0,
            falseEasting = BTM_FALSE_EASTING,
            falseNorthing = BTM_FALSE_NORTHING
        )
        val (xe, ye, ze) = geodeticToEcef(evLatLon.lat, evLatLon.lon, 0.0, EV_A, EV_E2)
        val wgs = ecefToGeodetic(xe + SHIFT_DX, ye + SHIFT_DY, ze + SHIFT_DZ, WGS84_A, WGS84_F)
        if (wgs.lat !in -90.0..90.0 || wgs.lon !in -180.0..180.0) return null
        return wgs
    }

    fun parseCoordinateByMode(input: String, mode: CoordinateInputMode): LatLon? {
        return when (mode) {
            CoordinateInputMode.DECIMAL -> parseDecimalPair(input)
            CoordinateInputMode.DMS -> parseDms(input)
            CoordinateInputMode.MGRS -> mgrsToLatLon(input)
            CoordinateInputMode.BTM -> btmToLatLon(input)
        }
    }

    fun formatLatLonForMode(latLon: LatLon, mode: CoordinateInputMode): String {
        return when (mode) {
            CoordinateInputMode.DECIMAL -> String.format(Locale.US, "%.6f, %.6f", latLon.lat, latLon.lon)
            CoordinateInputMode.DMS -> formatDmsPair(latLon.lat, latLon.lon)
            CoordinateInputMode.MGRS -> latLonToMgrs(latLon.lat, latLon.lon).formatted8
            CoordinateInputMode.BTM -> latLonToBtm(latLon.lat, latLon.lon).formatted10
        }
    }

    fun parseAnyCoordinate(input: String): LatLon? {
        return mgrsToLatLon(input)
            ?: btmToLatLon(input)
            ?: parseDecimalPair(input)
            ?: parseDms(input)
    }

    // ==================== BD 6-Digit Topo GR & 1:50,000 Map Sheet ====================

    private val SOUTH_ASIA_MILLION_SHEETS: Map<Int, Map<Int, Int>> = mapOf(
        72 to mapOf(32 to 43, 28 to 44, 24 to 45, 20 to 46, 16 to 47, 12 to 48, 8 to 49),
        76 to mapOf(32 to 52, 28 to 53, 24 to 54, 20 to 55, 16 to 56, 12 to 57, 8 to 58),
        80 to mapOf(28 to 62, 24 to 63, 20 to 64, 16 to 65, 12 to 66),
        84 to mapOf(24 to 72, 20 to 73, 16 to 74),
        88 to mapOf(28 to 77, 24 to 78, 20 to 79, 16 to 80),
        92 to mapOf(28 to 82, 24 to 83, 20 to 84, 16 to 85)
    )

    /**
     * 6-digit Bangladesh Topo Grid Reference (rounded to nearest 100 m on BTM / Gulshan 303),
     * e.g., (25.763743333333, 89.217341666666) -> "218495".
     */
    fun latLonToTopoGr6(lat: Double, lon: Double): String {
        val btm = latLonToBtm(lat, lon)
        val eRem = ((btm.easting % 100000.0) + 100000.0) % 100000.0
        val nRem = ((btm.northing % 100000.0) + 100000.0) % 100000.0
        val e3 = (eRem / 100.0).roundToInt() % 1000
        val n3 = (nRem / 100.0).roundToInt() % 1000
        return String.format(Locale.US, "%03d%03d", e3, n3)
    }

    /**
     * Survey of Bangladesh / Survey of India 1:50,000 Topographic Map Sheet index,
     * e.g., (25.763743333333, 89.217341666666) -> "78 G/1", Dhaka -> "79 I/5".
     */
    fun latLonToMapSheet(lat: Double, lon: Double): String {
        val lonBase = (floor(lon / 4.0) * 4.0).toInt()
        val latBase = (floor(lat / 4.0) * 4.0).toInt()
        val millionSheet = SOUTH_ASIA_MILLION_SHEETS[lonBase]?.get(latBase)
            ?: return "Outside BD/SOI Grid"

        val colIdx = floor(lon - lonBase.toDouble()).toInt().coerceIn(0, 3)
        val rowIdx = floor((latBase + 4.0) - lat).toInt().coerceIn(0, 3)
        val degreeLetter = ('A'.code + colIdx * 4 + rowIdx).toChar()

        val degLonBase = lonBase.toDouble() + colIdx.toDouble()
        val degLatTop = (latBase + 4.0) - rowIdx.toDouble()
        val subCol = floor((lon - degLonBase) * 4.0).toInt().coerceIn(0, 3)
        val subRow = floor((degLatTop - lat) * 4.0).toInt().coerceIn(0, 3)
        val sheetNum = subCol * 4 + subRow + 1

        return "$millionSheet $degreeLetter/$sheetNum"
    }

    /**
     * Returns SW and NE corners of a 1:50,000 Survey of Bangladesh / SOI sheet such as "78 G/1" or "79 I/5".
     */
    fun mapSheetBounds(mapSheet: String): Pair<LatLon, LatLon>? {
        val match = Regex("""^\s*(\d{2})\s*([A-Pa-p])\s*[/\-\s]?\s*(\d{1,2})\s*$""")
            .matchEntire(mapSheet.trim()) ?: return null

        val millionSheet = match.groupValues[1].toIntOrNull() ?: return null
        val letter = match.groupValues[2].uppercase(Locale.US)[0]
        val sheetNum = match.groupValues[3].toIntOrNull() ?: return null
        if (sheetNum !in 1..16) return null

        var foundBase: Pair<Int, Int>? = null
        for ((lonBase, latMap) in SOUTH_ASIA_MILLION_SHEETS) {
            for ((latBase, sheetId) in latMap) {
                if (sheetId == millionSheet) {
                    foundBase = lonBase to latBase
                    break
                }
            }
            if (foundBase != null) break
        }
        val (lonBase, latBase) = foundBase ?: return null

        val letterIdx = letter.code - 'A'.code
        val colIdx = letterIdx / 4
        val rowIdx = letterIdx % 4

        val degLonBase = lonBase.toDouble() + colIdx.toDouble()
        val degLatTop = (latBase + 4.0) - rowIdx.toDouble()

        val s = sheetNum - 1
        val subCol = s / 4
        val subRow = s % 4

        val lonMin = degLonBase + subCol * 0.25
        val lonMax = lonMin + 0.25
        val latMax = degLatTop - subRow * 0.25
        val latMin = latMax - 0.25

        return LatLon(latMin, lonMin) to LatLon(latMax, lonMax)
    }

    /**
     * Converts a 1:50,000 Map Sheet + 4/6/8/10-digit BD Topo GR back to WGS84 LatLon.
     * Example: ("78 G/1", "218495") -> ~(25.763743, 89.217342).
     */
    fun mapSheetAndGrToLatLon(mapSheet: String, grInput: String): LatLon? {
        val trimmedGr = grInput.trim()
        if (!Regex("""^[\d\s]+$""").matches(trimmedGr)) return null
        val digits = trimmedGr.replace(Regex("\\s+"), "")
        if (digits.length !in listOf(4, 6, 8, 10)) return null

        val (sw, ne) = mapSheetBounds(mapSheet) ?: return null
        val centerLat = (sw.lat + ne.lat) / 2.0
        val centerLon = (sw.lon + ne.lon) / 2.0
        val centerBtm = latLonToBtm(centerLat, centerLon)

        val half = digits.length / 2
        val scale = 10.0.pow(5 - half)
        val eSub = digits.substring(0, half).toDouble() * scale
        val nSub = digits.substring(half).toDouble() * scale

        val eLead = floor((centerBtm.easting - eSub) / 100000.0 + 0.5) * 100000.0
        val nLead = floor((centerBtm.northing - nSub) / 100000.0 + 0.5) * 100000.0

        return btmCoordsToLatLon(eLead + eSub, nLead + nSub)
    }
}
