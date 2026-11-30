package com.ridecompare.app

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast

/** Finds the ride apps installed on this phone and opens them. */
object RideApps {
    data class InstalledApp(val packageName: String, val label: String)

    fun installedApps(context: Context): List<InstalledApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val list = if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        return list.map { InstalledApp(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .distinctBy { it.packageName }
    }

    /** Match by known package name first, then by the app's name on the home screen. */
    fun findPackage(provider: Provider, installed: List<InstalledApp>): String? =
        installed.firstOrNull { it.packageName in provider.packages }?.packageName
            ?: installed.firstOrNull { app ->
                provider.labelKeywords.any { kw ->
                    app.label.equals(kw, ignoreCase = true) ||
                        (kw.contains(' ') && app.label.contains(kw, ignoreCase = true))
                }
            }?.packageName

    fun open(context: Context, quote: FareQuote, from: Place, to: Place) {
        val pkg = quote.packageName
        if (pkg == null) {
            openPlayStore(context, quote.provider.name)
            return
        }
        if (quote.provider.id == "uber" && openUberWithTrip(context, pkg, from, to)) return

        // Other apps have no public "pre-fill the trip" link, so copy the drop address for pasting.
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val dropText = listOf(to.name, to.detail).filter { it.isNotBlank() }.joinToString(", ")
        clipboard.setPrimaryClip(ClipData.newPlainText("Drop location", dropText))
        Toast.makeText(context, "Drop address copied – paste it in ${quote.provider.name}", Toast.LENGTH_LONG).show()

        val launch = context.packageManager.getLaunchIntentForPackage(pkg)
        if (launch != null) context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        else openPlayStore(context, quote.provider.name)
    }

    /** Uber's documented universal link pre-fills pickup and drop. */
    private fun openUberWithTrip(context: Context, pkg: String, from: Place, to: Place): Boolean {
        val uri = Uri.parse("https://m.uber.com/ul/").buildUpon()
            .appendQueryParameter("action", "setPickup")
            .appendQueryParameter("pickup[latitude]", from.lat.toString())
            .appendQueryParameter("pickup[longitude]", from.lon.toString())
            .appendQueryParameter("pickup[nickname]", from.name)
            .appendQueryParameter("dropoff[latitude]", to.lat.toString())
            .appendQueryParameter("dropoff[longitude]", to.lon.toString())
            .appendQueryParameter("dropoff[nickname]", to.name)
            .build()
        return try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }

    private fun openPlayStore(context: Context, appName: String) {
        val q = Uri.encode(appName)
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=$q&c=apps")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/search?q=$q&c=apps")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
