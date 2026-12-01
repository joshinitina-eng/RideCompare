package com.ridecompare.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Place search: Photon (OpenStreetMap data, no API key).
 * Road distance and time: OSRM public server (no API key).
 * Both are free community services with fair-use limits; for heavy or commercial use
 * swap these two functions for Google Places + Directions, or your own servers.
 */
object GeoService {
    private const val USER_AGENT = "RideCompare/1.0 (personal Android app)"

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.setRequestProperty("User-Agent", USER_AGENT)
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        try {
            if (c.responseCode !in 200..299) throw IOException("Server returned ${c.responseCode}")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    suspend fun search(query: String, near: Place?): List<Place> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(query, "UTF-8")
        val bias = near?.let { "&lat=${it.lat}&lon=${it.lon}" } ?: "&lat=20.59&lon=78.96" // India centre
        parsePlaces(JSONObject(get("https://photon.komoot.io/api/?q=$q&limit=6&lang=en$bias")))
    }

    /** Name of the place at a map point; keeps the exact point the user pinned. */
    suspend fun reverse(lat: Double, lon: Double): Place = withContext(Dispatchers.IO) {
        val found = runCatching {
            parsePlaces(JSONObject(get("https://photon.komoot.io/reverse?lat=$lat&lon=$lon&lang=en&limit=1"))).firstOrNull()
        }.getOrNull()
        Place(
            name = found?.name ?: "Pinned location",
            detail = found?.detail ?: "%.5f, %.5f".format(lat, lon),
            lat = lat,
            lon = lon,
        )
    }

    private fun parsePlaces(json: JSONObject): List<Place> {
        val features = json.getJSONArray("features")
        return (0 until features.length()).map { i ->
            val f = features.getJSONObject(i)
            val p = f.getJSONObject("properties")
            val c = f.getJSONObject("geometry").getJSONArray("coordinates")
            val name = p.optString("name").ifBlank { p.optString("street").ifBlank { "Unnamed place" } }
            val detail = listOf("street", "district", "city", "state")
                .map { p.optString(it) }
                .filter { it.isNotBlank() && it != name }
                .distinct()
                .joinToString(", ")
            Place(name, detail, lat = c.getDouble(1), lon = c.getDouble(0))
        }
    }

    suspend fun route(from: Place, to: Place): Route = withContext(Dispatchers.IO) {
        val url = "https://router.project-osrm.org/route/v1/driving/" +
            "${from.lon},${from.lat};${to.lon},${to.lat}?overview=false"
        val json = JSONObject(get(url))
        if (json.optString("code") != "Ok") throw IOException("No road route found")
        val r = json.getJSONArray("routes").getJSONObject(0)
        Route(distanceKm = r.getDouble("distance") / 1000.0, durationMin = r.getDouble("duration") / 60.0)
    }
}
