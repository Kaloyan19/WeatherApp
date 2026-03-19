package com.example.weatherapp

import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.weatherapp.api.RetrofitInstance
import com.example.weatherapp.database.WeatherDatabase
import com.example.weatherapp.model.FavoriteCity
import com.example.weatherapp.model.WeatherResponse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import com.example.weatherapp.model.ForecastItem
import com.example.weatherapp.model.MainData

sealed class WeatherState {
    object Initial : WeatherState()
    object Loading : WeatherState()
    data class Success(val weather: WeatherResponse) : WeatherState()
    data class Error(val message: String) : WeatherState()
}

class WeatherViewModel : ViewModel() {
    private val apiKey = "4318123ec873ad5711cd15ede41e3dfa"

    private val _weatherState = MutableStateFlow<WeatherState>(WeatherState.Initial)
    val weatherState: StateFlow<WeatherState> = _weatherState.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _favorites = MutableStateFlow<List<FavoriteCity>>(emptyList())
    val favorites: StateFlow<List<FavoriteCity>> = _favorites.asStateFlow()

    private val _isFavorite = MutableStateFlow(false)
    val isFavorite: StateFlow<Boolean> = _isFavorite.asStateFlow()

    private val _favoritesWeather = MutableStateFlow<Map<String, WeatherResponse>>(emptyMap())
    val favoritesWeather: StateFlow<Map<String, WeatherResponse>> = _favoritesWeather.asStateFlow()

    private val _forecast = MutableStateFlow<List<ForecastItem>>(emptyList())
    val forecast: StateFlow<List<ForecastItem>> = _forecast.asStateFlow()

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun searchWeather() {
        val city = _searchQuery.value
        if (city.isBlank()) return
        _weatherState.value = WeatherState.Loading
        viewModelScope.launch {
            try {
                val response = RetrofitInstance.api.getWeatherByCity(
                    cityName = city,
                    apiKey = apiKey
                )
                println("🔥 API RESPONSE: ${response.weather[0].icon}")
                _weatherState.value = WeatherState.Success(response)
                loadForecast(city)
            } catch (e: Exception) {
                _weatherState.value = WeatherState.Error("City not found or network error")
            }
        }
    }

    fun loadFavorites(context: Context) {
        viewModelScope.launch {
            val db = WeatherDatabase.getInstance(context)
            db.favoriteCityDao().getAllFavorites()
                .onStart { println("Loading favorites...") }
                .catch { e -> println("Error loading favorites: ${e.message}") }
                .collect { favoritesList ->
                    _favorites.value = favoritesList
                    println("Loaded ${favoritesList.size} favorites")
                }
        }
    }

    fun loadFavoritesWeather(context: Context) {
        viewModelScope.launch {
            val favoritesList = _favorites.value
            val weatherMap = mutableMapOf<String, WeatherResponse>()
            favoritesList.forEach { city ->
                try {
                    val response = RetrofitInstance.api.getWeatherByCity(
                        cityName = city.cityName,
                        apiKey = apiKey
                    )
                    weatherMap[city.cityName] = response
                } catch (e: Exception) {
                    println("Failed to load weather for ${city.cityName}")
                }
            }
            _favoritesWeather.value = weatherMap
        }
    }

    fun addToFavorites(context: Context) {
        val currentCity = (_weatherState.value as? WeatherState.Success)?.weather?.name ?: return
        val searchCity = _searchQuery.value
        val cityToSave = if (currentCity.isNotBlank()) currentCity else searchCity
        viewModelScope.launch {
            val db = WeatherDatabase.getInstance(context)
            val existing = db.favoriteCityDao().getCityByName(cityToSave)
            if (existing == null) {
                val favorite = FavoriteCity(cityName = cityToSave)
                db.favoriteCityDao().insert(favorite)
                _isFavorite.value = true
                println("Added to favorites: $cityToSave")
                loadFavorites(context)
            } else {
                println("City already in favorites")
            }
        }
    }

    fun removeFromFavorites(context: Context, cityName: String) {
        viewModelScope.launch {
            val db = WeatherDatabase.getInstance(context)
            val existing = db.favoriteCityDao().getCityByName(cityName)
            if (existing != null) {
                db.favoriteCityDao().delete(existing)
                _isFavorite.value = false
                loadFavorites(context)
                println("🗑️ Removed from favorites: $cityName")
            }
        }
    }

    fun checkIfFavorite(context: Context, cityName: String) {
        viewModelScope.launch {
            val db = WeatherDatabase.getInstance(context)
            val existing = db.favoriteCityDao().getCityByName(cityName)
            _isFavorite.value = existing != null
        }
    }

    fun getWeatherByCurrentLocation(context: Context) {
        if (ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.ACCESS_FINE_LOCATION
            )
            != PackageManager.PERMISSION_GRANTED
        ) {
            _weatherState.value = WeatherState.Error("Location permission not granted")
            return
        }

        viewModelScope.launch {
            try {
                val locationManager =
                    context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
                val location = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    ?: locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)

                if (location != null) {
                    _weatherState.value = WeatherState.Loading
                    val response = RetrofitInstance.api.getWeatherByLocation(
                        lat = location.latitude,
                        lon = location.longitude,
                        apiKey = apiKey
                    )
                    _weatherState.value = WeatherState.Success(response)
                    loadForecast(response.name)
                    updateSearchQuery(response.name)  // auto-fill city name
                } else {
                    _weatherState.value = WeatherState.Error("Location not available")
                }
            } catch (e: Exception) {
                _weatherState.value = WeatherState.Error("Could not get location weather")
            }
        }
    }

    fun loadForecast(cityName: String) {
        viewModelScope.launch {
            try {
                val response = RetrofitInstance.api.getForecastByCity(cityName, apiKey)
                val dailyForecast = mutableListOf<ForecastItem>()

                for (i in 0..32 step 8) {
                    val dayItems = response.list.subList(i, i + 8)
                    val minTemp = dayItems.minOf { it.main.temp }
                    val maxTemp = dayItems.maxOf { it.main.temp }

                    dailyForecast.add(
                        ForecastItem(
                            dt = dayItems[0].dt,
                            main = MainData(
                                temp = (minTemp + maxTemp) / 2.0,  // average for internal use
                                feels_like = dayItems[0].main.feels_like,
                                humidity = dayItems[0].main.humidity
                            ),
                            weather = dayItems[0].weather   // day-time icon (always colored)
                        )
                    )
                }
                _forecast.value = dailyForecast
            } catch (e: Exception) {
                println("Forecast error: ${e.message}")
            }
        }
    }
}