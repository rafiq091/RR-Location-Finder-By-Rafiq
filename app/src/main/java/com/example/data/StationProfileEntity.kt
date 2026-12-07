package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "station_profiles")
data class StationProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val elevationMeters: Double? = null,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
