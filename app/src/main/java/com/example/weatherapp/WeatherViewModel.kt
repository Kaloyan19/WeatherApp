package com.example.weatherapp

import android.content.Context
import android.content.pm.PackageManager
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
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import android.location.Location
import com.google.android.gms.location.CurrentLocationRequest
import kotlinx.coroutines.Dispatchers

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

    private val cityTranslations = mapOf(
        "София"   to "Sofia",
        "Пловдив" to "Plovdiv",
        "Варна"   to "Varna",
        "Бургас"  to "Burgas",
        "Русе"    to "Ruse"
    )

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun searchWeather() {
        val query = searchQuery.value.trim()
        val englishQuery = cityTranslations[query.lowercase()] ?: query
        viewModelScope.launch {
            try {
                _weatherState.value = WeatherState.Loading
                val response = RetrofitInstance.api.getWeatherByCity(englishQuery, apiKey)
                _weatherState.value = WeatherState.Success(response)
                updateSearchQuery(response.name)
                loadForecast(englishQuery)
            } catch (e: Exception) {
                _weatherState.value = WeatherState.Error("City not found")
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
        println("loadFavoritesWeather START - thread: ${Thread.currentThread().name}")
        viewModelScope.launch(Dispatchers.IO) {
            println("loadFavoritesWeather INSIDE COROUTINE - thread: ${Thread.currentThread().name}")
            val favoritesList = _favorites.value
            println("favorites count: ${favoritesList.size}")
            if (favoritesList.isEmpty()) {
                println("Empty list, returning")
                return@launch
            }

            val weatherMap = mutableMapOf<String, WeatherResponse>()
            favoritesList.forEach { city ->
                println("Fetching weather for: ${city.cityName}")
                try {
                    val response = RetrofitInstance.api.getWeatherByCity(
                        cityName = city.cityName,
                        apiKey = apiKey
                    )
                    weatherMap[city.cityName] = response
                    println("Got weather for: ${city.cityName}")
                } catch (e: Exception) {
                    println("Failed for ${city.cityName}: ${e.message}")
                }
            }
            println("loadFavoritesWeather DONE - updating state")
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
                println("Removed from favorites: $cityName")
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
        println("USE MY LOCATION BUTTON PRESSED")

        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED) {
            println("Permission NOT granted")
            _weatherState.value = WeatherState.Error("Location permission not granted")
            return
        }
        println("Permission granted")

        _weatherState.value = WeatherState.Loading

        val fusedClient = LocationServices.getFusedLocationProviderClient(context)

        fusedClient.lastLocation
            .addOnSuccessListener { location: Location? ->
                if (location != null) {
                    println("Got cached location: ${location.latitude}, ${location.longitude}")
                    viewModelScope.launch { fetchWeatherForLocation(location) }
                } else {
                    println("No cached location, requesting fresh fix...")
                    val request = CurrentLocationRequest.Builder()
                        .setDurationMillis(10_000)
                        .setMaxUpdateAgeMillis(60_000)
                        .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
                        .build()

                    fusedClient.getCurrentLocation(request, null)
                        .addOnSuccessListener { freshLocation: Location? ->
                            if (freshLocation != null) {
                                viewModelScope.launch { fetchWeatherForLocation(freshLocation) }
                            } else {
                                _weatherState.value = WeatherState.Error("Could not determine location")
                            }
                        }
                        .addOnFailureListener {
                            _weatherState.value = WeatherState.Error("Could not determine location")
                        }
                }
            }
            .addOnFailureListener {
                _weatherState.value = WeatherState.Error("Could not determine location")
            }
    }

    private suspend fun fetchWeatherForLocation(location: Location) {
        try {
            val response = RetrofitInstance.api.getWeatherByLocation(
                lat = location.latitude,
                lon = location.longitude,
                apiKey = apiKey
            )
            _weatherState.value = WeatherState.Success(response)
            updateSearchQuery(response.name)
            loadForecast(response.name)
        } catch (e: Exception) {
            println("Weather fetch failed: ${e.message}")
            _weatherState.value = WeatherState.Error("Could not load weather for your location")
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
                                temp = (minTemp + maxTemp) / 2.0,
                                feels_like = dayItems[0].main.feels_like,
                                humidity = dayItems[0].main.humidity
                            ),
                            weather = dayItems[0].weather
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