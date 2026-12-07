package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface StationProfileDao {
    @Query("SELECT * FROM station_profiles ORDER BY createdAt DESC")
    fun getAllStations(): Flow<List<StationProfileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStation(station: StationProfileEntity)

    @Query("DELETE FROM station_profiles WHERE id = :id")
    suspend fun deleteStationById(id: Long)
}
