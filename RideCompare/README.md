# RideCompare (Android)

Search pickup and drop, see estimated Auto / Bike / Car fares for Uber, Ola, Rapido and Bharat Taxi
(only the apps installed on your phone), lowest first, and tap one to open that app.

## Build and install
1. Install Android Studio (Ladybug or newer).
2. File > Open > select this `RideCompare` folder. Let Gradle sync finish (first time needs internet).
3. Phone: Settings > About phone > tap "Build number" 7 times > Developer options > turn on USB debugging.
4. Connect the phone by USB, pick it in the device list, press Run (green triangle).
   To get an APK file instead: Build > Build App Bundle(s) / APK(s) > Build APK(s).

## Make the fares match your city (important)
The fares are estimates: rate card x real road distance and time. Edit
`app/src/main/assets/rate_cards.json` (base fare, km included in base, per km, per minute, minimum fare)
after checking a few real trips in each app. Remove a category from an app that doesn't offer it in your city.

## Bharat Taxi detection
The app finds Bharat Taxi by its name on your home screen. To match by package name instead, open its
Play Store page in a browser and copy the part after `id=` into `"packages"` for `bharattaxi` in rate_cards.json.
Check the other three package names the same way if one isn't detected.

## What opens where
- Uber: opens with pickup and drop already filled in (Uber's universal link).
- Ola, Rapido, Bharat Taxi: they have no public link for this, so the app copies the drop address and opens them; paste it.

## Why not live prices?
Uber, Ola, Rapido and Bharat Taxi don't offer a public fare API, and Uber's API terms forbid using it for price
comparison with competitors. Reading prices from their screens would break their terms.

## Services used (free, no API key)
- Place search: Photon (photon.komoot.io), OpenStreetMap data.
- Road distance/time: OSRM public server (router.project-osrm.org).
Both have fair-use limits and are fine for personal use. For a public app, switch `GeoService.kt` to Google Places +
Directions (needs an API key) or your own servers.

## Get an APK without Android Studio (GitHub, free)
1. Create a free account on github.com > New repository > name it `RideCompare` > Create.
2. On the new repo page click "uploading an existing file", drag in everything from this folder
   (including the hidden `.github` folder), and click Commit changes.
3. Open the Actions tab. The "Build APK" run starts by itself and takes about 5 minutes.
4. When it shows a green tick, open the run and download `RideCompare-apk` under Artifacts. Unzip it to get `app-debug.apk`.
5. Copy the APK to your phone, tap it, and allow "Install unknown apps" for your file manager or browser when asked.
