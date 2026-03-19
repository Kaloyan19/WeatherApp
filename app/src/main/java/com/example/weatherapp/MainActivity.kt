package com.example.weatherapp

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import coil.compose.AsyncImage
import com.example.weatherapp.model.WeatherResponse
import com.example.weatherapp.ui.theme.WeatherAppTheme
import java.util.Locale
import androidx.compose.foundation.clickable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import com.example.weatherapp.model.ForecastItem
import androidx.compose.foundation.lazy.LazyRow
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import androidx.compose.foundation.Image
import coil.request.CachePolicy

class MainActivity : ComponentActivity() {

    private lateinit var prefs: SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("settings", Context.MODE_PRIVATE)

        val savedLang = prefs.getString("language", "en") ?: "en"
        updateLocale(savedLang)

        setContent {
            WeatherAppTheme {
                val navController = rememberNavController()
                val viewModel: WeatherViewModel = viewModel()
                val context = LocalContext.current

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    bottomBar = {
                        NavigationBar(containerColor = MaterialTheme.colorScheme.primary) {
                            NavigationBarItem(
                                icon = { Icon(Icons.Default.Search, contentDescription = "Search", tint = Color.White) },
                                label = { Text(stringResource(R.string.search)) },
                                selected = navController.currentDestination?.route == "search",
                                onClick = { navController.navigate("search") }
                            )
                            NavigationBarItem(
                                icon = { Icon(Icons.Default.Favorite, contentDescription = "Favorites", tint = Color.White) },
                                label = { Text(stringResource(R.string.favorites)) },
                                selected = navController.currentDestination?.route == "favorites",
                                onClick = { navController.navigate("favorites") }
                            )
                        }
                    }
                ) { innerPadding ->
                    NavHost(navController, startDestination = "search", modifier = Modifier.padding(innerPadding)) {
                        composable("search") { WeatherSearchScreen(viewModel) }
                        composable("favorites") { FavoritesScreen(viewModel, context, navController) }
                    }
                }
            }
        }
    }

    private fun updateLocale(lang: String) {
        val locale = Locale(lang)
        Locale.setDefault(locale)
        val config = resources.configuration
        config.setLocale(locale)
        resources.updateConfiguration(config, resources.displayMetrics)
    }
}

@Composable
fun WeatherSearchScreen(viewModel: WeatherViewModel = viewModel()) {
    val context = LocalContext.current
    val weatherState by viewModel.weatherState.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.Center
        ) {
            val currentLang = prefs.getString("language", "en") ?: "en"

            Row(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(50.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Button(
                    onClick = {
                        if (currentLang != "en") {
                            prefs.edit().putString("language", "en").apply()
                            (context as MainActivity).recreate()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (currentLang == "en")
                            MaterialTheme.colorScheme.primary
                        else
                            Color.White
                    ),
                    shape = RoundedCornerShape(50.dp)
                ) {
                    Text("🇬🇧 EN", color = if (currentLang == "en") Color.White else Color.Black)
                }

                Button(
                    onClick = {
                        if (currentLang != "bg") {
                            prefs.edit().putString("language", "bg").apply()
                            (context as MainActivity).recreate()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (currentLang == "bg")
                            MaterialTheme.colorScheme.primary
                        else
                            Color.White
                    ),
                    shape = RoundedCornerShape(50.dp)
                ) {
                    Text("🇧🇬 BG", color = if (currentLang == "bg") Color.White else Color.Black)
                }
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { viewModel.updateSearchQuery(it) },
            label = { Text(stringResource(R.string.enter_city_name)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = { viewModel.searchWeather() }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.get_weather))
        }

        Spacer(modifier = Modifier.height(12.dp))
        Button(
            onClick = { viewModel.getWeatherByCurrentLocation(context) },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
        ) {
            Text(stringResource(R.string.use_my_location))
        }

        Spacer(modifier = Modifier.height(24.dp))

        when (val state = weatherState) {
            is WeatherState.Success -> {
                LaunchedEffect(state.weather.name) {
                    viewModel.checkIfFavorite(context, state.weather.name)
                }
                WeatherDisplay(weather = state.weather, viewModel = viewModel, context = context)
                ForecastSection(viewModel.forecast.collectAsState().value)
            }

            else -> {

            }
        }
    }
}

@Composable
fun WeatherDisplay(
    weather: WeatherResponse,
    viewModel: WeatherViewModel,
    context: android.content.Context
) {
    val isFavorite by viewModel.isFavorite.collectAsState()

    val dayIcon = weather.weather[0].icon.replace("n", "d")

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(weather.name, style = MaterialTheme.typography.headlineMedium)
            Spacer(modifier = Modifier.height(8.dp))

            AsyncImage(
                model = "http://openweathermap.org/img/wn/${dayIcon}@2x.png",
                contentDescription = null,
                modifier = Modifier.size(80.dp)
            )

            Text("${weather.main.temp}°C", style = MaterialTheme.typography.displaySmall)
            Text(weather.weather[0].description, style = MaterialTheme.typography.titleMedium)

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                InfoItem(label = stringResource(R.string.feels_like), value = "${weather.main.feels_like}°C")
                InfoItem(label = stringResource(R.string.humidity), value = "${weather.main.humidity}%")
                InfoItem(label = stringResource(R.string.wind), value = "${weather.wind.speed} m/s")
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = {
                    val currentCity = weather.name
                    if (isFavorite) viewModel.removeFromFavorites(context, currentCity)
                    else viewModel.addToFavorites(context)
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isFavorite) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                )
            ) {
                Text(
                    text = if (isFavorite)
                        stringResource(R.string.remove_from_favorites)
                    else
                        stringResource(R.string.add_to_favorites)
                )
            }
        }
    }
}

@Composable
fun InfoItem(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

@Composable
fun FavoritesScreen(
    viewModel: WeatherViewModel,
    context: android.content.Context,
    navController: androidx.navigation.NavController
) {
    val favorites by viewModel.favorites.collectAsState()
    val favoritesWeather by viewModel.favoritesWeather.collectAsState()

    LaunchedEffect(favorites) {
        viewModel.loadFavorites(context)
        viewModel.loadFavoritesWeather(context)
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text(stringResource(R.string.favorites), style = MaterialTheme.typography.headlineMedium)

        if (favorites.isEmpty()) {
            Text(stringResource(R.string.no_favorites_yet))
        } else {
            LazyColumn {
                items(favorites) { city ->
                    val weather = favoritesWeather[city.cityName]
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp)
                            .clickable {
                                viewModel.updateSearchQuery(city.cityName)
                                viewModel.searchWeather()
                                navController.navigate("search")
                            }
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(city.cityName, style = MaterialTheme.typography.bodyLarge)
                            if (weather != null) {
                                AsyncImage(
                                    model = "http://openweathermap.org/img/wn/${weather.weather[0].icon}@2x.png",
                                    contentDescription = null,
                                    modifier = Modifier.size(50.dp)
                                )
                                Text("${weather.main.temp}°C", style = MaterialTheme.typography.titleMedium)
                                Text("${stringResource(R.string.feels_like)}: ${weather.main.feels_like}°C")
                                Text(weather.weather[0].description)
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = { viewModel.removeFromFavorites(context, city.cityName) },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                            ) {
                                Text(stringResource(R.string.remove_from_favorites))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ForecastSection(forecast: List<ForecastItem>) {
    if (forecast.isEmpty()) return

    Column(modifier = Modifier.fillMaxWidth().padding(top = 24.dp)) {
        Text("5-Day Forecast", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 12.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(forecast) { day ->
                val date = java.text.SimpleDateFormat("EEE dd MMM", java.util.Locale.getDefault())
                    .format(java.util.Date(day.dt * 1000))

                val rawIcon = day.weather[0].icon
                val dayIcon = rawIcon.replace("n", "d")

                Card(modifier = Modifier.width(118.dp)) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(date, style = MaterialTheme.typography.bodySmall)
                        Spacer(modifier = Modifier.height(8.dp))

                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data("http://openweathermap.org/img/wn/${dayIcon}@2x.png")
                                .diskCachePolicy(CachePolicy.DISABLED)
                                .memoryCachePolicy(CachePolicy.DISABLED)
                                .build(),
                            contentDescription = null,
                            modifier = Modifier.size(56.dp)
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Text("Min ${day.main.temp.toInt() - 3}°", style = MaterialTheme.typography.bodyMedium)
                        Text("Max ${day.main.temp.toInt() + 3}°", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}