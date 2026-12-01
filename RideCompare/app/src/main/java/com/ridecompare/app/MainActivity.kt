package com.ridecompare.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import org.osmdroid.config.Configuration
import org.osmdroid.events.DelayedMapListener
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import java.io.File
import kotlin.math.roundToInt

// ----- look -----
private val Accent = Color(0xFF0F6B3A)
private val AccentSoft = Color(0xFFD5E8DB)
private val Bg = Color(0xFFF5F6F2)
private val Ink = Color(0xFF13201A)
private val Muted = Color(0xFF56635B)
private val Line = Color(0xFFE4E8E1)
private val Border = Color(0xFFD9DED6)
private val DropOrange = Color(0xFFE8731C)
private val Warn = Color(0xFF9A4A0B)

private val Grotesk = FontFamily(
    Font(R.font.space_grotesk, FontWeight.SemiBold),
    Font(R.font.space_grotesk, FontWeight.Bold),
)
private val Script = FontFamily(Font(R.font.dancing_script, FontWeight.Bold))

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Accent, background = Bg, surface = Bg)) {
                App()
            }
        }
    }
}

@Composable
fun App(vm: CompareViewModel = viewModel()) {
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.any { it }) locate(context, vm) else vm.error = "Location permission was denied"
    }
    val onLocate = {
        permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.onStop() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.onResume() }
    Box(Modifier.fillMaxSize().background(Bg)) {
        when {
            vm.mapOpen -> MapPickerScreen(vm)
            vm.route != null && vm.results.isNotEmpty() -> ResultsScreen(vm)
            else -> HomeScreen(vm, onLocate)
        }
    }
    vm.askFareFor?.let { q -> FareDialog(q, onSave = { vm.recordActual(q, it) }, onSkip = vm::dismissAsk) }
}

@Composable
private fun FareDialog(q: FareQuote, onSave: (Int) -> Unit, onSkip: () -> Unit) {
    var text by remember(q) { mutableStateOf("") }
    val amount = text.toIntOrNull() ?: 0
    AlertDialog(
        onDismissRequest = onSkip,
        title = { Text("What fare did ${q.provider.name} show?", fontFamily = Grotesk, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(
                    "${q.category.label} fare for this trip. RideCompare learns from it, so the next estimate for ${q.provider.name} is closer.",
                    fontSize = 14.sp, color = Muted,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { new -> text = new.filter { it.isDigit() }.take(5) },
                    label = { Text("Fare in ₹") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(amount) }, enabled = amount > 0) { Text("Save") } },
        dismissButton = { TextButton(onClick = onSkip) { Text("Skip") } },
    )
}

// =================== Home ===================

@Composable
private fun HomeScreen(vm: CompareViewModel, onLocate: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().imePadding(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Logo()
                Spacer(Modifier.width(10.dp))
                Text("RideCompare", fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Ink)
            }
        }
        item {
            Column {
                Text("Where to today?", fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp, color = Ink)
                Spacer(Modifier.height(4.dp))
                Text("Compare auto, bike and car fares across your ride apps.", fontSize = 15.sp, color = Muted)
            }
        }
        item { TripCard(vm) }
        if (vm.activeField != null && vm.suggestions.isNotEmpty()) item { Suggestions(vm) }
        else if (vm.recent.isNotEmpty()) item { HistoryCard(vm) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("⌖  My location", onLocate)
            }
        }
        item {
            Button(
                onClick = vm::compare,
                enabled = vm.pickupText.isNotBlank() && vm.dropText.isNotBlank() && !vm.loading,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White),
            ) {
                if (vm.loading) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                else Text("Compare fares", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        vm.error?.let { msg -> item { Text(msg, color = MaterialTheme.colorScheme.error, fontSize = 14.sp) } }
        item { SectionTitle("Your ride apps") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                vm.apps.forEach { (provider, pkg) -> AppTile(provider, pkg, Modifier.weight(1f)) }
            }
        }
        item { InfoNote("Fares are estimates from your rate cards, not live prices. The final fare is shown in each app.") }
        item { Copyright() }
    }
}

@Composable
private fun Logo() {
    Canvas(Modifier.size(30.dp)) {
        val w = size.width
        drawRoundRect(Accent, cornerRadius = CornerRadius(9.dp.toPx()))
        drawArc(
            color = Color.White, startAngle = 180f, sweepAngle = 180f, useCenter = false,
            topLeft = Offset(w * 0.27f, w * 0.33f), size = Size(w * 0.46f, w * 0.5f),
            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
        )
        drawCircle(Color(0xFFF0A33A), radius = w * 0.075f, center = Offset(w * 0.33f, w * 0.67f))
        drawCircle(Color.White, radius = w * 0.075f, center = Offset(w * 0.67f, w * 0.67f))
    }
}

@Composable
private fun TripCard(vm: CompareViewModel) {
    Surface(shape = RoundedCornerShape(22.dp), color = Color.White, shadowElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(12.dp).background(Accent, CircleShape))
                Box(Modifier.padding(vertical = 4.dp).width(2.dp).height(40.dp).background(Color(0xFFB8C2BB)))
                Box(Modifier.size(12.dp).background(DropOrange, RoundedCornerShape(3.dp)))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                PlaceField("Pickup", vm.pickupText, "Search pickup") { vm.onTextChange(Field.PICKUP, it) }
                HorizontalDivider(color = Line)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        PlaceField("Drop", vm.dropText, "Where are you going?") { vm.onTextChange(Field.DROP, it) }
                    }
                    Surface(
                        onClick = vm::openMap,
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFEAF2EC),
                        modifier = Modifier.padding(end = 6.dp).semantics { contentDescription = "Choose drop on map" },
                    ) {
                        Text("🗺 Map", Modifier.padding(horizontal = 10.dp, vertical = 8.dp), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Accent)
                    }
                }
            }
            Surface(
                onClick = vm::swap,
                shape = CircleShape,
                color = Bg,
                border = BorderStroke(1.dp, Border),
                modifier = Modifier.size(44.dp).semantics { contentDescription = "Swap pickup and drop" },
            ) { Box(contentAlignment = Alignment.Center) { Text("⇅", fontSize = 18.sp, color = Ink) } }
        }
    }
}

@Composable
private fun PlaceField(label: String, value: String, placeholder: String, onChange: (String) -> Unit) {
    Column(Modifier.padding(vertical = 8.dp, horizontal = 4.dp)) {
        Text(label, fontSize = 12.sp, color = Muted, fontWeight = FontWeight.Medium)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Ink),
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) Text(placeholder, fontSize = 16.sp, color = Color(0xFF7D887F))
                    inner()
                }
            },
        )
    }
}

@Composable
private fun Suggestions(vm: CompareViewModel) {
    Surface(shape = RoundedCornerShape(16.dp), color = Color.White, border = BorderStroke(1.dp, Line), modifier = Modifier.fillMaxWidth()) {
        Column {
            vm.suggestions.forEachIndexed { i, place ->
                Column(Modifier.fillMaxWidth().clickable { vm.choose(place) }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(place.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = Ink)
                    if (place.detail.isNotBlank()) Text(place.detail, fontSize = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (i < vm.suggestions.lastIndex) HorizontalDivider(color = Line)
            }
        }
    }
}

private const val HISTORY_SHOWN = 5

@Composable
private fun HistoryCard(vm: CompareViewModel) {
    var expanded by remember { mutableStateOf(false) }
    val list = if (expanded) vm.recent else vm.recent.take(HISTORY_SHOWN)
    Surface(shape = RoundedCornerShape(16.dp), color = Color.White, border = BorderStroke(1.dp, Line), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 4.dp)) {
            Text("Recent places", fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Ink)
            list.forEachIndexed { i, trip ->
                RecentRow(trip) { vm.useHistory(trip) }
                if (i < list.lastIndex) HorizontalDivider(color = Line)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { vm.clearHistory(); expanded = false }) { Text("Clear history", color = Warn, fontSize = 13.sp) }
                if (vm.recent.size > HISTORY_SHOWN) {
                    TextButton(onClick = { expanded = !expanded }) {
                        Text(if (expanded) "Show less" else "More (${vm.recent.size - HISTORY_SHOWN})", color = Accent, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun Chip(text: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = Color.White, border = BorderStroke(1.dp, Border)) {
        Text(text, Modifier.padding(horizontal = 14.dp, vertical = 11.dp), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ink)
    }
}

@Composable
private fun RecentRow(trip: Trip, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).background(Color(0xFFEAF2EC), CircleShape), contentAlignment = Alignment.Center) {
            Text("↺", color = Accent, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(trip.to.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("from ${trip.from.name}", fontSize = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("›", fontSize = 22.sp, color = Muted)
    }
}

@Composable
private fun AppTile(provider: Provider, pkg: String?, modifier: Modifier) {
    val context = LocalContext.current
    Surface(
        onClick = {
            if (pkg == null) RideApps.openPlayStore(context, provider.name)
            else context.packageManager.getLaunchIntentForPackage(pkg)?.let { context.startActivity(it) }
        },
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = Color.White,
        border = BorderStroke(1.dp, Line),
    ) {
        Column(Modifier.padding(vertical = 12.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Initials(provider)
            Spacer(Modifier.height(6.dp))
            Text(provider.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, lineHeight = 16.sp, color = Ink, maxLines = 2)
            Text(
                if (pkg != null) "Installed" else "Get app",
                fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (pkg != null) Accent else Warn,
            )
        }
    }
}

@Composable
private fun Initials(provider: Provider) {
    val color = when (provider.id) {
        "uber" -> Color(0xFF2B2F2C)
        "ola" -> Color(0xFF55743C)
        "rapido" -> Color(0xFFA66A00)
        "bharattaxi" -> Color(0xFF2F4E8C)
        else -> Muted
    }
    val letters = provider.name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }
    Box(Modifier.size(40.dp).background(color, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
        Text(letters, color = Color.White, fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

// =================== Map picker ===================

@Composable
private fun MapPickerScreen(vm: CompareViewModel) {
    val context = LocalContext.current
    BackHandler { vm.closeMap() }
    val start = vm.drop ?: vm.pickup
    val mapView = remember {
        Configuration.getInstance().apply {
            userAgentValue = context.packageName
            osmdroidBasePath = File(context.cacheDir, "osmdroid")
            osmdroidTileCache = File(context.cacheDir, "osmdroid/tiles")
        }
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(16.0)
            controller.setCenter(GeoPoint(start?.lat ?: 18.5204, start?.lon ?: 73.8567))
            addMapListener(DelayedMapListener(object : MapListener {
                override fun onScroll(event: ScrollEvent?): Boolean {
                    vm.onMapMoved(mapCenter.latitude, mapCenter.longitude); return true
                }
                override fun onZoom(event: ZoomEvent?): Boolean {
                    vm.onMapMoved(mapCenter.latitude, mapCenter.longitude); return true
                }
            }, 600))
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { mapView.onResume() }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { mapView.onPause() }
    DisposableEffect(Unit) {
        vm.onMapMoved(mapView.mapCenter.latitude, mapView.mapCenter.longitude)
        onDispose { mapView.onDetach() }
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
        // The pin stays in the middle; the map moves under it. Its tip marks the point.
        Text("📍", Modifier.align(Alignment.Center).padding(bottom = 44.dp), fontSize = 40.sp)

        Row(Modifier.safeDrawingPadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(
                onClick = vm::closeMap, shape = CircleShape, color = Color.White, shadowElevation = 3.dp,
                modifier = Modifier.size(44.dp).semantics { contentDescription = "Back" },
            ) { Box(contentAlignment = Alignment.Center) { Text("‹", fontSize = 28.sp, color = Ink) } }
            Spacer(Modifier.width(8.dp))
            Surface(shape = RoundedCornerShape(22.dp), color = Color.White, shadowElevation = 3.dp) {
                Text("Move the map to place the pin on your drop", Modifier.padding(horizontal = 14.dp, vertical = 11.dp), fontSize = 13.sp, color = Ink)
            }
        }

        Surface(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = Color.White,
            shadowElevation = 8.dp,
        ) {
            Column(Modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 12.dp)) {
                Text("Drop", fontSize = 12.sp, color = Muted, fontWeight = FontWeight.Medium)
                val place = vm.mapPlace
                Text(place?.name ?: "Finding address…", fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(place?.detail.orEmpty(), fontSize = 13.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = vm::setDropFromMap,
                    enabled = place != null,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White),
                ) { Text("Set as drop", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
                Text("Map data © OpenStreetMap contributors", Modifier.fillMaxWidth().padding(top = 8.dp), fontSize = 10.sp, color = Muted, textAlign = TextAlign.Center)
            }
        }
    }
}

// =================== Results ===================

@Composable
private fun ResultsScreen(vm: CompareViewModel) {
    val context = LocalContext.current
    val from = vm.pickup
    val to = vm.drop
    val route = vm.route
    if (from == null || to == null || route == null) return
    BackHandler { vm.back() }
    val quotes = vm.results[vm.selected].orEmpty()
    val best = quotes.firstOrNull()

    LazyColumn(
        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
        contentPadding = PaddingValues(start = 12.dp, end = 20.dp, top = 8.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    onClick = vm::back, shape = CircleShape, color = Color.Transparent,
                    modifier = Modifier.size(44.dp).semantics { contentDescription = "Back" },
                ) { Box(contentAlignment = Alignment.Center) { Text("‹", fontSize = 30.sp, color = Ink) } }
                Spacer(Modifier.width(4.dp))
                Column {
                    Text("${from.name} → ${to.name}", fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${"%.1f".format(route.distanceKm)} km · about ${route.durationMin.roundToInt()} min by road", fontSize = 13.sp, color = Muted)
                }
            }
        }
        item {
            Row(
                Modifier.padding(start = 8.dp).fillMaxWidth().background(Color(0xFFE7EBE4), RoundedCornerShape(16.dp)).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Category.entries.filter { vm.results.containsKey(it) }.forEach { cat ->
                    val on = cat == vm.selected
                    Surface(
                        onClick = { vm.selected = cat },
                        shape = RoundedCornerShape(12.dp),
                        color = if (on) Color.White else Color.Transparent,
                        shadowElevation = if (on) 2.dp else 0.dp,
                        modifier = Modifier.weight(1f).height(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(cat.label, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = if (on) Ink else Muted)
                        }
                    }
                }
            }
        }
        if (quotes.any { it.samples == 0 && it.installed }) {
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = Color(0xFFFFF4E8), border = BorderStroke(1.dp, Color(0xFFF2D3B0)), modifier = Modifier.padding(start = 8.dp).fillMaxWidth()) {
                    Text(
                        "Prices not matching? Open an app, check the fare it shows, and enter it when you come back. Each app gets closer after every trip you add.",
                        Modifier.padding(14.dp), fontSize = 13.sp, lineHeight = 18.sp, color = Color(0xFF6B3A08),
                    )
                }
            }
        }
        if (best != null) item { Box(Modifier.padding(start = 8.dp)) { BestCard(best) { vm.opened(best); RideApps.open(context, best, from, to) } } }
        if (quotes.size > 1) {
            item { Box(Modifier.padding(start = 8.dp)) { SectionTitle("Other apps") } }
            items(quotes.drop(1)) { q ->
                Box(Modifier.padding(start = 8.dp)) { QuoteRow(q, best!!) { vm.opened(q); RideApps.open(context, q, from, to) } }
            }
        }
        if (vm.notInstalled.isNotEmpty()) {
            item {
                Text(
                    "Not on this phone: " + vm.notInstalled.joinToString { it.name },
                    Modifier.padding(start = 8.dp), fontSize = 12.sp, color = Muted,
                )
            }
        }
        item { Box(Modifier.padding(start = 8.dp)) { InfoNote("Estimates from your rate cards. Surge, discounts, tolls and taxes can change the final fare in each app.") } }
        item { Copyright() }
    }
}

private fun fareText(q: FareQuote): String = if (q.low == q.high) "₹${q.low}" else "₹${q.low}–${q.high}"

private fun tuneLabel(q: FareQuote): String =
    if (q.samples > 0) "Learned from ${q.samples} of your trips" else "Rough estimate · not tuned yet"

private fun noteFor(q: FareQuote): String = when {
    !q.installed -> "Not on this phone"
    q.provider.id == "uber" || q.provider.id == "ola" -> "Opens with pickup & drop"
    else -> "Drop address is copied for you"
}

@Composable
private fun BestCard(q: FareQuote, onOpen: () -> Unit) {
    Surface(shape = RoundedCornerShape(24.dp), color = Accent, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "LOWEST FARE",
                    Modifier.background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 5.dp),
                    color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                )
                Text(q.category.label, color = AccentSoft, fontSize = 13.sp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(q.provider.name, color = Color.White, fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                    Text(noteFor(q), color = AccentSoft, fontSize = 13.sp)
                    Text(tuneLabel(q), color = AccentSoft, fontSize = 12.sp)
                }
                Text(fareText(q), color = Color.White, fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 28.sp)
            }
            Button(
                onClick = onOpen,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF0F3B22)),
            ) {
                Text(if (q.installed) "Open ${q.provider.name}  ↗" else "Install ${q.provider.name}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun QuoteRow(q: FareQuote, best: FareQuote, onOpen: () -> Unit) {
    Surface(onClick = onOpen, shape = RoundedCornerShape(18.dp), color = Color.White, border = BorderStroke(1.dp, Line), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Initials(q.provider)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(q.provider.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                Text(noteFor(q), fontSize = 12.sp, color = Muted)
                Text(tuneLabel(q), fontSize = 11.sp, color = if (q.samples > 0) Accent else Muted)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(fareText(q), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Ink)
                val more = q.mid - best.mid
                if (more > 0) Text("+₹$more", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Warn)
            }
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier.size(44.dp).background(Bg, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) { Text(if (q.installed) "↗" else "↓", fontSize = 18.sp, color = Ink) }
        }
    }
}

// =================== shared ===================

@Composable
private fun SectionTitle(text: String) {
    Text(text, fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Ink)
}

@Composable
private fun InfoNote(text: String) {
    Row {
        Text("ⓘ", fontSize = 14.sp, color = Muted)
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 12.sp, lineHeight = 17.sp, color = Muted)
    }
}

@Composable
private fun Copyright() {
    Text(
        "© 2026 Nitin Joshi",
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
        textAlign = TextAlign.Center,
        fontFamily = Script,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        color = Accent,
    )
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
