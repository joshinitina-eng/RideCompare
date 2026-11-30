package com.ridecompare.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

enum class Field { PICKUP, DROP }

class CompareViewModel(app: Application) : AndroidViewModel(app) {
    private val providers: List<Provider> = RateCards.load(app)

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

    private var searchJob: Job? = null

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

    fun compare() {
        val from = pickup ?: return
        val to = drop ?: return
        viewModelScope.launch {
            loading = true
            error = null
            try {
                val r = GeoService.route(from, to)
                route = r
                val installed = RideApps.installedApps(getApplication())
                val pkgs = providers.associateWith { RideApps.findPackage(it, installed) }
                val onPhone = providers.filter { pkgs[it] != null }
                val shown = onPhone.ifEmpty { providers } // nothing installed: show all, with Install buttons
                notInstalled = if (onPhone.isEmpty()) emptyList() else providers.filter { pkgs[it] == null }
                results = Category.entries.associateWith { cat ->
                    shown.mapNotNull { p ->
                        p.rates[cat]?.let { card ->
                            val (low, high) = FareEngine.estimate(card, r)
                            FareQuote(p, cat, low, high, pkgs[p])
                        }
                    }.sortedBy { it.mid }
                }.filterValues { it.isNotEmpty() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "Couldn't get the road route: ${e.message ?: "check your internet"}"
            } finally {
                loading = false
            }
        }
    }
}
