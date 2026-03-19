package com.example.weatherapp.model

data class WeatherResponse(
    val name: String,
    val main: MainData,
    val weather: List<Weather>,
    val wind: WindData
)

data class MainData(
    val temp: Double,
    val feels_like: Double,
    val humidity: Int
)

data class Weather(
    val description: String,
    val icon: String
)

data class WindData(
    val speed: Double
)

data class ForecastResponse(
    val list: List<ForecastItem>
)

data class ForecastItem(
    val dt: Long,
    val main: MainData,
    val weather: List<Weather>
)