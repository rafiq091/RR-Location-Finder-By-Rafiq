package com.example.data

import kotlinx.coroutines.flow.Flow

class StationRepository(private val dao: StationProfileDao) {
    val stations: Flow<List<StationProfileEntity>> = dao.getAllStations()

    suspend fun saveStation(
        name: String,
        latitude: Double,
        longitude: Double,
        elevationMeters: Double? = null,
        notes: String = ""
    ) {
        dao.insertStation(
            StationProfileEntity(
                name = name.trim(),
                latitude = latitude,
                longitude = longitude,
                elevationMeters = elevationMeters,
                notes = notes.trim()
            )
        )
    }

    suspend fun deleteStation(id: Long) {
        dao.deleteStationById(id)
    }
}
