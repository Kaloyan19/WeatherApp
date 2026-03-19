package com.example.weatherapp.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import com.example.weatherapp.model.FavoriteCity
import kotlinx.coroutines.flow.Flow

@Dao
interface FavoriteCityDao {

    @Insert
    suspend fun insert(city: FavoriteCity)

    @Delete
    suspend fun delete(city: FavoriteCity)

    @Query("SELECT * FROM favorite_cities ORDER BY lastSearched DESC")
    fun getAllFavorites(): Flow<List<FavoriteCity>>

    @Query("SELECT * FROM favorite_cities WHERE cityName = :cityName")
    suspend fun getCityByName(cityName: String): FavoriteCity?
}