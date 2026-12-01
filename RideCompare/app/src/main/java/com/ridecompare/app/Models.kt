package com.ridecompare.app

data class Place(val name: String, val detail: String, val lat: Double, val lon: Double)

data class Route(val distanceKm: Double, val durationMin: Double)

enum class Category(val label: String) { AUTO("Auto"), BIKE("Bike"), CAR("Car") }

data class RateCard(
    val base: Double,
    val includedKm: Double,
    val perKm: Double,
    val perMin: Double,
    val minFare: Double,
)

data class Provider(
    val id: String,
    val name: String,
    val packages: List<String>,
    val labelKeywords: List<String>,
    val rates: Map<Category, RateCard>,
    /** Multipliers for the low and high end of the shown range; 1.0 and 1.0 shows one price. */
    val spreadLow: Double = 0.92,
    val spreadHigh: Double = 1.10,
)

data class FareQuote(
    val provider: Provider,
    val category: Category,
    val low: Int,
    val high: Int,
    val packageName: String?,
    /** Correction learned from the fares you entered (1.0 = not tuned). */
    val factor: Double = 1.0,
    /** How many of your trips the correction is based on. */
    val samples: Int = 0,
) {
    val installed: Boolean get() = packageName != null
    val mid: Int get() = (low + high) / 2
}
