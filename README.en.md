# MuseHokkaidoGeo

[中文说明](README.md)

An LSPosed module that pins the Muse Android app's (`com.facebook.aura`) location to Hokkaido, Japan.

## Features

- **Runtime hook-point discovery**: probes the app's known `Location` getters, classifies them by return type (double = latitude, float = longitude), and confirms the result on a real device, so it keeps working across Muse app updates.
- **10 preset places** in Hokkaido (Sapporo, Hakodate, Asahikawa, Kushiro, Obihiro, Otaru, Kitami, Wakkanai, Rumoi, Muroran), plus custom latitude/longitude input.
- **Reverse geocoding** via the Android `Geocoder` (falls back offline) to show the place name, and mock-marker handling that returns the mock marker for the real marker and null for the mock marker.
- Preset/custom selection is written to `SharedPreferences` (`MODE_WORLD_READABLE`) and polled by the `LocationHook` thread.
- **Built-in diagnostics page**: shows hook-found status, current coordinates, place name and mock-marker status, with refresh, copy-diagnostics, and save-custom-coordinates actions.
- Requires Android 8.0+ and LSPosed.

## Installation

1. Download the latest `app-debug.apk` from Releases.
2. Install it, enable the module in LSPosed, and select only Muse (`com.facebook.aura`) in scope.
3. Force-stop Muse and reopen it; select a preset place or enter custom coordinates and save.
4. Open the built-in diagnostics page to confirm the hook point and coordinates take effect.

Note: the APK is named `app-debug.apk` because the CI build does not enable minify/shrink.

## License

MIT License. See the LICENSE file. Built on libxposed (modern LSPosed API).
