package com.ridecompare.app

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.cancellation.CancellationException

enum class Field { PICKUP, DROP }

data class Trip(val from: Place, val to: Place)

class CompareViewModel(app: Application) : AndroidViewModel(app) {
    private val providers: List<Provider> = RateCards.load(app)
    private val prefs = app.getSharedPreferences("ridecompare", Context.MODE_PRIVATE)
    private val calibration = Calibration(app)

    var pickupText by mutableStateOf("")
        private set
    var dropText by mutableStateOf("")
        private set
    var pickup by mutableStateOf<Place?>(null)
        private set
    var drop by mutableStateOf<Place?>(null)
        private set
    var activeField by mutableStateOf<Field?>(null)
        private set
    var suggestions by mutableStateOf<List<Place>>(emptyList())
        private set
    var searching by mutableStateOf(false)
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
    var route by mutableStateOf<Route?>(null)
        private set
    var results by mutableStateOf<Map<Category, List<FareQuote>>>(emptyMap())
        private set
    var notInstalled by mutableStateOf<List<Provider>>(emptyList())
        private set
    var selected by mutableStateOf(Category.AUTO)
    var recent by mutableStateOf(loadRecent())
        private set
    /** Each ride app with its installed package name, or null when it isn't on the phone. */
    var apps by mutableStateOf<List<Pair<Provider, String?>>>(emptyList())
        private set

    /** The app the user opened from the results; asked about when they come back. */
    var askFareFor by mutableStateOf<FareQuote?>(null)
        private set
    private var pending: FareQuote? = null
    private var leftApp = false

    private var searchJob: Job? = null

    // ----- choosing the drop on a map -----
    var mapOpen by mutableStateOf(false)
        private set
    /** The place under the map pin (null while its name is being looked up). */
    var mapPlace by mutableStateOf<Place?>(null)
        private set
    private var mapJob: Job? = null

    fun openMap() {
        mapPlace = null
        suggestions = emptyList()
        activeField = null
        mapOpen = true
    }

    fun closeMap() {
        mapJob?.cancel()
        mapOpen = false
    }

    fun onMapMoved(lat: Double, lon: Double) {
        mapJob?.cancel()
        mapPlace = null
        mapJob = viewModelScope.launch {
            mapPlace = GeoService.reverse(lat, lon)
        }
    }

    fun setDropFromMap() {
        val place = mapPlace ?: return
        drop = place
        dropText = place.name
        closeMap()
        if (pickup != null || pickupText.isNotBlank()) compare()
    }

    init {
        refreshApps()
    }

    fun refreshApps() {
        val installed = RideApps.installedApps(getApplication())
        apps = providers.map { it to RideApps.findPackage(it, installed) }
    }

    fun onTextChange(field: Field, text: String) {
        if (field == Field.PICKUP) { pickupText = text; pickup = null } else { dropText = text; drop = null }
        activeField = field
        results = emptyMap()
        route = null
        error = null
        searchJob?.cancel()
        if (text.trim().length < 3) { suggestions = emptyList(); return }
        searchJob = viewModelScope.launch {
            delay(400) // wait until the user stops typing
            searching = true
            try {
                suggestions = GeoService.search(text.trim(), near = pickup ?: drop)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "Search failed: ${e.message ?: "check your internet"}"
            } finally {
                searching = false
            }
        }
    }

    fun choose(place: Place) {
        when (activeField) {
            Field.PICKUP -> { pickup = place; pickupText = place.name }
            Field.DROP -> { drop = place; dropText = place.name }
            null -> Unit
        }
        suggestions = emptyList()
        activeField = null
        if (pickup != null && drop != null) compare()
    }

    fun setMyLocation(place: Place) {
        pickup = place
        pickupText = place.name
        suggestions = emptyList()
        activeField = null
        if (drop != null) compare()
    }

    fun swap() {
        val p = pickup; val pt = pickupText
        pickup = drop; pickupText = dropText
        drop = p; dropText = pt
        if (pickup != null && drop != null) compare()
    }

    /** Tap on a history entry: it becomes the drop; its pickup is used only if pickup is still empty. */
    fun useHistory(trip: Trip) {
        drop = trip.to; dropText = trip.to.name
        if (pickup == null && pickupText.isBlank()) { pickup = trip.from; pickupText = trip.from.name }
        suggestions = emptyList()
        activeField = null
        compare()
    }

    fun clearHistory() {
        recent = emptyList()
        prefs.edit().remove("recent").apply()
    }

    fun back() {
        results = emptyMap()
        route = null
    }

    /** Works even if the user only typed text: the best search match is used for that field. */
    fun compare() {
        searchJob?.cancel()
        viewModelScope.launch {
            loading = true
            error = null
            suggestions = emptyList()
            activeField = null
            try {
                val from = pickup ?: resolve(pickupText, "pickup", near = drop).also { pickup = it; pickupText = it.name }
                val to = drop ?: resolve(dropText, "drop", near = from).also { drop = it; dropText = it.name }
                val r = GeoService.route(from, to)
                refreshApps()
                val newResults = build(r)
                if (selected !in newResults.keys) selected = newResults.keys.firstOrNull() ?: Category.AUTO
                results = newResults
                route = r
                saveRecent(Trip(from, to))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Something went wrong. Check your internet and try again."
            } finally {
                loading = false
            }
        }
    }

    private fun build(r: Route): Map<Category, List<FareQuote>> {
        val pkgs = apps.toMap()
        val onPhone = providers.filter { pkgs[it] != null }
        val shown = onPhone.ifEmpty { providers } // nothing installed: show all, with Install buttons
        notInstalled = if (onPhone.isEmpty()) emptyList() else providers.filter { pkgs[it] == null }
        return Category.entries.associateWith { cat ->
            shown.mapNotNull { p ->
                p.rates[cat]?.let { card ->
                    val (factor, samples) = calibration.factor(p, cat)
                    val (low, high) = FareEngine.estimate(card, r, factor, p.spreadLow, p.spreadHigh)
                    FareQuote(p, cat, low, high, pkgs[p], factor, samples)
                }
            }.sortedBy { it.mid }
        }.filterValues { it.isNotEmpty() }
    }

    // ----- learning from real fares -----
    fun opened(quote: FareQuote) {
        if (quote.installed) { pending = quote; leftApp = false }
    }

    fun onStop() {
        if (pending != null) leftApp = true
    }

    fun onResume() {
        if (pending != null && leftApp) {
            askFareFor = pending
            pending = null
            leftApp = false
        }
    }

    fun recordActual(quote: FareQuote, rupees: Int) {
        val rawMid = quote.mid / quote.factor
        if (rawMid > 0) calibration.add(quote.provider, quote.category, rupees / rawMid)
        askFareFor = null
        route?.let { results = build(it) }
    }

    fun dismissAsk() {
        askFareFor = null
    }

    private suspend fun resolve(text: String, label: String, near: Place?): Place {
        val q = text.trim()
        if (q.isEmpty()) throw IllegalStateException("Enter a $label location")
        return try {
            GeoService.search(q, near).firstOrNull()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw IllegalStateException("Couldn't search the $label location. Check your internet.")
        } ?: throw IllegalStateException("No place found for \"$q\". Try a nearby landmark or area name.")
    }

    // ----- trip history (last 20, kept on the phone) -----
    private fun placeJson(p: Place) = JSONObject().put("name", p.name).put("detail", p.detail).put("lat", p.lat).put("lon", p.lon)

    private fun placeOf(o: JSONObject) = Place(o.getString("name"), o.optString("detail"), o.getDouble("lat"), o.getDouble("lon"))

    private fun loadRecent(): List<Trip> = runCatching {
        val a = JSONArray(prefs.getString("recent", "[]"))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Trip(placeOf(o.getJSONObject("from")), placeOf(o.getJSONObject("to")))
        }
    }.getOrDefault(emptyList())

    private fun saveRecent(trip: Trip) {
        val list = (listOf(trip) + recent.filterNot { it.from.name == trip.from.name && it.to.name == trip.to.name }).take(20)
        recent = list
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("from", placeJson(it.from)).put("to", placeJson(it.to))) }
        prefs.edit().putString("recent", a.toString()).apply()
    }
}
