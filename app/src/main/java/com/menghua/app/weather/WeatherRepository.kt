package com.menghua.app.weather

import android.content.Context
import android.location.Geocoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class WeatherInfo(
    val city: String,
    val condition: String,
    val minTemp: Int,
    val maxTemp: Int,
    val humidity: Int?,
    val sunrise: String?,
    val air: String?,
    val advice: String
)

object WeatherRepository {

    suspend fun fetch(context: Context): WeatherInfo? = withContext(Dispatchers.IO) {
        runCatching { fetchBlocking(context) }.getOrNull()
    }

    private fun fetchBlocking(context: Context): WeatherInfo? {
        val ip = JSONObject(httpGet("https://ipwho.is/"))
        if (!ip.optBoolean("success", false)) return null
        val lat = ip.optDouble("latitude", Double.NaN)
        val lon = ip.optDouble("longitude", Double.NaN)
        if (lat.isNaN() || lon.isNaN()) return null

        val fallbackCity = ip.optString("city").trim()
        val city = resolveCity(context, lat, lon, fallbackCity.ifBlank { "本地" })

        val weatherUrl = "https://api.open-meteo.com/v1/forecast" +
            "?latitude=$lat&longitude=$lon" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise" +
            "&current=relative_humidity_2m&timezone=auto&forecast_days=2"
        val weather = JSONObject(httpGet(weatherUrl))
        val daily = weather.optJSONObject("daily") ?: return null
        val idx = 1 // 明天
        val code = daily.optJSONArray("weather_code")?.optInt(idx, -1) ?: -1
        val minTemp = daily.optJSONArray("temperature_2m_min")?.optDouble(idx, Double.NaN)
            ?.takeIf { !it.isNaN() }?.toInt() ?: return null
        val maxTemp = daily.optJSONArray("temperature_2m_max")?.optDouble(idx, Double.NaN)
            ?.takeIf { !it.isNaN() }?.toInt() ?: minTemp
        val humidity = weather.optJSONObject("current")?.optInt("relative_humidity_2m", -1)
            ?.takeIf { it >= 0 }
        val sunriseRaw = daily.optJSONArray("sunrise")?.optString(idx).orEmpty()
        val sunrise = sunriseRaw.substringAfter('T', "").takeIf { it.length >= 5 }?.take(5)

        val air = runCatching {
            val aq = JSONObject(httpGet(
                "https://air-quality-api.open-meteo.com/v1/air-quality" +
                    "?latitude=$lat&longitude=$lon&current=european_aqi&timezone=auto"
            ))
            val aqi = aq.optJSONObject("current")?.optInt("european_aqi", -1) ?: -1
            if (aqi < 0) null else airLabel(aqi)
        }.getOrNull()

        val condition = conditionLabel(code)
        return WeatherInfo(
            city = city,
            condition = condition,
            minTemp = minTemp,
            maxTemp = maxTemp,
            humidity = humidity,
            sunrise = sunrise,
            air = air,
            advice = adviceFor(code, minTemp, maxTemp)
        )
    }

    private fun resolveCity(context: Context, lat: Double, lon: Double, fallback: String): String {
        if (!Geocoder.isPresent()) return fallback
        val address = runCatching {
            @Suppress("DEPRECATION")
            Geocoder(context, Locale.CHINA).getFromLocation(lat, lon, 1)?.firstOrNull()
        }.getOrNull() ?: return fallback
        val name = address.locality ?: address.subAdminArea ?: address.adminArea
        return name?.trim()?.removeSuffix("市")?.takeIf { it.isNotBlank() } ?: fallback
    }

    private fun conditionLabel(code: Int): String = when (code) {
        0 -> "晴"
        1 -> "晴间多云"
        2 -> "多云"
        3 -> "阴"
        45, 48 -> "有雾"
        51, 53, 55 -> "毛毛雨"
        56, 57 -> "冻雨"
        61, 63, 65 -> "有雨"
        66, 67 -> "冻雨"
        71, 73, 75 -> "有雪"
        77 -> "雪粒"
        80, 81, 82 -> "阵雨"
        85, 86 -> "阵雪"
        95 -> "雷阵雨"
        96, 99 -> "雷暴冰雹"
        else -> "多云"
    }

    private fun adviceFor(code: Int, min: Int, max: Int): String {
        val rain = code in 51..67 || code in 80..82 || code in 95..99
        val snow = code in 71..77 || code in 85..86
        return when {
            snow -> "羽绒服加保暖内搭，路面湿滑慢一点"
            max <= 9 -> "厚外套加毛衣，早晚注意保暖"
            rain -> "薄毛衣加防风外套，记得带伞"
            min <= 12 -> "薄毛衣加外套，早晚加一条围巾"
            max >= 24 -> "长袖或薄衬衫，中午可减一件"
            else -> "薄毛衣加外套，早晚加一件"
        }
    }

    private fun airLabel(aqi: Int): String = when {
        aqi <= 20 -> "优"
        aqi <= 40 -> "良"
        aqi <= 60 -> "中等"
        aqi <= 80 -> "较差"
        else -> "差"
    }

    private fun httpGet(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 8_000
            setRequestProperty("User-Agent", "Menghua/1.5.5 Android")
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        } finally {
            conn.disconnect()
        }
    }
}
