package com.ridecompare.app

import android.content.Context
import org.json.JSONObject

/** Loads the editable rate cards from assets/rate_cards.json. */
object RateCards {
    fun load(context: Context): List<Provider> {
        val json = context.assets.open("rate_cards.json").bufferedReader().use { it.readText() }
        val arr = JSONObject(json).getJSONArray("providers")
        return (0 until arr.length()).map { i ->
            val p = arr.getJSONObject(i)
            val rates = p.getJSONObject("rates")
            val cards = Category.entries.mapNotNull { cat ->
                rates.optJSONObject(cat.name)?.let { r ->
                    cat to RateCard(
                        base = r.getDouble("base"),
                        includedKm = r.optDouble("includedKm", 0.0),
                        perKm = r.getDouble("perKm"),
                        perMin = r.optDouble("perMin", 0.0),
                        minFare = r.optDouble("minFare", 0.0),
                    )
                }
            }.toMap()
            Provider(
                id = p.getString("id"),
                name = p.getString("name"),
                packages = p.getJSONArray("packages").let { a -> (0 until a.length()).map { a.getString(it) } },
                labelKeywords = p.getJSONArray("labelKeywords").let { a -> (0 until a.length()).map { a.getString(it) } },
                rates = cards,
                spreadLow = p.optJSONArray("spread")?.optDouble(0, 0.92) ?: 0.92,
                spreadHigh = p.optJSONArray("spread")?.optDouble(1, 1.10) ?: 1.10,
            )
        }
    }
}

object FareEngine {
    /**
     * Estimate = base + (km beyond included) x perKm + minutes x perMin, never below minFare.
     * Shown as a range because the apps add taxes, tolls, surge and discounts.
     */
    fun estimate(card: RateCard, route: Route, factor: Double = 1.0, spreadLow: Double = 0.92, spreadHigh: Double = 1.10): Pair<Int, Int> {
        val billableKm = (route.distanceKm - card.includedKm).coerceAtLeast(0.0)
        val fare = maxOf(card.base + billableKm * card.perKm + route.durationMin * card.perMin, card.minFare) * factor
        return Math.round(fare * spreadLow).toInt() to Math.round(fare * spreadHigh).toInt()
    }
}
