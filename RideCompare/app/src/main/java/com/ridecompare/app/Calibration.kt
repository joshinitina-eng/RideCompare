package com.ridecompare.app

import android.content.Context
import org.json.JSONArray

/**
 * Learns how far each app's real fares are from the rate-card estimate.
 * Keeps the last 5 "real fare / estimate" ratios per app and ride type, and uses their median.
 */
class Calibration(context: Context) {
    private val prefs = context.getSharedPreferences("calibration", Context.MODE_PRIVATE)

    private fun key(p: Provider, c: Category) = "r_${p.id}_${c.name}"

    private fun ratios(p: Provider, c: Category): List<Double> = runCatching {
        val a = JSONArray(prefs.getString(key(p, c), "[]"))
        (0 until a.length()).map { a.getDouble(it) }
    }.getOrDefault(emptyList())

    /** Returns the correction factor and how many trips it is based on. */
    fun factor(p: Provider, c: Category): Pair<Double, Int> {
        val r = ratios(p, c)
        if (r.isEmpty()) return 1.0 to 0
        val s = r.sorted()
        val median = if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
        return median.coerceIn(0.3, 3.0) to r.size
    }

    fun add(p: Provider, c: Category, ratio: Double) {
        val list = (ratios(p, c) + ratio).takeLast(5)
        val a = JSONArray()
        list.forEach { a.put(it) }
        prefs.edit().putString(key(p, c), a.toString()).apply()
    }
}
