package com.example.geodesy

enum class CoordinateInputMode(val label: String, val shortLabel: String) {
    DECIMAL("Decimal (DD)", "DD"),
    DMS("Deg Min Sec", "DMS"),
    MGRS("MGRS / UTM", "MGRS"),
    BTM("BTM (BD Grid)", "BTM")
}

data class LatLon(
    val lat: Double,
    val lon: Double
)

data class DmsCoordinate(
    val degrees: Int,
    val minutes: Int,
    val seconds: Double,
    val hemisphere: Char
) {
    fun format(): String =
        "%d° %02d' %05.2f\" %c".format(java.util.Locale.US, degrees, minutes, seconds, hemisphere)
}

data class UtmCoordinate(
    val zone: Int,
    val band: Char,
    val isNorthern: Boolean,
    val easting: Double,
    val northing: Double
)

data class MgrsCoordinate(
    val zone: Int,
    val band: Char,
    val squareId: String,
    val easting: Double,
    val northing: Double,
    val formatted6: String,
    val formatted8: String,
    val formatted10: String
)

data class BtmCoordinate(
    val easting: Double,
    val northing: Double,
    val formatted6: String,
    val formatted8: String,
    val formatted10: String
)

data class LinkCalculationResult(
    val distanceMeters: Double,
    val distanceKm: Double,
    val distanceMiles: Double,
    val haversineMeters: Double,
    val forwardBearingDeg: Double,
    val forwardBearingMils: Double,
    val backBearingDeg: Double,
    val backBearingMils: Double,
    val midpoint: LatLon,
    val midpointMgrs8: String,
    val midpointBtm8: String
)

object BangladeshBounds {
    const val LAT_MIN = 20.34
    const val LAT_MAX = 26.64
    const val LON_MIN = 88.01
    const val LON_MAX = 92.68

    fun isWithinBangladesh(lat: Double, lon: Double): Boolean =
        lat in LAT_MIN..LAT_MAX && lon in LON_MIN..LON_MAX
}
