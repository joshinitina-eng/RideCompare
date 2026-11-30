package com.ridecompare.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF1B5E20), secondaryContainer = Color(0xFFDCEFD9))) {
                Surface(Modifier.fillMaxSize()) { CompareScreen() }
            }
        }
    }
}

@Composable
fun CompareScreen(vm: CompareViewModel = viewModel()) {
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.any { it }) locate(context, vm) else vm.error = "Location permission was denied"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().imePadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Compare ride fares", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("Auto, bike and car across the ride apps on your phone", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            OutlinedTextField(
                value = vm.pickupText,
                onValueChange = { vm.onTextChange(Field.PICKUP, it) },
                label = { Text("Pickup") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                trailingIcon = {
                    TextButton(onClick = {
                        permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    }) { Text("My location") }
                },
            )
        }
        if (vm.activeField == Field.PICKUP) suggestionList(vm)
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = vm.dropText,
                    onValueChange = { vm.onTextChange(Field.DROP, it) },
                    label = { Text("Drop") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = vm::swap) { Text("⇅") }
            }
        }
        if (vm.activeField == Field.DROP) suggestionList(vm)
        item {
            Button(
                onClick = vm::compare,
                enabled = vm.pickup != null && vm.drop != null && !vm.loading,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Compare fares") }
        }
        if (vm.loading || vm.searching) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        vm.error?.let { msg -> item { Text(msg, color = MaterialTheme.colorScheme.error) } }

        vm.route?.let { r ->
            item {
                Text(
                    "${"%.1f".format(r.distanceKm)} km · about ${r.durationMin.roundToInt()} min by road",
                    style = MaterialTheme.typography.titleSmall,
                )
            }
        }
        val from = vm.pickup
        val to = vm.drop
        if (from != null && to != null) {
            vm.results.forEach { (category, quotes) ->
                item(key = category.name) {
                    CategoryCard(category, quotes) { quote -> RideApps.open(context, quote, from, to) }
                }
            }
        }
        if (vm.results.isNotEmpty()) {
            if (vm.notInstalled.isNotEmpty()) {
                item {
                    Text(
                        "Not on this phone: " + vm.notInstalled.joinToString { it.name },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                Text(
                    "These are estimates from the rate cards in the app, not live prices. " +
                        "The real fare in each app can differ because of surge, discounts, tolls and taxes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun LazyListScope.suggestionList(vm: CompareViewModel) {
    items(vm.suggestions) { place ->
        Column(
            Modifier.fillMaxWidth().clickable { vm.choose(place) }.padding(horizontal = 4.dp, vertical = 8.dp),
        ) {
            Text(place.name, fontWeight = FontWeight.Medium)
            if (place.detail.isNotBlank()) {
                Text(place.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        HorizontalDivider()
    }
}

@Composable
private fun CategoryCard(category: Category, quotes: List<FareQuote>, onOpen: (FareQuote) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(category.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            quotes.forEachIndexed { i, q ->
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(q) }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(q.provider.name, fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Normal)
                        if (i == 0) Text("Lowest", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    Text("₹${q.low}–${q.high}", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    FilledTonalButton(onClick = { onOpen(q) }) { Text(if (q.installed) "Open" else "Install") }
                }
                if (i < quotes.lastIndex) HorizontalDivider()
            }
        }
    }
}

@SuppressLint("MissingPermission") // only called after the permission is granted
private fun locate(context: Context, vm: CompareViewModel) {
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val use: (Location) -> Unit = { vm.setMyLocation(Place("My location", "", it.latitude, it.longitude)) }
    val last = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
        .maxByOrNull { it.time }
    if (last != null && System.currentTimeMillis() - last.time < 10 * 60 * 1000) { use(last); return }

    val provider = when {
        lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
        lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
        else -> null
    }
    if (provider == null || Build.VERSION.SDK_INT < 30) {
        if (last != null) use(last) else vm.error = "Couldn't get your location. Turn on location and try again."
        return
    }
    lm.getCurrentLocation(provider, null, ContextCompat.getMainExecutor(context)) { loc ->
        when {
            loc != null -> use(loc)
            last != null -> use(last)
            else -> vm.error = "Couldn't get your location. Turn on location and try again."
        }
    }
}
